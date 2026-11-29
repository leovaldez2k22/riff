// Linux native audio engine for Riff Desktop: FFmpeg decoder + indexed seek, vendored SoundTouch
// tempo/pitch, M4A export, and PulseAudio / PipeWire playback sink + device enumeration.
// Kept strictly separate from riff_audio.cpp so Windows WASAPI remains untouched.

#include <jni.h>
#include <SoundTouch.h>
#include <pulse/pulseaudio.h>
#include <pulse/simple.h>
#include <pulse/error.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstring>
#include <dirent.h>
#include <errno.h>
#include <exception>
#include <memory>
#include <mutex>
#include <numeric>
#include <stdint.h>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/audio_fifo.h>
#include <libavutil/channel_layout.h>
#include <libavutil/dict.h>
#include <libavutil/samplefmt.h>
#include <libswresample/swresample.h>
}

static void fail(JNIEnv* e, const char* msg) {
    if (!e->ExceptionCheck()) {
        e->ThrowNew(e->FindClass("java/io/IOException"), msg);
    }
}

static int64_t monotonicUs() {
    using namespace std::chrono;
    return duration_cast<microseconds>(steady_clock::now().time_since_epoch()).count();
}

static std::string jstringToUtf8(JNIEnv* e, jstring s) {
    if (!s) return {};
    const char* raw = e->GetStringUTFChars(s, nullptr);
    if (!raw) return {};
    std::string out(raw);
    e->ReleaseStringUTFChars(s, raw);
    return out;
}

struct Decoder {
    AVFormatContext* format = nullptr;
    AVCodecContext* codec = nullptr;
    SwrContext* resample = nullptr;
    AVPacket* packet = nullptr;
    AVFrame* frame = nullptr;
    int stream = -1;
    int rate = 48000;
    int channels = 2;
    std::vector<float> pending;
    size_t cursor = 0;
    bool eof = false, flushed = false;
    int64_t position = 0;
    int64_t pendingPts = AV_NOPTS_VALUE, pendingIn = 0;
    int pendingRate = 0;
    bool touched = false, originKnown = false, alignSeek = false;
    int64_t originIn = 0, seekStartOut = -1;
    int sourceRate = 0;
    std::mutex mutex;
    std::string sourcePath;
    JavaVM* vm = nullptr;
    JNIEnv* env = nullptr;
    jobject reader = nullptr;
    jbyteArray scratch = nullptr;
    jmethodID readMethod = nullptr, lengthMethod = nullptr;
    AVIOContext* io = nullptr;
    int64_t ioPosition = 0;

    ~Decoder() {
        av_frame_free(&frame);
        av_packet_free(&packet);
        swr_free(&resample);
        avcodec_free_context(&codec);
        avformat_close_input(&format);
        if (io) {
            av_freep(&io->buffer);
            avio_context_free(&io);
        }
        if (vm) {
            JNIEnv* e = nullptr;
            bool attach = vm->GetEnv((void**)&e, JNI_VERSION_1_6) != JNI_OK;
            if (attach) vm->AttachCurrentThread((void**)&e, nullptr);
            if (e) {
                if (reader) e->DeleteGlobalRef(reader);
                if (scratch) e->DeleteGlobalRef(scratch);
            }
            if (attach) vm->DetachCurrentThread();
        }
    }
};

struct Sink {
    static constexpr int64_t capacity = 48000 * 2; // 2 seconds stereo ring buffer
    std::vector<float> ring = std::vector<float>((size_t)capacity * 2, 0.f);
    std::atomic<int64_t> write{0}, read{0}, presented{0}, underruns{0};
    std::atomic<int64_t> maxProducerGapUs{0}, lastProducerUs{0};
    std::atomic<bool> playing{false}, stopping{false}, resetReq{false}, failed{false};
    std::string requestedDeviceId;
    std::mutex producer;
    std::mutex wakeMutex;
    std::condition_variable wakeCv;
    std::mutex stateMutex;
    std::condition_variable readyCv;
    bool ready = false;
    bool resetDone = false;
    std::thread thread;

    ~Sink() {
        stopping = true;
        wakeCv.notify_all();
        if (thread.joinable()) thread.join();
    }
};

struct Tempo {
    soundtouch::SoundTouch engine;
    std::mutex mutex;
};

struct RouteWatch {
    std::string requested;
    bool emittedInitial = false;
    std::mutex mutex;
};

static std::mutex handlesMutex;
static std::atomic<int64_t> nextHandle{1};
static std::atomic<int> audioThreadRegs{0};
static std::unordered_map<int64_t, std::shared_ptr<Decoder>> decoders;
static std::unordered_map<int64_t, std::shared_ptr<Sink>> sinks;
static std::unordered_map<int64_t, std::shared_ptr<Tempo>> tempos;
static std::unordered_map<int64_t, std::shared_ptr<RouteWatch>> routeWatches;

static std::shared_ptr<Decoder> decoder(JNIEnv* e, jlong id) {
    std::lock_guard<std::mutex> l(handlesMutex);
    auto i = decoders.find(id);
    if (i == decoders.end()) {
        fail(e, "Decoder handle is closed");
        return {};
    }
    return i->second;
}

static std::shared_ptr<Sink> sink(JNIEnv* e, jlong id) {
    std::lock_guard<std::mutex> l(handlesMutex);
    auto i = sinks.find(id);
    if (i == sinks.end()) {
        fail(e, "Audio sink handle is closed");
        return {};
    }
    return i->second;
}

static std::shared_ptr<Tempo> tempo(JNIEnv* e, jlong id) {
    std::lock_guard<std::mutex> l(handlesMutex);
    auto i = tempos.find(id);
    if (i == tempos.end()) {
        fail(e, "Tempo handle is closed");
        return {};
    }
    return i->second;
}

static jlong finishDecoder(JNIEnv* e, std::shared_ptr<Decoder> d, int status) {
    if (e->ExceptionCheck()) return 0;
    if (status < 0 || avformat_find_stream_info(d->format, nullptr) < 0) {
        fail(e, "Unsupported or corrupt audio container");
        return 0;
    }
    const AVCodec* codec = nullptr;
    d->stream = av_find_best_stream(d->format, AVMEDIA_TYPE_AUDIO, -1, -1, &codec, 0);
    if (d->stream < 0 || !codec) {
        fail(e, "No supported audio stream");
        return 0;
    }
    d->codec = avcodec_alloc_context3(codec);
    if (!d->codec ||
        avcodec_parameters_to_context(d->codec, d->format->streams[d->stream]->codecpar) < 0 ||
        avcodec_open2(d->codec, codec, nullptr) < 0) {
        fail(e, "Audio decoder could not open");
        return 0;
    }
    if (d->codec->sample_rate < 8000 || d->codec->sample_rate > 384000 ||
        d->codec->ch_layout.nb_channels < 1 || d->codec->ch_layout.nb_channels > 8) {
        fail(e, "Unsupported audio channel/rate bounds");
        return 0;
    }
    d->packet = av_packet_alloc();
    d->frame = av_frame_alloc();
    if (!d->packet || !d->frame) {
        fail(e, "Audio decode allocation failed");
        return 0;
    }
    auto id = nextHandle++;
    {
        std::lock_guard<std::mutex> l(handlesMutex);
        decoders[id] = d;
    }
    return id;
}

static int denyNestedOpen(AVFormatContext*, AVIOContext**, const char*, int, AVDictionary**) {
    return AVERROR(EACCES);
}

static int cacheRead(void* opaque, uint8_t* target, int length) {
    auto* d = (Decoder*)opaque;
    int count = std::min(length, 32768);
    jint n = d->env->CallIntMethod(d->reader, d->readMethod, (jlong)d->ioPosition, d->scratch, 0, count);
    if (d->env->ExceptionCheck()) return AVERROR_EXIT;
    if (n < 0) return AVERROR_EOF;
    if (n == 0 || n > count) return AVERROR(EIO);
    d->env->GetByteArrayRegion(d->scratch, 0, n, (jbyte*)target);
    d->ioPosition += n;
    return n;
}

static int64_t cacheSeek(void* opaque, int64_t offset, int mode) {
    auto* d = (Decoder*)opaque;
    jlong size = d->env->CallLongMethod(d->reader, d->lengthMethod);
    if (d->env->ExceptionCheck()) return AVERROR_EXIT;
    if (mode == AVSEEK_SIZE) return size < 0 ? AVERROR(ENOSYS) : size;
    mode &= ~AVSEEK_FORCE;
    int64_t next = mode == SEEK_SET ? offset : mode == SEEK_CUR ? d->ioPosition + offset : (mode == SEEK_END && size >= 0 ? size + offset : -1);
    if (next < 0) return AVERROR(EINVAL);
    d->ioPosition = next;
    return next;
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_decoderOpenReader(JNIEnv* e, jobject, jobject reader, jint rate, jint channels) {
    if (rate != 48000 || channels != 2) {
        fail(e, "Unsupported cache mix format");
        return 0;
    }
    auto d = std::make_shared<Decoder>();
    d->rate = rate;
    d->channels = channels;
    d->env = e;
    e->GetJavaVM(&d->vm);
    d->reader = e->NewGlobalRef(reader);
    jclass type = e->GetObjectClass(reader);
    d->readMethod = e->GetMethodID(type, "readAt", "(J[BII)I");
    d->lengthMethod = e->GetMethodID(type, "length", "()J");
    e->DeleteLocalRef(type);
    if (!d->readMethod || !d->lengthMethod) return 0;
    jbyteArray scratch = e->NewByteArray(32768);
    d->scratch = (jbyteArray)e->NewGlobalRef(scratch);
    e->DeleteLocalRef(scratch);
    auto* bytes = (uint8_t*)av_malloc(32768);
    if (!bytes) {
        fail(e, "Cache IO allocation failed");
        return 0;
    }
    d->io = avio_alloc_context(bytes, 32768, 0, d.get(), cacheRead, nullptr, cacheSeek);
    if (!d->io) {
        av_free(bytes);
        fail(e, "Cache IO context failed");
        return 0;
    }
    if (e->CallLongMethod(reader, d->lengthMethod) < 0) d->io->seekable = 0;
    d->format = avformat_alloc_context();
    if (!d->format) {
        fail(e, "Cache demux allocation failed");
        return 0;
    }
    d->format->pb = d->io;
    d->format->flags |= AVFMT_FLAG_CUSTOM_IO;
    d->format->io_open = denyNestedOpen;
    AVDictionary* options = nullptr;
    av_dict_set(&options, "format_whitelist", "wav,mp3,flac,mov,ogg,matroska,webm,aac", 0);
    int status = avformat_open_input(&d->format, nullptr, nullptr, &options);
    av_dict_free(&options);
    return finishDecoder(e, d, status);
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_decoderOpen(JNIEnv* e, jobject, jstring name, jint rate, jint channels) {
    if (rate < 8000 || rate > 192000 || channels != 2) {
        fail(e, "Unsupported mix format");
        return 0;
    }
    auto d = std::make_shared<Decoder>();
    d->rate = rate;
    d->channels = channels;
    d->sourcePath = jstringToUtf8(e, name);
    if (d->sourcePath.empty()) {
        fail(e, "Invalid source path encoding");
        return 0;
    }
    AVDictionary* options = nullptr;
    av_dict_set(&options, "protocol_whitelist", "file", 0);
    av_dict_set(&options, "format_whitelist", "wav,mp3,flac,mov,ogg,matroska,webm,aac", 0);
    int status = avformat_open_input(&d->format, d->sourcePath.c_str(), nullptr, &options);
    av_dict_free(&options);
    return finishDecoder(e, d, status);
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_decoderDuration(JNIEnv* e, jobject, jlong id) {
    auto d = decoder(e, id);
    if (!d) return -1;
    return d->format->duration == AV_NOPTS_VALUE ? -1 : d->format->duration / 1000;
}

static int pump(JNIEnv* e, Decoder* d) {
    while (true) {
        if (d->cursor < d->pending.size()) return 1;
        d->pending.clear();
        d->cursor = 0;
        d->pendingPts = AV_NOPTS_VALUE;
        int rc = avcodec_receive_frame(d->codec, d->frame);
        if (rc == 0) {
            if (d->frame->flags & AV_FRAME_FLAG_CORRUPT) {
                fail(e, "Corrupt decoded audio frame");
                return -1;
            }
            if (!d->resample) {
                if (d->frame->sample_rate < 8000 || d->frame->sample_rate > 384000 ||
                    d->frame->ch_layout.nb_channels < 1 || d->frame->ch_layout.nb_channels > 8) {
                    fail(e, "Unsupported decoded frame format");
                    return -1;
                }
                AVChannelLayout out;
                av_channel_layout_default(&out, d->channels);
                int status = swr_alloc_set_opts2(
                    &d->resample, &out, AV_SAMPLE_FMT_FLT, d->rate,
                    &d->frame->ch_layout, (AVSampleFormat)d->frame->format, d->frame->sample_rate, 0, nullptr);
                av_channel_layout_uninit(&out);
                if (status < 0 || swr_init(d->resample) < 0) {
                    fail(e, "Audio resampler could not open");
                    return -1;
                }
            }
            d->pendingPts = d->frame->pts != AV_NOPTS_VALUE ? d->frame->pts : d->frame->best_effort_timestamp;
            d->pendingRate = d->frame->sample_rate;
            d->pendingIn = d->frame->nb_samples;
            int skip = 0;
            if (d->alignSeek) {
                if (d->pendingPts == AV_NOPTS_VALUE || d->frame->sample_rate != d->sourceRate) {
                    av_frame_unref(d->frame);
                    d->alignSeek = false;
                    d->seekStartOut = -1;
                    continue;
                }
                int64_t grid = d->sourceRate / std::gcd(d->sourceRate, d->rate);
                int64_t offset = av_rescale_q(d->pendingPts, d->format->streams[d->stream]->time_base, AVRational{1, d->sourceRate}) - d->originIn;
                int64_t drop = ((grid - offset % grid) % grid + grid) % grid;
                if (drop >= d->frame->nb_samples) {
                    av_frame_unref(d->frame);
                    continue;
                }
                skip = (int)drop;
                d->alignSeek = false;
                d->seekStartOut = av_rescale(offset + drop, d->rate, d->sourceRate);
            }
            const uint8_t* input[8] = {};
            int bytes = av_get_bytes_per_sample((AVSampleFormat)d->frame->format);
            if (av_sample_fmt_is_planar((AVSampleFormat)d->frame->format)) {
                for (int c = 0; c < d->frame->ch_layout.nb_channels; c++) {
                    input[c] = d->frame->extended_data[c] + (size_t)skip * bytes;
                }
            } else {
                input[0] = d->frame->extended_data[0] + (size_t)skip * bytes * d->frame->ch_layout.nb_channels;
            }
            int count = swr_get_out_samples(d->resample, d->frame->nb_samples - skip);
            if (count < 0 || count > 1048576) {
                fail(e, "Invalid decoded frame size");
                return -1;
            }
            d->pending.resize((size_t)count * d->channels);
            uint8_t* dst = (uint8_t*)d->pending.data();
            count = swr_convert(d->resample, &dst, count, input, d->frame->nb_samples - skip);
            av_frame_unref(d->frame);
            if (count < 0) {
                fail(e, "Audio sample conversion failed");
                return -1;
            }
            d->pending.resize((size_t)count * d->channels);
            continue;
        }
        if (rc == AVERROR_EOF) {
            if (!d->flushed && d->resample) {
                d->flushed = true;
                int count = swr_get_out_samples(d->resample, 0);
                d->pending.resize((size_t)count * d->channels);
                uint8_t* dst = (uint8_t*)d->pending.data();
                count = swr_convert(d->resample, &dst, count, nullptr, 0);
                d->pending.resize(count > 0 ? (size_t)count * d->channels : 0);
                if (count > 0) continue;
            }
            return 0;
        }
        if (rc != AVERROR(EAGAIN)) {
            fail(e, "Corrupt audio frame");
            return -1;
        }
        if (d->eof) return 0;
        d->touched = true;
        while (true) {
            rc = av_read_frame(d->format, d->packet);
            if (rc < 0) {
                if (rc != AVERROR_EOF) {
                    fail(e, "Audio source read failed");
                    return -1;
                }
                d->eof = true;
                avcodec_send_packet(d->codec, nullptr);
                break;
            }
            if (d->packet->stream_index == d->stream) break;
            av_packet_unref(d->packet);
        }
        if (rc >= 0) {
            rc = avcodec_send_packet(d->codec, d->packet);
            av_packet_unref(d->packet);
            if (rc < 0) {
                fail(e, "Corrupt audio packet");
                return -1;
            }
        }
    }
}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_decoderRead(JNIEnv* e, jobject, jlong id, jobject buffer, jint frames) {
    auto d = decoder(e, id);
    if (!d) return -1;
    d->env = e;
    auto* output = (float*)e->GetDirectBufferAddress(buffer);
    auto cap = e->GetDirectBufferCapacity(buffer);
    if (!output || frames < 0 || frames > 1048576 || cap < (int64_t)frames * d->channels * 4) {
        fail(e, "Invalid decoder output buffer");
        return -1;
    }
    std::lock_guard<std::mutex> l(d->mutex);
    int written = 0;
    while (written < frames) {
        int status = pump(e, d.get());
        if (status < 0) return -1;
        if (status == 0) break;
        auto count = std::min((size_t)(frames - written) * d->channels, d->pending.size() - d->cursor);
        memcpy(output + written * d->channels, d->pending.data() + d->cursor, count * 4);
        d->cursor += count;
        written += (int)count / d->channels;
    }
    d->position += written;
    return written;
}

static int64_t sourceFrames(Decoder* d, int64_t ts, int rate) {
    return av_rescale_q(ts, d->format->streams[d->stream]->time_base, AVRational{1, rate});
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_decoderIndexedSeek(JNIEnv* e, jobject, jlong id, jlong frame) {
    auto d = decoder(e, id);
    if (!d) return -1;
    d->env = e;
    if (frame < 0) {
        fail(e, "Invalid seek frame");
        return -1;
    }
    std::lock_guard<std::mutex> l(d->mutex);
    AVStream* st = d->format->streams[d->stream];
    if (!d->format->pb || !(d->format->pb->seekable & AVIO_SEEKABLE_NORMAL)) return -2;
    if (avformat_index_get_entries_count(st) <= 0) return -3;
    if (!d->originKnown) {
        if (d->touched || d->position > 0) return -8;
        int status = pump(e, d.get());
        if (status < 0) return -1;
        if (status == 0 || d->pendingPts == AV_NOPTS_VALUE) return -6;
        int rate = d->pendingRate;
        int64_t firstLength = d->pendingIn;
        d->pending.clear();
        d->cursor = 0;
        status = pump(e, d.get());
        if (status < 0) return -1;
        if (status == 0 || d->pendingPts == AV_NOPTS_VALUE || d->pendingRate != rate) return -6;
        d->sourceRate = rate;
        d->originIn = sourceFrames(d.get(), d->pendingPts, rate) - firstLength;
        d->originKnown = true;
    }
    int64_t preroll = 4096;
    if (st->codecpar->seek_preroll > 0) {
        preroll += av_rescale(st->codecpar->seek_preroll, d->rate, st->codecpar->sample_rate > 0 ? st->codecpar->sample_rate : d->rate);
    }
    int64_t wanted = std::max<int64_t>(0, av_rescale(std::max<int64_t>(0, frame - preroll), d->sourceRate, d->rate) + d->originIn);
    int64_t ts = av_rescale_q(wanted, AVRational{1, d->sourceRate}, st->time_base);
    if (st->start_time != AV_NOPTS_VALUE && ts < st->start_time) ts = st->start_time;
    if (av_seek_frame(d->format, d->stream, ts, AVSEEK_FLAG_BACKWARD) < 0) return -4;
    avcodec_flush_buffers(d->codec);
    swr_free(&d->resample);
    d->pending.clear();
    d->cursor = 0;
    d->eof = false;
    d->flushed = false;
    d->pendingPts = AV_NOPTS_VALUE;
    d->alignSeek = true;
    d->seekStartOut = -1;
    int64_t position = -1;
    while (true) {
        int status = pump(e, d.get());
        if (status < 0) return -1;
        if (status == 0) return -5;
        if (position < 0) {
            if (d->seekStartOut < 0) return -6;
            position = d->seekStartOut;
            if (position > frame) return -7;
        }
        int64_t count = (int64_t)(d->pending.size() / d->channels);
        if (position + count > frame) {
            d->cursor = (size_t)(frame - position) * d->channels;
            break;
        }
        position += count;
        d->pending.clear();
        d->cursor = 0;
    }
    d->position = frame;
    return frame;
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_decoderRewind(JNIEnv* e, jobject object, jlong id) {
    auto old = decoder(e, id);
    if (!old) return;
    jlong replacement = 0;
    if (old->reader) {
        replacement = Java_com_musicglass_desktop_NativeAudio_decoderOpenReader(e, object, old->reader, old->rate, old->channels);
    } else {
        jstring name = e->NewStringUTF(old->sourcePath.c_str());
        replacement = Java_com_musicglass_desktop_NativeAudio_decoderOpen(e, object, name, old->rate, old->channels);
        e->DeleteLocalRef(name);
    }
    if (!replacement) return;
    std::lock_guard<std::mutex> l(handlesMutex);
    decoders[id] = decoders.at(replacement);
    decoders.erase(replacement);
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_decoderClose(JNIEnv*, jobject, jlong id) {
    std::lock_guard<std::mutex> l(handlesMutex);
    decoders.erase(id);
}

extern "C" JNIEXPORT jstring JNICALL Java_com_musicglass_desktop_NativeAudio_version(JNIEnv* e, jobject) {
    return e->NewStringUTF(av_version_info());
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_com_musicglass_desktop_NativeAudio_decoderTags(JNIEnv* e, jobject, jlong id) {
    auto d = decoder(e, id);
    if (!d) return nullptr;
    auto findTag = [&](const char* key) -> const char* {
        if (auto* entry = av_dict_get(d->format->metadata, key, nullptr, 0)) return entry->value;
        if (d->stream >= 0) {
            if (auto* entry = av_dict_get(d->format->streams[d->stream]->metadata, key, nullptr, 0)) return entry->value;
        }
        return nullptr;
    };
    const char* values[5] = {findTag("title"), findTag("artist"), findTag("album"), findTag("track"), findTag("album_artist")};
    jclass strClass = e->FindClass("java/lang/String");
    jobjectArray result = e->NewObjectArray(5, strClass, nullptr);
    for (int i = 0; i < 5; i++) {
        if (values[i]) e->SetObjectArrayElement(result, i, e->NewStringUTF(values[i]));
    }
    return result;
}

extern "C" JNIEXPORT jstring JNICALL Java_com_musicglass_desktop_NativeAudio_decoderCodecName(JNIEnv* e, jobject, jlong id) {
    auto d = decoder(e, id);
    return d ? e->NewStringUTF(avcodec_get_name(d->codec->codec_id)) : nullptr;
}

extern "C" JNIEXPORT jbyteArray JNICALL Java_com_musicglass_desktop_NativeAudio_decoderArtwork(JNIEnv* e, jobject, jlong id) {
    auto d = decoder(e, id);
    if (!d) return nullptr;
    for (unsigned i = 0; i < d->format->nb_streams; i++) {
        AVStream* st = d->format->streams[i];
        if ((st->disposition & AV_DISPOSITION_ATTACHED_PIC) && st->attached_pic.size > 0 && st->attached_pic.size <= 16 * 1024 * 1024) {
            jbyteArray arr = e->NewByteArray(st->attached_pic.size);
            e->SetByteArrayRegion(arr, 0, st->attached_pic.size, (const jbyte*)st->attached_pic.data);
            return arr;
        }
    }
    return nullptr;
}

extern "C" JNIEXPORT jstring JNICALL Java_com_musicglass_desktop_NativeAudio_decoderProfile(JNIEnv* e, jobject, jlong id) {
    auto d = decoder(e, id);
    if (!d) return nullptr;
    const char* value = avcodec_profile_name(d->codec->codec_id, d->codec->profile);
    return e->NewStringUTF(value ? value : "unspecified");
}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_decoderSourceRate(JNIEnv* e, jobject, jlong id) {
    auto d = decoder(e, id);
    return d ? d->codec->sample_rate : 0;
}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_decoderSourceChannels(JNIEnv* e, jobject, jlong id) {
    auto d = decoder(e, id);
    return d ? d->codec->ch_layout.nb_channels : 0;
}

// --- PulseAudio / PipeWire endpoint listing ---

struct PulseEnumState {
    std::string defaultSink;
    struct Entry {
        std::string id;
        std::string name;
    };
    std::vector<Entry> sinks;
    bool serverDone = false;
    bool listDone = false;
};

static std::vector<std::string> queryPulseEndpoints() {
    PulseEnumState st;
    pa_mainloop* ml = pa_mainloop_new();
    if (!ml) return {};
    pa_mainloop_api* api = pa_mainloop_get_api(ml);
    pa_context* ctx = pa_context_new(api, "Riff");
    if (!ctx) {
        pa_mainloop_free(ml);
        return {};
    }
    bool connected = false;
    bool failed = false;
    struct StateBundle {
        bool* connected;
        bool* failed;
    } bundle{&connected, &failed};
    pa_context_set_state_callback(ctx, [](pa_context* c, void* ud) {
        auto* b = (StateBundle*)ud;
        auto s = pa_context_get_state(c);
        if (s == PA_CONTEXT_READY) *b->connected = true;
        else if (s == PA_CONTEXT_FAILED || s == PA_CONTEXT_TERMINATED) *b->failed = true;
    }, &bundle);

    if (pa_context_connect(ctx, nullptr, PA_CONTEXT_NOFLAGS, nullptr) < 0) {
        pa_context_unref(ctx);
        pa_mainloop_free(ml);
        return {};
    }
    int64_t deadline = monotonicUs() + 2000000;
    while (!connected && !failed && monotonicUs() < deadline) {
        pa_mainloop_iterate(ml, 0, nullptr);
        std::this_thread::sleep_for(std::chrono::milliseconds(2));
    }
    if (connected) {
        pa_operation* op1 = pa_context_get_server_info(ctx, [](pa_context*, const pa_server_info* info, void* ud) {
            auto* s = (PulseEnumState*)ud;
            if (info && info->default_sink_name) s->defaultSink = info->default_sink_name;
            s->serverDone = true;
        }, &st);
        pa_operation* op2 = pa_context_get_sink_info_list(ctx, [](pa_context*, const pa_sink_info* info, int eol, void* ud) {
            auto* s = (PulseEnumState*)ud;
            if (eol > 0) {
                s->listDone = true;
                return;
            }
            if (info && info->name) {
                std::string desc = (info->description && info->description[0]) ? info->description : info->name;
                s->sinks.push_back({info->name, desc});
            }
        }, &st);
        while ((!st.serverDone || !st.listDone) && !failed && monotonicUs() < deadline) {
            pa_mainloop_iterate(ml, 0, nullptr);
            std::this_thread::sleep_for(std::chrono::milliseconds(2));
        }
        if (op1) pa_operation_unref(op1);
        if (op2) pa_operation_unref(op2);
    }
    pa_context_disconnect(ctx);
    pa_context_unref(ctx);
    pa_mainloop_free(ml);

    std::vector<std::string> out;
    out.reserve(st.sinks.size() * 3);
    for (const auto& entry : st.sinks) {
        if (out.size() >= 384) break;
        out.push_back(entry.id);
        out.push_back(entry.name);
        out.push_back(entry.id == st.defaultSink ? "1" : "0");
    }
    return out;
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_com_musicglass_desktop_NativeAudio_endpointList(JNIEnv* e, jobject) {
    auto values = queryPulseEndpoints();
    jclass strClass = e->FindClass("java/lang/String");
    jobjectArray result = e->NewObjectArray((jsize)values.size(), strClass, nullptr);
    for (size_t i = 0; i < values.size(); i++) {
        e->SetObjectArrayElement(result, (jsize)i, e->NewStringUTF(values[i].c_str()));
    }
    return result;
}

// --- PulseAudio / PipeWire render thread ---

static void renderLoop(Sink* s) {
    pa_sample_spec spec{};
    spec.format = PA_SAMPLE_FLOAT32LE;
    spec.rate = 48000;
    spec.channels = 2;

    pa_buffer_attr attr{};
    attr.maxlength = (uint32_t)-1;
    attr.tlength = 48000 * 2 * 4 / 20; // ~50 ms low-latency target
    attr.prebuf = (uint32_t)-1;
    attr.minreq = (uint32_t)-1;
    attr.fragsize = (uint32_t)-1;

    int err = 0;
    const char* device = s->requestedDeviceId.empty() ? nullptr : s->requestedDeviceId.c_str();
    pa_simple* pa = pa_simple_new(nullptr, "Riff", PA_STREAM_PLAYBACK, device, "Music", &spec, nullptr, &attr, &err);
    {
        std::lock_guard<std::mutex> l(s->stateMutex);
        if (!pa) s->failed = true;
        s->ready = true;
    }
    s->readyCv.notify_all();
    if (!pa) return;

    constexpr int chunkFrames = 480; // 10 ms at 48 kHz
    std::vector<float> chunk((size_t)chunkFrames * 2, 0.f);

    while (!s->stopping) {
        if (s->resetReq.exchange(false)) {
            int flushErr = 0;
            pa_simple_flush(pa, &flushErr);
            s->read = s->write.load();
            s->presented = 0;
            {
                std::lock_guard<std::mutex> l(s->stateMutex);
                s->resetDone = true;
            }
            s->readyCv.notify_all();
        }
        if (!s->playing) {
            std::unique_lock<std::mutex> l(s->wakeMutex);
            s->wakeCv.wait_for(l, std::chrono::milliseconds(15));
            continue;
        }
        int64_t r = s->read.load();
        int64_t avail = s->write.load() - r;
        int take = (int)std::min<int64_t>(chunkFrames, avail);
        for (int i = 0; i < take; i++) {
            size_t idx = (size_t)((r + i) % Sink::capacity) * 2;
            chunk[(size_t)i * 2] = s->ring[idx];
            chunk[(size_t)i * 2 + 1] = s->ring[idx + 1];
        }
        if (take < chunkFrames) {
            std::fill(chunk.begin() + (size_t)take * 2, chunk.end(), 0.f);
            s->underruns += (chunkFrames - take);
        }
        s->read = r + take;

        int writeErr = 0;
        if (pa_simple_write(pa, chunk.data(), chunk.size() * sizeof(float), &writeErr) < 0) {
            s->failed = true;
            break;
        }
        s->presented += take;
    }

    int drainErr = 0;
    pa_simple_flush(pa, &drainErr);
    pa_simple_free(pa);
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_sinkOpen(JNIEnv* e, jobject, jstring requested) {
    auto s = std::make_shared<Sink>();
    if (requested) {
        s->requestedDeviceId = jstringToUtf8(e, requested);
        if (s->requestedDeviceId.empty() || s->requestedDeviceId.size() > 4096) {
            fail(e, "Invalid endpoint identifier");
            return 0;
        }
    }
    s->thread = std::thread(renderLoop, s.get());
    {
        std::unique_lock<std::mutex> l(s->stateMutex);
        bool ok = s->readyCv.wait_for(l, std::chrono::seconds(10), [&] { return s->ready; });
        if (!ok || s->failed) {
            fail(e, "Linux PulseAudio/PipeWire endpoint could not open");
            return 0;
        }
    }
    auto id = nextHandle++;
    {
        std::lock_guard<std::mutex> l(handlesMutex);
        sinks[id] = s;
    }
    return id;
}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_sinkWrite(JNIEnv* e, jobject, jlong id, jobject buffer, jint frames) {
    auto s = sink(e, id);
    if (!s) return -1;
    auto* data = (float*)e->GetDirectBufferAddress(buffer);
    if (!data || frames < 0 || e->GetDirectBufferCapacity(buffer) < (int64_t)frames * 8) {
        fail(e, "Invalid endpoint PCM buffer");
        return -1;
    }
    if (s->failed) {
        fail(e, "Audio endpoint was lost");
        return -1;
    }
    std::lock_guard<std::mutex> l(s->producer);
    auto now = monotonicUs();
    auto previous = s->lastProducerUs.exchange(now);
    if (previous && s->playing) {
        int64_t gap = now - previous;
        if (gap > s->maxProducerGapUs) s->maxProducerGapUs = gap;
    }
    auto w = s->write.load();
    int count = (int)std::min<int64_t>(frames, Sink::capacity - (w - s->read.load()));
    for (int i = 0; i < count; i++) {
        size_t idx = (size_t)((w + i) % Sink::capacity) * 2;
        s->ring[idx] = data[i * 2];
        s->ring[idx + 1] = data[i * 2 + 1];
    }
    s->write = w + count;
    s->wakeCv.notify_one();
    return count;
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_sinkPlaying(JNIEnv* e, jobject, jlong id, jboolean value) {
    auto s = sink(e, id);
    if (s) {
        s->playing = (value != 0);
        if (!value) s->lastProducerUs = 0;
        s->wakeCv.notify_one();
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_sinkReset(JNIEnv* e, jobject, jlong id) {
    auto s = sink(e, id);
    if (!s) return;
    {
        std::lock_guard<std::mutex> l(s->stateMutex);
        s->resetDone = false;
    }
    s->resetReq = true;
    s->wakeCv.notify_all();
    std::unique_lock<std::mutex> l(s->stateMutex);
    if (!s->readyCv.wait_for(l, std::chrono::seconds(5), [&] { return s->resetDone || s->failed.load(); })) {
        fail(e, "Audio endpoint reset timed out");
    }
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_sinkPosition(JNIEnv* e, jobject, jlong id) {
    auto s = sink(e, id);
    if (s && s->failed) {
        fail(e, "Audio endpoint was lost");
        return 0;
    }
    return s ? s->presented.load() : 0;
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_sinkUnderruns(JNIEnv* e, jobject, jlong id) {
    auto s = sink(e, id);
    return s ? s->underruns.load() : 0;
}

extern "C" JNIEXPORT jlongArray JNICALL Java_com_musicglass_desktop_NativeAudio_sinkTelemetry(JNIEnv* e, jobject, jlong id) {
    auto s = sink(e, id);
    jlong values[5] = {0, 0, s ? s->maxProducerGapUs.load() : 0, 0, s ? s->underruns.load() : 0};
    auto out = e->NewLongArray(5);
    e->SetLongArrayRegion(out, 0, 5, values);
    return out;
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_sinkClose(JNIEnv*, jobject, jlong id) {
    std::lock_guard<std::mutex> l(handlesMutex);
    sinks.erase(id);
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_captureLoopback(JNIEnv* e, jobject, jobject, jint) {
    fail(e, "Loopback capture is diagnostic-only on Windows");
    return 0;
}

// --- Diagnostics & audio thread registration ---

extern "C" JNIEXPORT jlongArray JNICALL Java_com_musicglass_desktop_NativeAudio_handleCounts(JNIEnv* e, jobject) {
    std::lock_guard<std::mutex> l(handlesMutex);
    jlong counts[2] = {(jlong)decoders.size(), (jlong)sinks.size()};
    auto result = e->NewLongArray(2);
    e->SetLongArrayRegion(result, 0, 2, counts);
    return result;
}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_processHandleCount(JNIEnv*, jobject) {
    DIR* dir = opendir("/proc/self/fd");
    if (!dir) return -1;
    int count = 0;
    while (readdir(dir)) count++;
    closedir(dir);
    return std::max(0, count - 2);
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_audioThreadEnter(JNIEnv*, jobject) {
    audioThreadRegs++;
    return nextHandle++;
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_audioThreadLeave(JNIEnv*, jobject, jlong) {
    int prev = audioThreadRegs.load();
    if (prev > 0) audioThreadRegs--;
}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_audioThreadRegistrationCount(JNIEnv*, jobject) {
    return audioThreadRegs.load();
}

// --- SoundTouch tempo / pitch ---

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_tempoOpen(JNIEnv* e, jobject, jfloat speed, jint pitchSteps) {
    if (!std::isfinite(speed) || speed < .5f || speed > 2.f || pitchSteps < -6 || pitchSteps > 6) {
        fail(e, "Invalid tempo/pitch pair");
        return 0;
    }
    try {
        auto t = std::make_shared<Tempo>();
        t->engine.setSampleRate(48000);
        t->engine.setChannels(2);
        t->engine.setSetting(SETTING_USE_QUICKSEEK, 0);
        t->engine.setTempo(speed);
        t->engine.setPitch(std::pow(2.0, pitchSteps / 12.0));
        auto id = nextHandle++;
        std::lock_guard<std::mutex> lock(handlesMutex);
        tempos[id] = t;
        return id;
    } catch (const std::exception&) {
        fail(e, "Pitch-preserving engine initialization failed");
        return 0;
    }
}

static float* tempoBuffer(JNIEnv* e, jobject buffer, jint frames) {
    auto* data = (float*)e->GetDirectBufferAddress(buffer);
    if (!data || frames < 1 || frames > 4096 || e->GetDirectBufferCapacity(buffer) < (int64_t)frames * 8) {
        fail(e, "Invalid tempo PCM buffer");
        return nullptr;
    }
    return data;
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_tempoPut(JNIEnv* e, jobject, jlong id, jobject buffer, jint frames) {
    auto t = tempo(e, id);
    if (!t) return;
    auto* data = tempoBuffer(e, buffer, frames);
    if (!data) return;
    for (int i = 0; i < frames * 2; i++) {
        if (!std::isfinite(data[i]) || std::abs(data[i]) > 1000000.f) {
            fail(e, "Corrupt audio PCM supplied to tempo engine");
            return;
        }
    }
    try {
        std::lock_guard<std::mutex> lock(t->mutex);
        t->engine.putSamples(data, frames);
    } catch (const std::exception&) {
        fail(e, "Pitch-preserving PCM input failed");
    }
}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_tempoRead(JNIEnv* e, jobject, jlong id, jobject buffer, jint frames) {
    auto t = tempo(e, id);
    if (!t) return 0;
    auto* data = tempoBuffer(e, buffer, frames);
    if (!data) return 0;
    try {
        std::lock_guard<std::mutex> lock(t->mutex);
        return t->engine.receiveSamples(data, frames);
    } catch (const std::exception&) {
        fail(e, "Pitch-preserving PCM output failed");
        return 0;
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_tempoFlush(JNIEnv* e, jobject, jlong id) {
    auto t = tempo(e, id);
    if (t) {
        try {
            std::lock_guard<std::mutex> lock(t->mutex);
            t->engine.flush();
        } catch (const std::exception&) {
            fail(e, "Pitch-preserving flush failed");
        }
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_tempoClear(JNIEnv* e, jobject, jlong id) {
    auto t = tempo(e, id);
    if (t) {
        std::lock_guard<std::mutex> lock(t->mutex);
        t->engine.clear();
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_tempoClose(JNIEnv*, jobject, jlong id) {
    std::lock_guard<std::mutex> lock(handlesMutex);
    tempos.erase(id);
}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_tempoHandleCount(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(handlesMutex);
    return (jint)tempos.size();
}

extern "C" JNIEXPORT jstring JNICALL Java_com_musicglass_desktop_NativeAudio_tempoVersion(JNIEnv* e, jobject) {
    return e->NewStringUTF(soundtouch::SoundTouch::getVersionString());
}

// --- M4A Export ---

struct M4aJob {
    AVFormatContext *input = nullptr, *output = nullptr;
    AVIOContext* inputIo = nullptr;
    AVCodecContext *decode = nullptr, *encode = nullptr;
    SwrContext* swr = nullptr;
    AVAudioFifo* fifo = nullptr;
    AVPacket* packet = av_packet_alloc();
    AVFrame* frame = av_frame_alloc();
    ~M4aJob() {
        av_packet_free(&packet);
        av_frame_free(&frame);
        if (fifo) av_audio_fifo_free(fifo);
        swr_free(&swr);
        avcodec_free_context(&decode);
        avcodec_free_context(&encode);
        avformat_close_input(&input);
        if (inputIo) avio_closep(&inputIo);
        if (output) {
            if (output->pb) avio_closep(&output->pb);
            avformat_free_context(output);
        }
    }
};

static int m4aRun(JNIEnv* e, jstring source, jstring target, jobject callback, bool convert) {
    std::string from = jstringToUtf8(e, source);
    std::string to = jstringToUtf8(e, target);
    if (from.empty() || to.empty() || from[0] != '/' || to[0] != '/' || from == to) return AVERROR(EINVAL);
    jclass cls = e->GetObjectClass(callback);
    jmethodID update = e->GetMethodID(cls, "update", "(F)Z");
    e->DeleteLocalRef(cls);
    if (!update) return AVERROR_EXIT;
    auto alive = [&](float progress) {
        jboolean ok = e->CallBooleanMethod(callback, update, std::clamp(progress, 0.f, 1.f));
        return !e->ExceptionCheck() && ok;
    };
    if (!alive(0)) return AVERROR_EXIT;
    M4aJob j;
    if (!j.packet || !j.frame) return AVERROR(ENOMEM);
    j.input = avformat_alloc_context();
    if (!j.input) return AVERROR(ENOMEM);
    j.input->io_open = denyNestedOpen;
    AVDictionary* opts = nullptr;
    av_dict_set(&opts, "protocol_whitelist", "file", 0);
    av_dict_set(&opts, "format_whitelist", "mov,ogg,matroska,webm,aac", 0);
    int status = avio_open2(&j.inputIo, from.c_str(), AVIO_FLAG_READ, nullptr, &opts);
    if (status >= 0) {
        j.input->pb = j.inputIo;
        j.input->flags |= AVFMT_FLAG_CUSTOM_IO;
        status = avformat_open_input(&j.input, from.c_str(), nullptr, &opts);
    }
    av_dict_free(&opts);
    if (status < 0) return status;
    if ((status = avformat_find_stream_info(j.input, nullptr)) < 0) return status;
    const AVCodec* decoderCodec = nullptr;
    int index = av_find_best_stream(j.input, AVMEDIA_TYPE_AUDIO, -1, -1, &decoderCodec, 0);
    if (index < 0) return index;
    auto* input = j.input->streams[index];
    auto id = input->codecpar->codec_id;
    if (convert ? (id != AV_CODEC_ID_OPUS && id != AV_CODEC_ID_VORBIS) : (id != AV_CODEC_ID_AAC)) return AVERROR(EINVAL);
    if ((status = avformat_alloc_output_context2(&j.output, nullptr, "ipod", to.c_str())) < 0 || !j.output) return AVERROR(ENOMEM);
    auto* output = avformat_new_stream(j.output, nullptr);
    if (!output) return AVERROR(ENOMEM);
    if (!convert) {
        if ((status = avcodec_parameters_copy(output->codecpar, input->codecpar)) < 0) return status;
        output->codecpar->codec_tag = 0;
        output->time_base = input->time_base;
    } else {
        j.decode = avcodec_alloc_context3(decoderCodec);
        if (!j.decode) return AVERROR(ENOMEM);
        if ((status = avcodec_parameters_to_context(j.decode, input->codecpar)) < 0 ||
            (status = avcodec_open2(j.decode, decoderCodec, nullptr)) < 0) return status;
        if (j.decode->sample_rate < 8000 || j.decode->sample_rate > 192000 ||
            j.decode->ch_layout.nb_channels < 1 || j.decode->ch_layout.nb_channels > 8) return AVERROR(EINVAL);
        const AVCodec* encoder = avcodec_find_encoder(AV_CODEC_ID_AAC);
        if (!encoder) return AVERROR_ENCODER_NOT_FOUND;
        j.encode = avcodec_alloc_context3(encoder);
        if (!j.encode) return AVERROR(ENOMEM);
        int rate = 48000;
#if LIBAVCODEC_VERSION_INT >= AV_VERSION_INT(61, 13, 100)
        const int* rates = nullptr;
        int rateCount = 0;
        if (avcodec_get_supported_config(j.encode, encoder, AV_CODEC_CONFIG_SAMPLE_RATE, 0, (const void**)&rates, &rateCount) >= 0 && rates && rateCount > 0) {
            rate = rates[0];
            for (int k = 1; k < rateCount; k++) {
                if (std::abs(rates[k] - j.decode->sample_rate) < std::abs(rate - j.decode->sample_rate)) rate = rates[k];
            }
        }
#else
        if (encoder->supported_samplerates && encoder->supported_samplerates[0]) {
            rate = encoder->supported_samplerates[0];
            for (int k = 1; encoder->supported_samplerates[k]; k++) {
                int r = encoder->supported_samplerates[k];
                if (std::abs(r - j.decode->sample_rate) < std::abs(rate - j.decode->sample_rate)) rate = r;
            }
        }
#endif
        j.encode->sample_rate = rate;
        j.encode->sample_fmt = AV_SAMPLE_FMT_FLTP;
        j.encode->bit_rate = 256000;
#ifdef AV_PROFILE_AAC_LOW
        j.encode->profile = AV_PROFILE_AAC_LOW;
#else
        j.encode->profile = FF_PROFILE_AAC_LOW;
#endif
        if ((status = av_channel_layout_copy(&j.encode->ch_layout, &j.decode->ch_layout)) < 0) return status;
        j.encode->time_base = AVRational{1, j.encode->sample_rate};
        if (j.output->oformat->flags & AVFMT_GLOBALHEADER) j.encode->flags |= AV_CODEC_FLAG_GLOBAL_HEADER;
        if ((status = avcodec_open2(j.encode, encoder, nullptr)) < 0) return status;
        if ((status = avcodec_parameters_from_context(output->codecpar, j.encode)) < 0) return status;
        output->time_base = j.encode->time_base;
        if ((status = swr_alloc_set_opts2(&j.swr, &j.encode->ch_layout, j.encode->sample_fmt, j.encode->sample_rate,
                                          &j.decode->ch_layout, j.decode->sample_fmt, j.decode->sample_rate, 0, nullptr)) < 0 ||
            (status = swr_init(j.swr)) < 0) return status;
        j.fifo = av_audio_fifo_alloc(j.encode->sample_fmt, j.encode->ch_layout.nb_channels, 1024);
        if (!j.fifo) return AVERROR(ENOMEM);
    }
    if ((status = avio_open(&j.output->pb, to.c_str(), AVIO_FLAG_WRITE)) < 0) return status;
    if ((status = avformat_write_header(j.output, nullptr)) < 0) return status;
    int64_t samples = 0;
    bool wrote = false;
    auto writePackets = [&]() -> int {
        while (true) {
            int r = avcodec_receive_packet(j.encode, j.packet);
            if (r == AVERROR(EAGAIN) || r == AVERROR_EOF) return 0;
            if (r < 0) return r;
            av_packet_rescale_ts(j.packet, j.encode->time_base, output->time_base);
            j.packet->stream_index = output->index;
            j.packet->pos = -1;
            r = av_interleaved_write_frame(j.output, j.packet);
            av_packet_unref(j.packet);
            if (r < 0) return r;
            wrote = true;
        }
    };
    auto drainFifo = [&](bool last) -> int {
        while (av_audio_fifo_size(j.fifo) >= j.encode->frame_size || (last && av_audio_fifo_size(j.fifo) > 0)) {
            if (!alive(j.input->duration > 0 ? (float)((double)samples / j.encode->sample_rate * AV_TIME_BASE / j.input->duration) : 0)) return AVERROR_EXIT;
            AVFrame* f = av_frame_alloc();
            if (!f) return AVERROR(ENOMEM);
            f->nb_samples = std::min(av_audio_fifo_size(j.fifo), j.encode->frame_size);
            f->format = j.encode->sample_fmt;
            f->sample_rate = j.encode->sample_rate;
            int r = av_channel_layout_copy(&f->ch_layout, &j.encode->ch_layout);
            if (r >= 0) r = av_frame_get_buffer(f, 0);
            if (r >= 0 && av_audio_fifo_read(j.fifo, (void**)f->data, f->nb_samples) != f->nb_samples) r = AVERROR(EIO);
            f->pts = samples;
            samples += f->nb_samples;
            if (r >= 0) r = avcodec_send_frame(j.encode, f);
            av_frame_free(&f);
            if (r < 0) return r;
            r = writePackets();
            if (r < 0) return r;
        }
        return 0;
    };
    auto resample = [&](AVFrame* inputFrame) -> int {
        int count = swr_get_out_samples(j.swr, inputFrame ? inputFrame->nb_samples : 0);
        if (count < 0 || count > 1048576) return AVERROR(EINVAL);
        if (count == 0) return 0;
        AVFrame* f = av_frame_alloc();
        if (!f) return AVERROR(ENOMEM);
        f->nb_samples = count;
        f->format = j.encode->sample_fmt;
        f->sample_rate = j.encode->sample_rate;
        int r = av_channel_layout_copy(&f->ch_layout, &j.encode->ch_layout);
        if (r >= 0) r = av_frame_get_buffer(f, 0);
        if (r >= 0) r = swr_convert(j.swr, f->data, count, inputFrame ? (const uint8_t**)inputFrame->extended_data : nullptr, inputFrame ? inputFrame->nb_samples : 0);
        if (r > 0) {
            int n = r;
            if (av_audio_fifo_realloc(j.fifo, av_audio_fifo_size(j.fifo) + n) < 0) r = AVERROR(ENOMEM);
            else if (av_audio_fifo_write(j.fifo, (void**)f->data, n) != n) r = AVERROR(EIO);
            else r = 0;
        }
        av_frame_free(&f);
        return r < 0 ? r : drainFifo(false);
    };
    auto receiveFrames = [&]() -> int {
        while (true) {
            int r = avcodec_receive_frame(j.decode, j.frame);
            if (r == AVERROR(EAGAIN) || r == AVERROR_EOF) return 0;
            if (r < 0) return r;
            r = resample(j.frame);
            av_frame_unref(j.frame);
            if (r < 0) return r;
        }
    };
    while ((status = av_read_frame(j.input, j.packet)) >= 0) {
        if (!alive(j.input->duration > 0 && j.packet->pts != AV_NOPTS_VALUE ? (float)(j.packet->pts * av_q2d(input->time_base) * AV_TIME_BASE / j.input->duration) : 0)) return AVERROR_EXIT;
        if (j.packet->stream_index != index) {
            av_packet_unref(j.packet);
            continue;
        }
        if (!convert) {
            av_packet_rescale_ts(j.packet, input->time_base, output->time_base);
            j.packet->stream_index = output->index;
            j.packet->pos = -1;
            status = av_interleaved_write_frame(j.output, j.packet);
            wrote = true;
        } else {
            status = avcodec_send_packet(j.decode, j.packet);
        }
        av_packet_unref(j.packet);
        if (status < 0) return status;
        if (convert && (status = receiveFrames()) < 0) return status;
    }
    if (status != AVERROR_EOF) return status;
    if (convert) {
        if ((status = avcodec_send_packet(j.decode, nullptr)) < 0 ||
            (status = receiveFrames()) < 0 ||
            (status = resample(nullptr)) < 0 ||
            (status = drainFifo(true)) < 0) return status;
        if ((status = avcodec_send_frame(j.encode, nullptr)) < 0 || (status = writePackets()) < 0) return status;
    }
    if (!wrote || !alive(1)) return AVERROR_EXIT;
    if ((status = av_write_trailer(j.output)) < 0) return status;
    avio_flush(j.output->pb);
    if (j.output->pb->error < 0) return j.output->pb->error;
    return avio_closep(&j.output->pb);
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_exportAac(JNIEnv* e, jobject, jstring source, jstring target, jobject progress) {
    try {
        int code = progress ? m4aRun(e, source, target, progress, false) : AVERROR(EINVAL);
        if (code < 0) {
            char detail[AV_ERROR_MAX_STRING_SIZE];
            av_strerror(code, detail, sizeof(detail));
            std::string message = "AAC export failed: " + std::to_string(code) + " (" + detail + ")";
            fail(e, message.c_str());
        }
    } catch (const std::exception&) {
        fail(e, "AAC export failed");
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_exportConvertAac(JNIEnv* e, jobject, jstring source, jstring target, jobject progress) {
    try {
        int code = progress ? m4aRun(e, source, target, progress, true) : AVERROR(EINVAL);
        if (code < 0) {
            char detail[AV_ERROR_MAX_STRING_SIZE];
            av_strerror(code, detail, sizeof(detail));
            std::string message = "AAC conversion failed: " + std::to_string(code) + " (" + detail + ")";
            fail(e, message.c_str());
        }
    } catch (const std::exception&) {
        fail(e, "AAC conversion failed");
    }
}

// --- Linux route watch ---

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_routeWatchOpen(JNIEnv* e, jobject, jstring requested) {
    auto w = std::make_shared<RouteWatch>();
    if (requested) w->requested = jstringToUtf8(e, requested);
    auto id = nextHandle++;
    std::lock_guard<std::mutex> l(handlesMutex);
    routeWatches[id] = w;
    return id;
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_com_musicglass_desktop_NativeAudio_routeWatchPoll(JNIEnv* e, jobject, jlong id) {
    std::shared_ptr<RouteWatch> w;
    {
        std::lock_guard<std::mutex> l(handlesMutex);
        auto it = routeWatches.find(id);
        if (it != routeWatches.end()) w = it->second;
    }
    jclass strClass = e->FindClass("java/lang/String");
    if (!w) return e->NewObjectArray(0, strClass, nullptr);
    std::lock_guard<std::mutex> l(w->mutex);
    if (w->emittedInitial) return e->NewObjectArray(0, strClass, nullptr);
    w->emittedInitial = true;
    auto endpoints = queryPulseEndpoints();
    std::string activeId = w->requested;
    if (activeId.empty() && endpoints.size() >= 3) {
        activeId = endpoints[0];
        for (size_t i = 0; i + 2 < endpoints.size(); i += 3) {
            if (endpoints[i + 2] == "1") {
                activeId = endpoints[i];
                break;
            }
        }
    }
    if (activeId.empty()) return e->NewObjectArray(0, strClass, nullptr);
    jobjectArray out = e->NewObjectArray(5, strClass, nullptr);
    e->SetObjectArrayElement(out, 0, e->NewStringUTF(activeId.c_str()));
    e->SetObjectArrayElement(out, 1, e->NewStringUTF("1"));
    e->SetObjectArrayElement(out, 2, e->NewStringUTF("0"));
    e->SetObjectArrayElement(out, 3, e->NewStringUTF("1.0"));
    e->SetObjectArrayElement(out, 4, e->NewStringUTF("0"));
    return out;
}

extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_routeWatchClose(JNIEnv*, jobject, jlong id) {
    std::lock_guard<std::mutex> l(handlesMutex);
    routeWatches.erase(id);
}

extern "C" JNIEXPORT jlongArray JNICALL Java_com_musicglass_desktop_NativeAudio_routeWatchContractProbe(JNIEnv* e, jobject) {
    jlong values[3] = {0, 0, 0};
    auto out = e->NewLongArray(3);
    e->SetLongArrayRegion(out, 0, 3, values);
    return out;
}
