#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <audioclient.h>
#include <endpointvolume.h>
#include <audiopolicy.h>
#include <sstream>
#include <iomanip>
#include <locale>
#include <mmdeviceapi.h>
#include <functiondiscoverykeys_devpkey.h>
#include <propvarutil.h>
#include <avrt.h>
#include <jni.h>
#include <SoundTouch.h>
#include <cmath>
#include <algorithm>
#include <cstring>
#include <exception>
#include <stdint.h>
#include <math.h>
#include <string>
#include <errno.h>
#include <vector>
#include <atomic>
#include <mutex>
#include <memory>
#include <numeric>
#include <unordered_map>
extern "C" {
#include <libavformat/avformat.h>
#include <libavcodec/avcodec.h>
#include <libswresample/swresample.h>
#include <libavutil/channel_layout.h>
#include <libavutil/audio_fifo.h>
#include <libavutil/samplefmt.h>
}

static void fail(JNIEnv* e,const char* msg){if(!e->ExceptionCheck())e->ThrowNew(e->FindClass("java/io/IOException"),msg);}
struct Decoder {
    AVFormatContext* format=nullptr; AVCodecContext* codec=nullptr; SwrContext* resample=nullptr;
    AVPacket* packet=nullptr; AVFrame* frame=nullptr; int stream=-1; int rate=48000; int channels=2;
    std::vector<float> pending; size_t cursor=0; bool eof=false,flushed=false; int64_t position=0;
    // AUDIO-20: custom-IO opens bound stream analysis, then retry once with library defaults if the bound is too small.
    bool boundedProbe=false;
    // Indexed seek (PLAN 2.15). pendingPts/pendingRate/pendingIn: stream timestamp, source rate and length of the frame in pending.
    // originIn: stream time, in source samples, of the first sample a linear decode outputs (after the codec's pre-skip),
    // learned from the first two frames. alignSeek: drop input from the next frame until the resampler restarts on a
    // source sample that maps to a whole output frame, so its output grid is the linear decode's; seekStartOut is then
    // the linear output frame of the first sample it produces.
    int64_t pendingPts=AV_NOPTS_VALUE,pendingIn=0; int pendingRate=0; bool touched=false,originKnown=false,alignSeek=false;
    int64_t originIn=0,seekStartOut=-1; int sourceRate=0;
    std::mutex mutex; std::wstring sourcePath;
    JavaVM* vm=nullptr;JNIEnv* env=nullptr;jobject reader=nullptr;jbyteArray scratch=nullptr;
    jmethodID readMethod=nullptr,lengthMethod=nullptr;AVIOContext* io=nullptr;int64_t ioPosition=0;
    ~Decoder(){av_frame_free(&frame);av_packet_free(&packet);swr_free(&resample);avcodec_free_context(&codec);avformat_close_input(&format);
        if(io){av_freep(&io->buffer);avio_context_free(&io);}if(vm){JNIEnv* e=nullptr;bool attach=vm->GetEnv((void**)&e,JNI_VERSION_1_6)!=JNI_OK;if(attach)vm->AttachCurrentThread((void**)&e,nullptr);if(reader)e->DeleteGlobalRef(reader);if(scratch)e->DeleteGlobalRef(scratch);if(attach)vm->DetachCurrentThread();}}

};
static std::mutex handlesMutex;static std::atomic<int64_t> nextHandle{1};
static std::unordered_map<int64_t,std::shared_ptr<Decoder>> decoders;
static std::shared_ptr<Decoder> decoder(JNIEnv* e,jlong id){std::lock_guard<std::mutex> l(handlesMutex);auto i=decoders.find(id);if(i==decoders.end()){fail(e,"Decoder handle is closed");return {};}return i->second;}
static int denyNestedOpen(AVFormatContext*,AVIOContext**,const char*,int,AVDictionary**);
static jlong finishDecoder(JNIEnv* e,std::shared_ptr<Decoder> d,int status){
    if(e->ExceptionCheck())return 0;
    if(status<0){fail(e,"Unsupported or corrupt audio container");return 0;}
    int info=avformat_find_stream_info(d->format,nullptr);
    if(info<0&&d->boundedProbe){
        // AUDIO-20: the custom-IO bound may be shorter than this container needs. Reopen the demuxer from the start
        // of the cache reader with library defaults for one clean retry. The Decoder owns the AVIOContext and, under
        // AVFMT_FLAG_CUSTOM_IO, avformat_close_input leaves it for that retry (and for the destructor).
        d->boundedProbe=false;
        AVIOContext* pb=d->format->pb;
        avformat_close_input(&d->format);
        if(pb){
            pb->error=0;pb->eof_reached=0;
            if(avio_seek(pb,0,SEEK_SET)>=0){
                d->format=avformat_alloc_context();
                if(d->format){
                    d->format->pb=pb;d->format->flags|=AVFMT_FLAG_CUSTOM_IO;d->format->io_open=denyNestedOpen;
                    AVDictionary* options=nullptr;av_dict_set(&options,"format_whitelist","wav,mp3,flac,mov,ogg,matroska,webm,aac",0);
                    int reopened=avformat_open_input(&d->format,nullptr,nullptr,&options);av_dict_free(&options);
                    info=reopened>=0?avformat_find_stream_info(d->format,nullptr):reopened;
                }else info=AVERROR(ENOMEM);
            }
        }
    }
    if(info<0){fail(e,"Unsupported or corrupt audio container");return 0;}
    const AVCodec* codec=nullptr;d->stream=av_find_best_stream(d->format,AVMEDIA_TYPE_AUDIO,-1,-1,&codec,0);
    if(d->stream<0||!codec){fail(e,"No supported audio stream");return 0;}
    d->codec=avcodec_alloc_context3(codec);
    if(!d->codec||avcodec_parameters_to_context(d->codec,d->format->streams[d->stream]->codecpar)<0||avcodec_open2(d->codec,codec,nullptr)<0){fail(e,"Audio decoder could not open");return 0;}
    if(d->codec->sample_rate<8000||d->codec->sample_rate>384000||d->codec->ch_layout.nb_channels<1||d->codec->ch_layout.nb_channels>8){fail(e,"Unsupported audio channel/rate bounds");return 0;}
    // HE-AAC/PS may finalize sample rate and channel layout only when the first frame is decoded.
    // Configure the resampler from that frame, never from provisional codec parameters.
    d->packet=av_packet_alloc();d->frame=av_frame_alloc();if(!d->packet||!d->frame){fail(e,"Audio decode allocation failed");return 0;}
    auto id=nextHandle++;{std::lock_guard<std::mutex> l(handlesMutex);decoders[id]=d;}return id;
}
static int denyNestedOpen(AVFormatContext*,AVIOContext**,const char*,int,AVDictionary**){return AVERROR(EACCES);}
static int cacheRead(void* opaque,uint8_t* target,int length){
    auto* d=(Decoder*)opaque;int count=std::min(length,32768);
    jint n=d->env->CallIntMethod(d->reader,d->readMethod,(jlong)d->ioPosition,d->scratch,0,count);
    if(d->env->ExceptionCheck())return AVERROR_EXIT;if(n<0)return AVERROR_EOF;if(n==0||n>count)return AVERROR(EIO);
    d->env->GetByteArrayRegion(d->scratch,0,n,(jbyte*)target);d->ioPosition+=n;return n;
}
static int64_t cacheSeek(void* opaque,int64_t offset,int mode){
    auto* d=(Decoder*)opaque;jlong size=d->env->CallLongMethod(d->reader,d->lengthMethod);
    if(d->env->ExceptionCheck())return AVERROR_EXIT;if(mode==AVSEEK_SIZE)return size<0?AVERROR(ENOSYS):size;
    mode&=~AVSEEK_FORCE;int64_t next=mode==SEEK_SET?offset:mode==SEEK_CUR?d->ioPosition+offset:mode==SEEK_END&&size>=0?size+offset:-1;
    if(next<0)return AVERROR(EINVAL);d->ioPosition=next;return next;
}
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_decoderOpenReader(JNIEnv* e,jobject,jobject reader,jint rate,jint channels){
    if(rate!=48000||channels!=2){fail(e,"Unsupported cache mix format");return 0;}
    auto d=std::make_shared<Decoder>();d->rate=rate;d->channels=channels;d->env=e;e->GetJavaVM(&d->vm);d->reader=e->NewGlobalRef(reader);
    jclass type=e->GetObjectClass(reader);d->readMethod=e->GetMethodID(type,"readAt","(J[BII)I");d->lengthMethod=e->GetMethodID(type,"length","()J");e->DeleteLocalRef(type);
    if(!d->readMethod||!d->lengthMethod)return 0;
    jbyteArray scratch=e->NewByteArray(32768);d->scratch=(jbyteArray)e->NewGlobalRef(scratch);e->DeleteLocalRef(scratch);
    auto* bytes=(uint8_t*)av_malloc(32768);if(!bytes){fail(e,"Cache IO allocation failed");return 0;}
    d->io=avio_alloc_context(bytes,32768,0,d.get(),cacheRead,nullptr,cacheSeek);if(!d->io){av_free(bytes);fail(e,"Cache IO context failed");return 0;}
    if(e->CallLongMethod(reader,d->lengthMethod)<0)d->io->seekable=0;
    d->format=avformat_alloc_context();if(!d->format){fail(e,"Cache demux allocation failed");return 0;}d->format->pb=d->io;d->format->flags|=AVFMT_FLAG_CUSTOM_IO;
    d->format->io_open=denyNestedOpen;
    AVDictionary* options=nullptr;av_dict_set(&options,"format_whitelist","wav,mp3,flac,mov,ogg,matroska,webm,aac",0);
    int status=avformat_open_input(&d->format,nullptr,nullptr,&options);av_dict_free(&options);
    // AUDIO-20: a cache reader is a network-backed source; bound how far stream analysis may prefetch.
    if(status>=0){d->format->probesize=262144;d->format->max_analyze_duration=1000000;d->boundedProbe=true;}
    return finishDecoder(e,d,status);
}
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_decoderOpen(JNIEnv* e,jobject,jstring name,jint rate,jint channels){
    if(rate<8000||rate>192000||channels!=2){fail(e,"Unsupported mix format");return 0;}
    auto d=std::make_shared<Decoder>();d->rate=rate;d->channels=channels;
    const jchar* wide=e->GetStringChars(name,nullptr);int length=e->GetStringLength(name);d->sourcePath.assign((const wchar_t*)wide,length);
    int bytes=WideCharToMultiByte(CP_UTF8,WC_ERR_INVALID_CHARS,(LPCWCH)wide,length,nullptr,0,nullptr,nullptr);
    std::string path(bytes, '\0');WideCharToMultiByte(CP_UTF8,WC_ERR_INVALID_CHARS,(LPCWCH)wide,length,path.data(),bytes,nullptr,nullptr);e->ReleaseStringChars(name,wide);
    if(!bytes){fail(e,"Invalid source path encoding");return 0;}
    AVDictionary* options=nullptr;av_dict_set(&options,"protocol_whitelist","file",0);av_dict_set(&options,"format_whitelist","wav,mp3,flac,mov,ogg,matroska,webm,aac",0);
    int status=avformat_open_input(&d->format,path.c_str(),nullptr,&options);av_dict_free(&options);
    return finishDecoder(e,d,status);
}

extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_decoderDuration(JNIEnv* e,jobject,jlong id){auto d=decoder(e,id);if(!d)return -1;return d->format->duration==AV_NOPTS_VALUE?-1:d->format->duration/1000;}
// Makes pending hold decoded output. Returns 1 when it does, 0 at the end of the stream, -1 after throwing.
static int pump(JNIEnv* e,Decoder* d){
    while(true){
        if(d->cursor<d->pending.size())return 1;
        d->pending.clear();d->cursor=0;d->pendingPts=AV_NOPTS_VALUE;
        int rc=avcodec_receive_frame(d->codec,d->frame);
        if(rc==0){
            if(d->frame->flags&AV_FRAME_FLAG_CORRUPT){fail(e,"Corrupt decoded audio frame");return -1;}
            if(!d->resample){
                if(d->frame->sample_rate<8000||d->frame->sample_rate>384000||d->frame->ch_layout.nb_channels<1||d->frame->ch_layout.nb_channels>8){fail(e,"Unsupported decoded frame format");return -1;}
                AVChannelLayout out;av_channel_layout_default(&out,d->channels);
                int status=swr_alloc_set_opts2(&d->resample,&out,AV_SAMPLE_FMT_FLT,d->rate,&d->frame->ch_layout,(AVSampleFormat)d->frame->format,d->frame->sample_rate,0,nullptr);av_channel_layout_uninit(&out);
                if(status<0||swr_init(d->resample)<0){fail(e,"Audio resampler could not open");return -1;}
            }
            d->pendingPts=d->frame->pts!=AV_NOPTS_VALUE?d->frame->pts:d->frame->best_effort_timestamp;d->pendingRate=d->frame->sample_rate;d->pendingIn=d->frame->nb_samples;
            int skip=0;
            if(d->alignSeek){
                if(d->pendingPts==AV_NOPTS_VALUE||d->frame->sample_rate!=d->sourceRate){av_frame_unref(d->frame);d->alignSeek=false;d->seekStartOut=-1;continue;}
                int64_t grid=d->sourceRate/std::gcd(d->sourceRate,d->rate);
                int64_t offset=av_rescale_q(d->pendingPts,d->format->streams[d->stream]->time_base,AVRational{1,d->sourceRate})-d->originIn;
                int64_t drop=((grid-offset%grid)%grid+grid)%grid;
                if(drop>=d->frame->nb_samples){av_frame_unref(d->frame);continue;}
                skip=(int)drop;d->alignSeek=false;d->seekStartOut=av_rescale(offset+drop,d->rate,d->sourceRate);
            }
            const uint8_t* input[8]={};int bytes=av_get_bytes_per_sample((AVSampleFormat)d->frame->format);
            if(av_sample_fmt_is_planar((AVSampleFormat)d->frame->format))for(int c=0;c<d->frame->ch_layout.nb_channels;c++)input[c]=d->frame->extended_data[c]+(size_t)skip*bytes;
            else input[0]=d->frame->extended_data[0]+(size_t)skip*bytes*d->frame->ch_layout.nb_channels;
            int count=swr_get_out_samples(d->resample,d->frame->nb_samples-skip);if(count<0||count>1048576){fail(e,"Invalid decoded frame size");return -1;}
            d->pending.resize((size_t)count*d->channels);uint8_t* dst=(uint8_t*)d->pending.data();
            count=swr_convert(d->resample,&dst,count,input,d->frame->nb_samples-skip);av_frame_unref(d->frame);
            if(count<0){fail(e,"Audio sample conversion failed");return -1;}d->pending.resize((size_t)count*d->channels);continue;
        }
        if(rc==AVERROR_EOF){
            if(!d->flushed&&d->resample){d->flushed=true;int count=swr_get_out_samples(d->resample,0);d->pending.resize((size_t)count*d->channels);uint8_t* dst=(uint8_t*)d->pending.data();count=swr_convert(d->resample,&dst,count,nullptr,0);d->pending.resize(count>0?(size_t)count*d->channels:0);if(count>0)continue;}return 0;
        }
        if(rc!=AVERROR(EAGAIN)){fail(e,"Corrupt audio frame");return -1;}
        if(d->eof)return 0;
        d->touched=true;
        while(true){rc=av_read_frame(d->format,d->packet);if(rc<0){if(rc!=AVERROR_EOF){fail(e,"Audio source read failed");return -1;}d->eof=true;avcodec_send_packet(d->codec,nullptr);break;}if(d->packet->stream_index==d->stream)break;av_packet_unref(d->packet);}
        if(rc>=0){rc=avcodec_send_packet(d->codec,d->packet);av_packet_unref(d->packet);if(rc<0){fail(e,"Corrupt audio packet");return -1;}}
    }
}
extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_decoderRead(JNIEnv* e,jobject,jlong id,jobject buffer,jint frames){
    auto d=decoder(e,id);if(!d)return -1;d->env=e;auto* output=(float*)e->GetDirectBufferAddress(buffer);auto cap=e->GetDirectBufferCapacity(buffer);
    if(!output||frames<0||frames>1048576||cap<(int64_t)frames*d->channels*4){fail(e,"Invalid decoder output buffer");return -1;}
    std::lock_guard<std::mutex> l(d->mutex);int written=0;
    while(written<frames){
        int status=pump(e,d.get());if(status<0)return -1;if(status==0)break;
        auto count=std::min((size_t)(frames-written)*d->channels,d->pending.size()-d->cursor);
        memcpy(output+written*d->channels,d->pending.data()+d->cursor,count*4);d->cursor+=count;written+=(int)count/d->channels;
    }
    d->position+=written;return written;
}
static int64_t sourceFrames(Decoder* d,int64_t ts,int rate){return av_rescale_q(ts,d->format->streams[d->stream]->time_base,AVRational{1,rate});}
// Seeks the demuxer to the index entry (Matroska cue, MP4 sample table) at or before the target, less the codec's
// pre-roll, then decodes forward and trims to the exact output frame. Returns the frame, or a negative reason that the
// caller answers with the rewind-and-decode path: -2 not seekable, -3 no index, -4 demuxer seek failed, -5 stream ended,
// -6 no timestamps, -7 landed after the target, -8 the decoder must be fresh to learn its timestamp origin.
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_decoderIndexedSeek(JNIEnv* e,jobject,jlong id,jlong frame){
    auto d=decoder(e,id);if(!d)return -1;d->env=e;
    if(frame<0){fail(e,"Invalid seek frame");return -1;}
    std::lock_guard<std::mutex> l(d->mutex);
    AVStream* st=d->format->streams[d->stream];
    if(!d->format->pb||!(d->format->pb->seekable&AVIO_SEEKABLE_NORMAL))return -2;
    if(avformat_index_get_entries_count(st)<=0)return -3;
    if(!d->originKnown){
        // Source sample N of a linear decode is at stream time (second frame's timestamp - first frame's length) + N.
        if(d->touched||d->position>0)return -8;
        int status=pump(e,d.get());if(status<0)return -1;if(status==0||d->pendingPts==AV_NOPTS_VALUE)return -6;
        int rate=d->pendingRate;int64_t firstLength=d->pendingIn;d->pending.clear();d->cursor=0;
        status=pump(e,d.get());if(status<0)return -1;if(status==0||d->pendingPts==AV_NOPTS_VALUE||d->pendingRate!=rate)return -6;
        d->sourceRate=rate;d->originIn=sourceFrames(d.get(),d->pendingPts,rate)-firstLength;d->originKnown=true;
    }
    int64_t preroll=4096;
    if(st->codecpar->seek_preroll>0)preroll+=av_rescale(st->codecpar->seek_preroll,d->rate,st->codecpar->sample_rate>0?st->codecpar->sample_rate:d->rate);
    int64_t wanted=std::max<int64_t>(0,av_rescale(std::max<int64_t>(0,frame-preroll),d->sourceRate,d->rate)+d->originIn);
    int64_t ts=av_rescale_q(wanted,AVRational{1,d->sourceRate},st->time_base);
    if(st->start_time!=AV_NOPTS_VALUE&&ts<st->start_time)ts=st->start_time;
    if(av_seek_frame(d->format,d->stream,ts,AVSEEK_FLAG_BACKWARD)<0)return -4;
    avcodec_flush_buffers(d->codec);swr_free(&d->resample);d->pending.clear();d->cursor=0;d->eof=false;d->flushed=false;d->pendingPts=AV_NOPTS_VALUE;
    d->alignSeek=true;d->seekStartOut=-1;
    int64_t position=-1;
    while(true){
        int status=pump(e,d.get());if(status<0)return -1;if(status==0)return -5;
        if(position<0){if(d->seekStartOut<0)return -6;position=d->seekStartOut;if(position>frame)return -7;}
        int64_t count=(int64_t)(d->pending.size()/d->channels);
        if(position+count>frame){d->cursor=(size_t)(frame-position)*d->channels;break;}
        position+=count;d->pending.clear();d->cursor=0;
    }
    d->position=frame;return frame;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_musicglass_desktop_NativeAudio_decoderRewind(JNIEnv* e,jobject object,jlong id){
    auto old=decoder(e,id);if(!old)return JNI_FALSE;
    jlong replacement=0;
    if(old->reader)replacement=Java_com_musicglass_desktop_NativeAudio_decoderOpenReader(e,object,old->reader,old->rate,old->channels);
    else{jstring name=e->NewString((const jchar*)old->sourcePath.data(),(jsize)old->sourcePath.size());replacement=Java_com_musicglass_desktop_NativeAudio_decoderOpen(e,object,name,old->rate,old->channels);e->DeleteLocalRef(name);}
    // AUDIO-19: a failed reopen leaves only the already-consumed decoder. Report it so the caller fails the seek
    // instead of decoding frames from the old position.
    if(!replacement){if(!e->ExceptionCheck())fail(e,"Audio source could not be rewound");return JNI_FALSE;}
    std::shared_ptr<Decoder> fresh;bool installed=false;
    {
        std::lock_guard<std::mutex> lock(handlesMutex);
        auto found=decoders.find(replacement);
        if(found!=decoders.end()){fresh=found->second;decoders.erase(found);}
        auto target=decoders.find(id);
        if(fresh&&target!=decoders.end()){target->second=fresh;installed=true;}
    }
    if(!fresh){fail(e,"Audio source could not be rewound");return JNI_FALSE;}
    if(!installed){fail(e,"Decoder handle is closed");return JNI_FALSE;}
    return JNI_TRUE;
}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_decoderClose(JNIEnv*,jobject,jlong id){std::lock_guard<std::mutex> l(handlesMutex);decoders.erase(id);}
extern "C" JNIEXPORT jstring JNICALL Java_com_musicglass_desktop_NativeAudio_version(JNIEnv* e,jobject){return e->NewStringUTF(av_version_info());}

extern "C" JNIEXPORT jobjectArray JNICALL Java_com_musicglass_desktop_NativeAudio_endpointList(JNIEnv* e,jobject){
    HRESULT hr=CoInitializeEx(nullptr,COINIT_MULTITHREADED);bool uninit=SUCCEEDED(hr);
    if(FAILED(hr)&&hr!=RPC_E_CHANGED_MODE){fail(e,"Windows audio devices could not be enumerated");return nullptr;}
    IMMDeviceEnumerator* en=nullptr;IMMDeviceCollection* devices=nullptr;IMMDevice* defaultDevice=nullptr;LPWSTR defaultId=nullptr;
    std::vector<std::wstring> values;
    hr=CoCreateInstance(__uuidof(MMDeviceEnumerator),nullptr,CLSCTX_ALL,__uuidof(IMMDeviceEnumerator),(void**)&en);
    if(SUCCEEDED(hr)){
        if(SUCCEEDED(en->GetDefaultAudioEndpoint(eRender,eMultimedia,&defaultDevice)))defaultDevice->GetId(&defaultId);
        hr=en->EnumAudioEndpoints(eRender,DEVICE_STATE_ACTIVE,&devices);
    }
    if(SUCCEEDED(hr)){
        UINT count=0;hr=devices->GetCount(&count);if(SUCCEEDED(hr)&&count>128)hr=E_BOUNDS;
        for(UINT i=0;SUCCEEDED(hr)&&i<count;i++){
            IMMDevice* device=nullptr;IPropertyStore* properties=nullptr;LPWSTR id=nullptr;
            PROPVARIANT name;PropVariantInit(&name);PROPVARIANT factor;PropVariantInit(&factor);
            hr=devices->Item(i,&device);
            if(SUCCEEDED(hr))hr=device->GetId(&id);
            if(SUCCEEDED(hr))hr=device->OpenPropertyStore(STGM_READ,&properties);
            if(SUCCEEDED(hr))hr=properties->GetValue(PKEY_Device_FriendlyName,&name);
            if(SUCCEEDED(hr)){
                if(!id||wcslen(id)>4096||name.vt!=VT_LPWSTR||!name.pwszVal||!name.pwszVal[0]||wcslen(name.pwszVal)>1024)hr=E_INVALIDARG;
                else{
                    // Form factor is decorative: a missing or foreign property falls back to UnknownFormFactor and
                    // never fails enumeration (0.50.0 Phase 2.2, T8.3).
                    static constexpr PROPERTYKEY kAudioEndpointFormFactor={{0x1da5d803,0xd492,0x4edd,{0x8c,0x23,0xe0,0xc0,0xff,0xee,0x7f,0x0e}},0};
                    ULONG formFactor=(ULONG)UnknownFormFactor;
                    if(SUCCEEDED(properties->GetValue(kAudioEndpointFormFactor,&factor))&&factor.vt==VT_UI4&&factor.ulVal<=(ULONG)EndpointFormFactor_enum_count-1)formFactor=factor.ulVal;
                    values.emplace_back(id);values.emplace_back(name.pwszVal);values.emplace_back(defaultId&&wcscmp(defaultId,id)==0?L"1":L"0");
                    values.emplace_back(std::to_wstring(formFactor));
                }
            }
            PropVariantClear(&factor);PropVariantClear(&name);if(id)CoTaskMemFree(id);if(properties)properties->Release();if(device)device->Release();
        }
    }
    if(defaultId)CoTaskMemFree(defaultId);if(defaultDevice)defaultDevice->Release();if(devices)devices->Release();if(en)en->Release();if(uninit)CoUninitialize();
    if(FAILED(hr)){fail(e,"Windows audio devices could not be enumerated");return nullptr;}
    auto type=e->FindClass("java/lang/String");if(!type)return nullptr;
    auto result=e->NewObjectArray((jsize)values.size(),type,nullptr);e->DeleteLocalRef(type);if(!result)return nullptr;
    for(size_t i=0;i<values.size();i++){
        auto text=e->NewString((const jchar*)values[i].data(),(jsize)values[i].size());if(!text)return nullptr;
        e->SetObjectArrayElement(result,(jsize)i,text);e->DeleteLocalRef(text);if(e->ExceptionCheck())return nullptr;
    }
    return result;
}

struct PresentedSpan { int64_t deviceStart=0,deviceEnd=0,contentStart=0,contentCount=0; };
static int64_t monotonicUs(){
    static const int64_t frequency=[](){LARGE_INTEGER f;QueryPerformanceFrequency(&f);return f.QuadPart;}();
    LARGE_INTEGER now;QueryPerformanceCounter(&now);return (now.QuadPart/frequency)*1000000+(now.QuadPart%frequency)*1000000/frequency;
}
struct Sink {
    HANDLE ready=CreateEventW(nullptr,TRUE,FALSE,nullptr), wake=CreateEventW(nullptr,FALSE,FALSE,nullptr), thread=nullptr;
    std::atomic<bool> stopping{false},playing{false},reset{false},active{false},deviceChanged{false};
    std::wstring deviceId,requestedDeviceId;
    std::atomic<int64_t> write{0},read{0},presented{0},underruns{0};
    std::atomic<int64_t> lastProducerUs{0},lastRenderUs{0},maxProducerGapUs{0},maxRenderGapUs{0},firstUnderrunUs{0},underrunProducerGapUs{0},underrunPadding{0};
    std::atomic<int64_t> endpointBufferFrames{0},endpointPaddingFrames{0};
    std::atomic<HRESULT> status{E_PENDING};int rate=48000,channels=2;static const int capacity=48000;
    std::vector<float> ring=std::vector<float>(capacity*2);std::mutex producer;
    PresentedSpan spans[128];int spanStart=0,spanEnd=0;int64_t deviceSubmitted=0;
    // A wedged render thread is quarantined by the sink close/open failure paths below, so this join is only
    // reached after the thread has stopped (or at process teardown).
    ~Sink(){stopping=true;SetEvent(wake);if(thread){WaitForSingleObject(thread,INFINITE);CloseHandle(thread);}CloseHandle(ready);CloseHandle(wake);}
};
// AUDIO-18: the interleaved stereo ring is copied in at most two contiguous spans, never sample by sample.
static void ringRead(const Sink* s,int64_t read,float* target,int frames){
    int start=(int)(read%Sink::capacity),first=std::min(frames,Sink::capacity-start);
    std::memcpy(target,s->ring.data()+(size_t)start*2,(size_t)first*2*sizeof(float));
    if(frames>first)std::memcpy(target+(size_t)first*2,s->ring.data(),(size_t)(frames-first)*2*sizeof(float));
}
static void ringWrite(Sink* s,int64_t write,const float* source,int frames){
    int start=(int)(write%Sink::capacity),first=std::min(frames,Sink::capacity-start);
    std::memcpy(s->ring.data()+(size_t)start*2,source,(size_t)first*2*sizeof(float));
    if(frames>first)std::memcpy(s->ring.data(),source+(size_t)first*2,(size_t)(frames-first)*2*sizeof(float));
}
class EndpointNotifications final:public IMMNotificationClient {
    std::atomic<ULONG> refs{1};Sink* sink;
    void invalidate(){sink->deviceChanged=true;SetEvent(sink->wake);}
public:
    explicit EndpointNotifications(Sink* value):sink(value){}
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID id,void** out) override{if(!out)return E_POINTER;*out=nullptr;if(id==__uuidof(IUnknown)||id==__uuidof(IMMNotificationClient)){*out=(IMMNotificationClient*)this;AddRef();return S_OK;}return E_NOINTERFACE;}
    ULONG STDMETHODCALLTYPE AddRef() override{return ++refs;}
    ULONG STDMETHODCALLTYPE Release() override{auto n=--refs;if(!n)delete this;return n;}
    HRESULT STDMETHODCALLTYPE OnDefaultDeviceChanged(EDataFlow flow,ERole role,LPCWSTR) override{if(flow==eRender&&role==eMultimedia&&sink->requestedDeviceId.empty())invalidate();return S_OK;}
    HRESULT STDMETHODCALLTYPE OnDeviceRemoved(LPCWSTR id) override{if(id&&sink->deviceId==id)invalidate();return S_OK;}
    HRESULT STDMETHODCALLTYPE OnDeviceStateChanged(LPCWSTR id,DWORD state) override{if(id&&sink->deviceId==id&&state!=DEVICE_STATE_ACTIVE)invalidate();return S_OK;}
    HRESULT STDMETHODCALLTYPE OnDeviceAdded(LPCWSTR) override{return S_OK;}
    HRESULT STDMETHODCALLTYPE OnPropertyValueChanged(LPCWSTR,const PROPERTYKEY) override{return S_OK;}
};
static std::unordered_map<int64_t,std::shared_ptr<Sink>> sinks;
static std::shared_ptr<Sink> sink(JNIEnv* e,jlong id){std::lock_guard<std::mutex> l(handlesMutex);auto it=sinks.find(id);if(it==sinks.end()){fail(e,"Audio endpoint handle is closed");return {};}return it->second;}
// AUDIO-18: a render thread that outlives its bounded join keeps its Sink alive forever. Quarantine is deliberately
// never destroyed: freeing the Sink under a thread that may still resume would be a use-after-free. Bounded by the
// number of genuinely wedged endpoints.
static std::mutex wedgedMutex;
static std::vector<std::shared_ptr<Sink>>* wedgedSinks=nullptr;
static void quarantineSink(const std::shared_ptr<Sink>& value){
    std::lock_guard<std::mutex> lock(wedgedMutex);
    if(!wedgedSinks)wedgedSinks=new std::vector<std::shared_ptr<Sink>>();
    wedgedSinks->push_back(value);
}
// Signals and joins outside handlesMutex. Returns false when the thread did not stop within the bounded timeout.
static constexpr DWORD kSinkJoinTimeoutMs=3000;
static bool stopSinkThread(const std::shared_ptr<Sink>& s){
    if(!s->thread)return true;
    s->stopping=true;SetEvent(s->wake);
    if(WaitForSingleObject(s->thread,kSinkJoinTimeoutMs)!=WAIT_OBJECT_0)return false;
    CloseHandle(s->thread);s->thread=nullptr;return true;
}
static void updatePresentation(Sink* s,IAudioClock* clock){
        UINT64 ticks=0,qpc=0,freq=0;clock->GetFrequency(&freq);clock->GetPosition(&ticks,&qpc);if(freq){
            int64_t position=(int64_t)((double)ticks*48000/freq);
            while(s->spanStart!=s->spanEnd && s->spans[s->spanStart].deviceEnd<=position){
                s->presented=s->spans[s->spanStart].contentStart+s->spans[s->spanStart].contentCount;s->spanStart=(s->spanStart+1)%128;
            }
            if(s->spanStart!=s->spanEnd){auto span=s->spans[s->spanStart];s->presented=span.contentStart+std::max<int64_t>(0,std::min<int64_t>(span.contentCount,position-span.deviceStart));}
        }
}
static DWORD WINAPI render(void* arg){
    auto* s=(Sink*)arg;HRESULT hr=CoInitializeEx(nullptr,COINIT_MULTITHREADED);bool com=SUCCEEDED(hr);IMMDeviceEnumerator* en=nullptr;IMMDevice* dev=nullptr;IAudioClient* client=nullptr;IAudioRenderClient* render=nullptr;IAudioClock* clock=nullptr;IAudioStreamVolume* streamVolume=nullptr;HANDLE task=nullptr;DWORD taskIndex=0;UINT32 size=0;EndpointNotifications* notification=nullptr;LPWSTR endpointId=nullptr;
    WAVEFORMATEX fmt={WAVE_FORMAT_IEEE_FLOAT,2,48000,48000*8,8,32,0};
    if(FAILED(hr))goto done;
    hr=CoCreateInstance(__uuidof(MMDeviceEnumerator),nullptr,CLSCTX_ALL,__uuidof(IMMDeviceEnumerator),(void**)&en);if(FAILED(hr))goto done;
    hr=s->requestedDeviceId.empty()?en->GetDefaultAudioEndpoint(eRender,eMultimedia,&dev):en->GetDevice(s->requestedDeviceId.c_str(),&dev);if(FAILED(hr))goto done;
    hr=dev->Activate(__uuidof(IAudioClient),CLSCTX_ALL,nullptr,(void**)&client);if(FAILED(hr))goto done;
    hr=client->Initialize(AUDCLNT_SHAREMODE_SHARED,AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM|AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY,2500000,0,&fmt,nullptr);if(FAILED(hr))goto done;
    hr=client->GetBufferSize(&size);if(FAILED(hr))goto done;s->endpointBufferFrames=size;
    hr=client->GetService(__uuidof(IAudioRenderClient),(void**)&render);if(FAILED(hr))goto done;
    hr=client->GetService(__uuidof(IAudioClock),(void**)&clock);if(FAILED(hr))goto done;
    hr=client->GetService(__uuidof(IAudioStreamVolume),(void**)&streamVolume);if(FAILED(hr))goto done;
    {float gains[2]={0,0};streamVolume->SetAllVolumes(2,gains);}
    if(SUCCEEDED(dev->GetId(&endpointId))&&endpointId){s->deviceId=endpointId;CoTaskMemFree(endpointId);endpointId=nullptr;}
    notification=new EndpointNotifications(s);hr=en->RegisterEndpointNotificationCallback(notification);if(FAILED(hr))goto done;
    task=AvSetMmThreadCharacteristicsW(L"Audio",&taskIndex);if(!task){hr=HRESULT_FROM_WIN32(GetLastError());goto done;}
    if(!AvSetMmThreadPriority(task,AVRT_PRIORITY_NORMAL)){hr=HRESULT_FROM_WIN32(GetLastError());goto done;}
    s->status=S_OK;SetEvent(s->ready);
    {bool started=false;
    auto begin=[&]()->HRESULT{
        auto result=client->Start();if(FAILED(result))return result;
        started=true;s->active=true;
        for(int step=1;step<=5;step++){float g=step/5.f;float gains[2]={g,g};streamVolume->SetAllVolumes(2,gains);Sleep(1);}
        return S_OK;
    };
    while(!s->stopping){
        // Timer-driven shared mode permits an explicit resilience buffer. The producer still wakes us on writes.
        WaitForSingleObject(s->wake,s->playing?5:20);
        if(s->deviceChanged){hr=AUDCLNT_E_DEVICE_INVALIDATED;break;}
        if(s->reset.exchange(false)){client->Stop();client->Reset();started=false;s->read=0;s->write=0;s->presented=0;s->deviceSubmitted=0;s->spanStart=0;s->spanEnd=0;SetEvent(s->ready);}
        if(!s->playing&&started){for(int step=4;step>=0;step--){float g=step/5.f;float gains[2]={g,g};streamVolume->SetAllVolumes(2,gains);Sleep(1);}client->Stop();updatePresentation(s,clock);started=false;s->active=false;}
        if(!started&&!s->playing){s->lastRenderUs=0;continue;}
        {auto now=monotonicUs();auto previous=s->lastRenderUs.exchange(now);if(previous)s->maxRenderGapUs=std::max(s->maxRenderGapUs.load(),now-previous);}
        UINT32 padding=0;hr=client->GetCurrentPadding(&padding);if(FAILED(hr))break;s->endpointPaddingFrames=padding;UINT32 available=size-padding;
        auto read=s->read.load();auto count=(UINT32)std::min<int64_t>(available,s->write.load()-read);
        // Free endpoint space is not a playback deadline. Never insert silence while valid audio is queued.
        // Prime real PCM before Start, including short tracks, rather than starting an empty device buffer.
        if(!started||padding>0)available=count;
        if(!available){
            if(!started&&s->playing&&padding>0){hr=begin();if(FAILED(hr))break;}
            if(started)updatePresentation(s,clock);
            continue;
        }
        BYTE* dst=nullptr;hr=render->GetBuffer(available,&dst);if(FAILED(hr))break;
        if(count)ringRead(s,read,(float*)dst,(int)count);
        if(count<available){memset((float*)dst+count*2,0,(available-count)*8);s->underruns+=available-count;
            if(!s->firstUnderrunUs.load()){auto now=monotonicUs();s->underrunPadding=padding;s->underrunProducerGapUs=s->lastProducerUs.load()?now-s->lastProducerUs.load():0;s->firstUnderrunUs=now;}}
        s->spans[s->spanEnd]={s->deviceSubmitted,s->deviceSubmitted+available,read,(int64_t)count};
        s->spanEnd=(s->spanEnd+1)%128;if(s->spanEnd==s->spanStart)s->spanStart=(s->spanStart+1)%128;
        s->deviceSubmitted+=available;
        s->read=read+count;hr=render->ReleaseBuffer(available,0);if(FAILED(hr))break;
        if(!started&&s->playing){hr=begin();if(FAILED(hr))break;}
        if(started)updatePresentation(s,clock);
    }}
 done:
    s->active=false;s->status=hr;SetEvent(s->ready);if(notification){if(en)en->UnregisterEndpointNotificationCallback(notification);notification->Release();}if(endpointId)CoTaskMemFree(endpointId);if(client)client->Stop();if(streamVolume)streamVolume->Release();if(clock)clock->Release();if(render)render->Release();if(client)client->Release();if(dev)dev->Release();if(en)en->Release();if(task)AvRevertMmThreadCharacteristics(task);if(com)CoUninitialize();return 0;
}
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_sinkOpen(JNIEnv* e,jobject,jstring requested){
    auto s=std::make_shared<Sink>();
    if(requested){auto count=e->GetStringLength(requested);if(count<1||count>4096){fail(e,"Invalid endpoint identifier");return 0;}auto chars=e->GetStringChars(requested,nullptr);if(!chars)return 0;s->requestedDeviceId.assign((const wchar_t*)chars,count);e->ReleaseStringChars(requested,chars);if(s->requestedDeviceId.find(L'\0')!=std::wstring::npos){fail(e,"Invalid endpoint identifier");return 0;}}
    s->thread=CreateThread(nullptr,0,render,s.get(),0,nullptr);
    if(!s->thread||WaitForSingleObject(s->ready,10000)!=WAIT_OBJECT_0||FAILED(s->status)){
        // AUDIO-18: the Sink owns the render thread's argument; never free it until that thread has stopped.
        if(!stopSinkThread(s))quarantineSink(s);
        fail(e,"WASAPI audio endpoint could not open");return 0;
    }
    auto id=nextHandle++;{std::lock_guard<std::mutex> l(handlesMutex);sinks[id]=s;}return id;
}
extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_sinkWrite(JNIEnv* e,jobject,jlong id,jobject buffer,jint frames){auto s=sink(e,id);if(!s)return -1;auto* data=(float*)e->GetDirectBufferAddress(buffer);if(!data||frames<0||e->GetDirectBufferCapacity(buffer)<(int64_t)frames*8){fail(e,"Invalid endpoint PCM buffer");return -1;}if(FAILED(s->status)){fail(e,"Audio endpoint was lost");return -1;}std::lock_guard<std::mutex> l(s->producer);auto now=monotonicUs();auto previous=s->lastProducerUs.exchange(now);if(previous&&s->playing)s->maxProducerGapUs=std::max(s->maxProducerGapUs.load(),now-previous);auto w=s->write.load();int count=(int)std::min<int64_t>(frames,Sink::capacity-(w-s->read.load()));if(count>0)ringWrite(s.get(),w,data,count);s->write=w+count;SetEvent(s->wake);return count;}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_sinkPlaying(JNIEnv* e,jobject,jlong id,jboolean value){auto s=sink(e,id);if(s){s->playing=value;if(!value)s->lastProducerUs=0;SetEvent(s->wake);ULONGLONG until=GetTickCount64()+5000;
    while(s->active.load()!=(bool)value && SUCCEEDED(s->status) && GetTickCount64()<until)Sleep(1);
    if(FAILED(s->status)||s->active.load()!=(bool)value)fail(e,"Audio endpoint state change failed");}}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_sinkReset(JNIEnv* e,jobject,jlong id){auto s=sink(e,id);if(s){ResetEvent(s->ready);s->reset=true;SetEvent(s->wake);if(WaitForSingleObject(s->ready,5000)!=WAIT_OBJECT_0)fail(e,"Audio endpoint reset timed out");}}
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_sinkPosition(JNIEnv* e,jobject,jlong id){auto s=sink(e,id);if(s&&(FAILED(s->status)||s->deviceChanged)){fail(e,"Audio endpoint was lost or changed");return 0;}return s?s->presented.load():0;}
extern "C" JNIEXPORT jlongArray JNICALL Java_com_musicglass_desktop_NativeAudio_sinkTelemetry(JNIEnv* e,jobject,jlong id){
    auto s=sink(e,id);if(!s)return nullptr;
    jlong data[8]={s->maxProducerGapUs.load(),s->maxRenderGapUs.load(),s->firstUnderrunUs.load(),s->underrunProducerGapUs.load(),s->underrunPadding.load(),s->endpointBufferFrames.load(),s->endpointPaddingFrames.load(),s->write.load()-s->read.load()};
    auto result=e->NewLongArray(8);if(result)e->SetLongArrayRegion(result,0,8,data);return result;
}
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_sinkUnderruns(JNIEnv* e,jobject,jlong id){auto s=sink(e,id);return s?s->underruns.load():0;}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_sinkClose(JNIEnv* e,jobject,jlong id){
    std::shared_ptr<Sink> s;
    {
        std::lock_guard<std::mutex> lock(handlesMutex);
        auto found=sinks.find(id);if(found==sinks.end())return;
        s=found->second;sinks.erase(found);
    }
    // AUDIO-18: handlesMutex is released before the render thread is signalled or joined, so neither side can wait on
    // the other. A thread wedged past three seconds is quarantined (never freed under it) and reported as device loss.
    if(!stopSinkThread(s)){quarantineSink(s);fail(e,"Audio endpoint thread did not stop");}
}// Diagnostic capture uses the same Windows endpoint's loopback, not the renderer's input buffer.
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_captureLoopback(JNIEnv* e,jobject,jobject buffer,jint milliseconds){
    float* output=(float*)e->GetDirectBufferAddress(buffer);jlong capacity=e->GetDirectBufferCapacity(buffer)/8;
    if(!output||milliseconds<100||milliseconds>30000||capacity<192000LL*milliseconds/1000){fail(e,"Invalid loopback capture bounds");return 0;}
    HRESULT hr=CoInitializeEx(nullptr,COINIT_MULTITHREADED);bool com=SUCCEEDED(hr);
    IMMDeviceEnumerator* enumerator=nullptr;IMMDevice* device=nullptr;IAudioClient* client=nullptr;IAudioCaptureClient* capture=nullptr;WAVEFORMATEX* format=nullptr;
    int64_t frames=0;int rate=0;bool floating=false;
    if(FAILED(hr))goto cleanup;
    hr=CoCreateInstance(__uuidof(MMDeviceEnumerator),nullptr,CLSCTX_ALL,__uuidof(IMMDeviceEnumerator),(void**)&enumerator);if(FAILED(hr))goto cleanup;
    hr=enumerator->GetDefaultAudioEndpoint(eRender,eMultimedia,&device);if(FAILED(hr))goto cleanup;
    hr=device->Activate(__uuidof(IAudioClient),CLSCTX_ALL,nullptr,(void**)&client);if(FAILED(hr))goto cleanup;
    hr=client->GetMixFormat(&format);if(FAILED(hr))goto cleanup;rate=format->nSamplesPerSec;
    floating=format->wFormatTag==WAVE_FORMAT_IEEE_FLOAT || (format->wFormatTag==WAVE_FORMAT_EXTENSIBLE && ((WAVEFORMATEXTENSIBLE*)format)->SubFormat.Data1==WAVE_FORMAT_IEEE_FLOAT);
    if((floating&&format->wBitsPerSample!=32)||(!floating&&format->wBitsPerSample!=16&&format->wBitsPerSample!=24&&format->wBitsPerSample!=32)||format->nChannels<1){hr=E_NOTIMPL;goto cleanup;}
    hr=client->Initialize(AUDCLNT_SHAREMODE_SHARED,AUDCLNT_STREAMFLAGS_LOOPBACK,1000000,0,format,nullptr);if(FAILED(hr))goto cleanup;
    hr=client->GetService(__uuidof(IAudioCaptureClient),(void**)&capture);if(FAILED(hr))goto cleanup;
    hr=client->Start();if(FAILED(hr))goto cleanup;
    {ULONGLONG deadline=GetTickCount64()+milliseconds;while(GetTickCount64()<deadline){
        UINT32 count=0;hr=capture->GetNextPacketSize(&count);if(FAILED(hr))break;if(!count){Sleep(2);continue;}
        BYTE* bytes=nullptr;DWORD flags=0;UINT64 pos=0,qpc=0;hr=capture->GetBuffer(&bytes,&count,&flags,&pos,&qpc);if(FAILED(hr))break;
        for(UINT32 i=0;i<count&&frames<capacity;i++,frames++)for(int ch=0;ch<2;ch++){
            float value=0;int channel=std::min<int>(ch,format->nChannels-1);const BYTE* sample=bytes?bytes+i*format->nBlockAlign+channel*(format->wBitsPerSample/8):nullptr;
            if(!(flags&AUDCLNT_BUFFERFLAGS_SILENT)&&sample){if(floating)memcpy(&value,sample,4);else if(format->wBitsPerSample==16){int16_t n;memcpy(&n,sample,2);value=n/32768.f;}else if(format->wBitsPerSample==24){int32_t n=(int32_t)((uint32_t)sample[0]<<8|(uint32_t)sample[1]<<16|(uint32_t)sample[2]<<24);value=n/2147483648.f;}else{int32_t n;memcpy(&n,sample,4);value=n/2147483648.f;}}
            output[frames*2+ch]=value;
        }
        hr=capture->ReleaseBuffer(count);if(FAILED(hr))break;
    }}
cleanup:
    if(client)client->Stop();if(capture)capture->Release();if(format)CoTaskMemFree(format);if(client)client->Release();if(device)device->Release();if(enumerator)enumerator->Release();if(com)CoUninitialize();
    if(FAILED(hr)){fail(e,"Windows loopback capture failed");return 0;}return ((jlong)rate<<32)|(frames&0xffffffffLL);
}
extern "C" JNIEXPORT jobjectArray JNICALL Java_com_musicglass_desktop_NativeAudio_decoderTags(JNIEnv* e,jobject,jlong id){
    auto d=decoder(e,id);if(!d)return nullptr;jobjectArray result=e->NewObjectArray(5,e->FindClass("java/lang/String"),nullptr);
    const char* keys[]={"title","artist","album","track","disc"};for(int i=0;i<5;i++){
        AVDictionaryEntry* entry=av_dict_get(d->format->metadata,keys[i],nullptr,0);
        if(!entry)entry=av_dict_get(d->format->streams[d->stream]->metadata,keys[i],nullptr,0);
        if(entry){int size=MultiByteToWideChar(CP_UTF8,MB_ERR_INVALID_CHARS,entry->value,-1,nullptr,0);
            if(size>0&&size<16384){std::wstring text(size,L'\0');MultiByteToWideChar(CP_UTF8,MB_ERR_INVALID_CHARS,entry->value,-1,text.data(),size);
                jstring value=e->NewString((const jchar*)text.data(),size-1);e->SetObjectArrayElement(result,i,value);e->DeleteLocalRef(value);}}
    }return result;
}
extern "C" JNIEXPORT jstring JNICALL Java_com_musicglass_desktop_NativeAudio_decoderCodecName(JNIEnv* e,jobject,jlong id){auto d=decoder(e,id);return d?e->NewStringUTF(avcodec_get_name(d->codec->codec_id)):nullptr;}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_musicglass_desktop_NativeAudio_decoderArtwork(JNIEnv* e,jobject,jlong id){
    auto d=decoder(e,id);if(!d)return nullptr;
    for(unsigned i=0;i<d->format->nb_streams;i++){
        AVStream* stream=d->format->streams[i];if(!(stream->disposition&AV_DISPOSITION_ATTACHED_PIC))continue;
        AVPacket* packet=&stream->attached_pic;
        if(packet->size<=0||packet->size>16*1024*1024)return nullptr;
        jbyteArray result=e->NewByteArray(packet->size);if(result)e->SetByteArrayRegion(result,0,packet->size,(const jbyte*)packet->data);return result;
    }return nullptr;
}

extern "C" JNIEXPORT jstring JNICALL Java_com_musicglass_desktop_NativeAudio_decoderProfile(JNIEnv* e,jobject,jlong id){auto d=decoder(e,id);if(!d)return nullptr;const char* value=avcodec_profile_name(d->codec->codec_id,d->codec->profile);return e->NewStringUTF(value?value:"unspecified");}
extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_decoderSourceRate(JNIEnv* e,jobject,jlong id){auto d=decoder(e,id);return d?d->codec->sample_rate:0;}
extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_decoderSourceChannels(JNIEnv* e,jobject,jlong id){auto d=decoder(e,id);return d?d->codec->ch_layout.nb_channels:0;}
extern "C" JNIEXPORT jlongArray JNICALL Java_com_musicglass_desktop_NativeAudio_handleCounts(JNIEnv* e,jobject){std::lock_guard<std::mutex> l(handlesMutex);jlong counts[2]={(jlong)decoders.size(),(jlong)sinks.size()};auto result=e->NewLongArray(2);e->SetLongArrayRegion(result,0,2,counts);return result;}

extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_processHandleCount(JNIEnv*,jobject){DWORD count=0;return GetProcessHandleCount(GetCurrentProcess(),&count)?(jint)count:-1;}

// MMCSS registration belongs to the invoking producer thread, independently of the WASAPI render thread.
static std::mutex schedulingMutex;
struct AudioSchedulingTask { HANDLE task; DWORD thread; };
static std::unordered_map<int64_t,AudioSchedulingTask> schedulingTasks;
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_audioThreadEnter(JNIEnv* e,jobject){
    DWORD index=0;HANDLE task=AvSetMmThreadCharacteristicsW(L"Audio",&index);
    if(!task){fail(e,"Windows audio scheduling registration failed");return 0;}
    if(!AvSetMmThreadPriority(task,AVRT_PRIORITY_NORMAL)){AvRevertMmThreadCharacteristics(task);fail(e,"Windows audio scheduling priority failed");return 0;}
    auto id=nextHandle++;std::lock_guard<std::mutex> lock(schedulingMutex);schedulingTasks[id]={task,GetCurrentThreadId()};return id;
}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_audioThreadLeave(JNIEnv* e,jobject,jlong id){
    std::lock_guard<std::mutex> lock(schedulingMutex);auto task=schedulingTasks.find(id);
    if(task==schedulingTasks.end()){fail(e,"Audio scheduling registration is closed");return;}
    if(task->second.thread!=GetCurrentThreadId()){fail(e,"Audio scheduling must be released by its owning thread");return;}
    if(!AvRevertMmThreadCharacteristics(task->second.task)){fail(e,"Windows audio scheduling release failed");return;}
    schedulingTasks.erase(task);
}
extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_audioThreadRegistrationCount(JNIEnv*,jobject){
    std::lock_guard<std::mutex> lock(schedulingMutex);return (jint)schedulingTasks.size();
}


// SoundTouch is instantiated only for non-neutral tempo/pitch. Neutral bypass remains bit-exact decode PCM.
struct Tempo { soundtouch::SoundTouch engine;std::mutex mutex; };
static std::unordered_map<int64_t,std::shared_ptr<Tempo>> tempos;
static std::shared_ptr<Tempo> tempo(JNIEnv* e,jlong id){std::lock_guard<std::mutex> lock(handlesMutex);auto it=tempos.find(id);if(it==tempos.end()){fail(e,"Tempo handle is closed");return {};}return it->second;}
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_tempoOpen(JNIEnv* e,jobject,jfloat speed,jint pitchSteps){
    if(!std::isfinite(speed)||speed<.5f||speed>2.f||pitchSteps< -6||pitchSteps>6){fail(e,"Invalid tempo/pitch pair");return 0;}
    try{auto t=std::make_shared<Tempo>();t->engine.setSampleRate(48000);t->engine.setChannels(2);t->engine.setSetting(SETTING_USE_QUICKSEEK,0);t->engine.setTempo(speed);t->engine.setPitch(std::pow(2.0,pitchSteps/12.0));
        auto id=nextHandle++;std::lock_guard<std::mutex> lock(handlesMutex);tempos[id]=t;return id;
    }catch(const std::exception&){fail(e,"Pitch-preserving engine initialization failed");return 0;}
}
static float* tempoBuffer(JNIEnv* e,jobject buffer,jint frames){auto* data=(float*)e->GetDirectBufferAddress(buffer);if(!data||frames<1||frames>4096||e->GetDirectBufferCapacity(buffer)<(int64_t)frames*8){fail(e,"Invalid tempo PCM buffer");return nullptr;}return data;}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_tempoPut(JNIEnv* e,jobject,jlong id,jobject buffer,jint frames){
    auto t=tempo(e,id);if(!t)return;auto* data=tempoBuffer(e,buffer,frames);if(!data)return;
    for(int i=0;i<frames*2;i++)if(!std::isfinite(data[i])||std::abs(data[i])>1000000.f){fail(e,"Corrupt audio PCM supplied to tempo engine");return;}
    try{std::lock_guard<std::mutex> lock(t->mutex);t->engine.putSamples(data,frames);}catch(const std::exception&){fail(e,"Pitch-preserving PCM input failed");}
}
extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_tempoRead(JNIEnv* e,jobject,jlong id,jobject buffer,jint frames){
    auto t=tempo(e,id);if(!t)return 0;auto* data=tempoBuffer(e,buffer,frames);if(!data)return 0;
    try{std::lock_guard<std::mutex> lock(t->mutex);return t->engine.receiveSamples(data,frames);}catch(const std::exception&){fail(e,"Pitch-preserving PCM output failed");return 0;}
}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_tempoFlush(JNIEnv* e,jobject,jlong id){auto t=tempo(e,id);if(t)try{std::lock_guard<std::mutex> lock(t->mutex);t->engine.flush();}catch(const std::exception&){fail(e,"Pitch-preserving flush failed");}}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_tempoClear(JNIEnv* e,jobject,jlong id){auto t=tempo(e,id);if(t){std::lock_guard<std::mutex> lock(t->mutex);t->engine.clear();}}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_tempoClose(JNIEnv*,jobject,jlong id){std::lock_guard<std::mutex> lock(handlesMutex);tempos.erase(id);}
extern "C" JNIEXPORT jint JNICALL Java_com_musicglass_desktop_NativeAudio_tempoHandleCount(JNIEnv*,jobject){std::lock_guard<std::mutex> lock(handlesMutex);return (jint)tempos.size();}
extern "C" JNIEXPORT jstring JNICALL Java_com_musicglass_desktop_NativeAudio_tempoVersion(JNIEnv* e,jobject){return e->NewStringUTF(soundtouch::SoundTouch::getVersionString());}

// R2.26: file-only export; no audio endpoint or playback decoder handle is involved.
struct M4aJob {
    AVFormatContext *input=nullptr,*output=nullptr; AVIOContext* inputIo=nullptr; AVCodecContext *decode=nullptr,*encode=nullptr;
    SwrContext* swr=nullptr; AVAudioFifo* fifo=nullptr; AVPacket* packet=av_packet_alloc(); AVFrame* frame=av_frame_alloc();
    ~M4aJob(){av_packet_free(&packet);av_frame_free(&frame);if(fifo)av_audio_fifo_free(fifo);swr_free(&swr);
        avcodec_free_context(&decode);avcodec_free_context(&encode);avformat_close_input(&input);if(inputIo)avio_closep(&inputIo);
        if(output){if(output->pb)avio_closep(&output->pb);avformat_free_context(output);}}
};
static bool m4aPath(JNIEnv* e,jstring value,std::string& out){
    if(!value)return false;const jchar* chars=e->GetStringChars(value,nullptr);if(!chars)return false;
    int n=e->GetStringLength(value);bool absolute=n>2&&((chars[1]==':'&&(chars[2]=='\\'||chars[2]=='/'))||(chars[0]=='\\'&&chars[1]=='\\'));
    for(int i=0;i<n;i++)if(!chars[i])absolute=false;
    int count=absolute&&n<=32768?WideCharToMultiByte(CP_UTF8,WC_ERR_INVALID_CHARS,(LPCWCH)chars,n,nullptr,0,nullptr,nullptr):0;
    if(count>0){out.resize(count);WideCharToMultiByte(CP_UTF8,WC_ERR_INVALID_CHARS,(LPCWCH)chars,n,out.data(),count,nullptr,nullptr);}
    e->ReleaseStringChars(value,chars);return count>0;
}
static int m4aRun(JNIEnv* e,jstring source,jstring target,jobject callback,bool convert){
    std::string from,to;if(!m4aPath(e,source,from)||!m4aPath(e,target,to)||from==to)return AVERROR(EINVAL);
    jclass cls=e->GetObjectClass(callback);jmethodID update=e->GetMethodID(cls,"update","(F)Z");e->DeleteLocalRef(cls);if(!update)return AVERROR_EXIT;
    auto alive=[&](float progress){jboolean ok=e->CallBooleanMethod(callback,update,std::clamp(progress,0.f,1.f));return !e->ExceptionCheck()&&ok;};
    if(!alive(0))return AVERROR_EXIT;
    M4aJob j;if(!j.packet||!j.frame)return AVERROR(ENOMEM);
    j.input=avformat_alloc_context();if(!j.input)return AVERROR(ENOMEM);j.input->io_open=denyNestedOpen;
    AVDictionary* opts=nullptr;av_dict_set(&opts,"protocol_whitelist","file",0);av_dict_set(&opts,"format_whitelist","mov,ogg,matroska,webm,aac",0);
    int status=avio_open2(&j.inputIo,from.c_str(),AVIO_FLAG_READ,nullptr,&opts);
    if(status>=0){j.input->pb=j.inputIo;j.input->flags|=AVFMT_FLAG_CUSTOM_IO;status=avformat_open_input(&j.input,from.c_str(),nullptr,&opts);}
    av_dict_free(&opts);if(status<0)return status;
    if((status=avformat_find_stream_info(j.input,nullptr))<0)return status;
    const AVCodec* decoderCodec=nullptr;int index=av_find_best_stream(j.input,AVMEDIA_TYPE_AUDIO,-1,-1,&decoderCodec,0);if(index<0)return index;
    auto* input=j.input->streams[index];auto id=input->codecpar->codec_id;
    if(convert?(id!=AV_CODEC_ID_OPUS&&id!=AV_CODEC_ID_VORBIS):(id!=AV_CODEC_ID_AAC))return AVERROR(EINVAL);
    if((status=avformat_alloc_output_context2(&j.output,nullptr,"ipod",to.c_str()))<0||!j.output)return AVERROR(ENOMEM);
    auto* output=avformat_new_stream(j.output,nullptr);if(!output)return AVERROR(ENOMEM);
    if(!convert){
        if((status=avcodec_parameters_copy(output->codecpar,input->codecpar))<0)return status;
        output->codecpar->codec_tag=0;output->time_base=input->time_base;
    }else{
        j.decode=avcodec_alloc_context3(decoderCodec);if(!j.decode)return AVERROR(ENOMEM);
        if((status=avcodec_parameters_to_context(j.decode,input->codecpar))<0||(status=avcodec_open2(j.decode,decoderCodec,nullptr))<0)return status;
        if(j.decode->sample_rate<8000||j.decode->sample_rate>192000||j.decode->ch_layout.nb_channels<1||j.decode->ch_layout.nb_channels>8)return AVERROR(EINVAL);
        const AVCodec* encoder=avcodec_find_encoder(AV_CODEC_ID_AAC);if(!encoder)return AVERROR_ENCODER_NOT_FOUND;
        j.encode=avcodec_alloc_context3(encoder);if(!j.encode)return AVERROR(ENOMEM);
        const int* rates=nullptr;int rateCount=0;
        if(avcodec_get_supported_config(j.encode,encoder,AV_CODEC_CONFIG_SAMPLE_RATE,0,(const void**)&rates,&rateCount)<0||!rates||rateCount<1)return AVERROR(EINVAL);
        int rate=rates[0];for(int k=1;k<rateCount;k++)if(std::abs(rates[k]-j.decode->sample_rate)<std::abs(rate-j.decode->sample_rate))rate=rates[k];
        j.encode->sample_rate=rate;j.encode->sample_fmt=AV_SAMPLE_FMT_FLTP;j.encode->bit_rate=256000;j.encode->profile=AV_PROFILE_AAC_LOW;
        if((status=av_channel_layout_copy(&j.encode->ch_layout,&j.decode->ch_layout))<0)return status;
        j.encode->time_base=AVRational{1,j.encode->sample_rate};if(j.output->oformat->flags&AVFMT_GLOBALHEADER)j.encode->flags|=AV_CODEC_FLAG_GLOBAL_HEADER;
        if((status=avcodec_open2(j.encode,encoder,nullptr))<0)return status;
        if((status=avcodec_parameters_from_context(output->codecpar,j.encode))<0)return status;
        output->time_base=j.encode->time_base;
        if((status=swr_alloc_set_opts2(&j.swr,&j.encode->ch_layout,j.encode->sample_fmt,j.encode->sample_rate,&j.decode->ch_layout,j.decode->sample_fmt,j.decode->sample_rate,0,nullptr))<0||(status=swr_init(j.swr))<0)return status;
        j.fifo=av_audio_fifo_alloc(j.encode->sample_fmt,j.encode->ch_layout.nb_channels,1024);if(!j.fifo)return AVERROR(ENOMEM);
    }
    if((status=avio_open(&j.output->pb,to.c_str(),AVIO_FLAG_WRITE))<0)return status;
    if((status=avformat_write_header(j.output,nullptr))<0)return status;
    int64_t samples=0;bool wrote=false;
    auto writePackets=[&]()->int{
        while(true){int r=avcodec_receive_packet(j.encode,j.packet);if(r==AVERROR(EAGAIN)||r==AVERROR_EOF)return 0;if(r<0)return r;
            av_packet_rescale_ts(j.packet,j.encode->time_base,output->time_base);j.packet->stream_index=output->index;j.packet->pos=-1;
            r=av_interleaved_write_frame(j.output,j.packet);av_packet_unref(j.packet);if(r<0)return r;wrote=true;}
    };
    auto drainFifo=[&](bool last)->int{
        while(av_audio_fifo_size(j.fifo)>=j.encode->frame_size||(last&&av_audio_fifo_size(j.fifo)>0)){
            if(!alive(j.input->duration>0?(float)((double)samples/j.encode->sample_rate*AV_TIME_BASE/j.input->duration):0))return AVERROR_EXIT;
            AVFrame* f=av_frame_alloc();if(!f)return AVERROR(ENOMEM);
            f->nb_samples=std::min(av_audio_fifo_size(j.fifo),j.encode->frame_size);f->format=j.encode->sample_fmt;f->sample_rate=j.encode->sample_rate;
            int r=av_channel_layout_copy(&f->ch_layout,&j.encode->ch_layout);if(r>=0)r=av_frame_get_buffer(f,0);
            if(r>=0&&av_audio_fifo_read(j.fifo,(void**)f->data,f->nb_samples)!=f->nb_samples)r=AVERROR(EIO);
            f->pts=samples;samples+=f->nb_samples;if(r>=0)r=avcodec_send_frame(j.encode,f);av_frame_free(&f);if(r<0)return r;
            r=writePackets();if(r<0)return r;
        }return 0;
    };
    auto resample=[&](AVFrame* inputFrame)->int{
        int count=swr_get_out_samples(j.swr,inputFrame?inputFrame->nb_samples:0);if(count<0||count>1048576)return AVERROR(EINVAL);if(count==0)return 0;
        AVFrame* f=av_frame_alloc();if(!f)return AVERROR(ENOMEM);f->nb_samples=count;f->format=j.encode->sample_fmt;f->sample_rate=j.encode->sample_rate;
        int r=av_channel_layout_copy(&f->ch_layout,&j.encode->ch_layout);if(r>=0)r=av_frame_get_buffer(f,0);
        if(r>=0)r=swr_convert(j.swr,f->data,count,inputFrame?(const uint8_t**)inputFrame->extended_data:nullptr,inputFrame?inputFrame->nb_samples:0);
        if(r>0){int n=r;if(av_audio_fifo_realloc(j.fifo,av_audio_fifo_size(j.fifo)+n)<0)r=AVERROR(ENOMEM);else if(av_audio_fifo_write(j.fifo,(void**)f->data,n)!=n)r=AVERROR(EIO);else r=0;}
        av_frame_free(&f);return r<0?r:drainFifo(false);
    };
    auto receiveFrames=[&]()->int{
        while(true){int r=avcodec_receive_frame(j.decode,j.frame);if(r==AVERROR(EAGAIN)||r==AVERROR_EOF)return 0;if(r<0)return r;
            r=resample(j.frame);av_frame_unref(j.frame);if(r<0)return r;}
    };
    while((status=av_read_frame(j.input,j.packet))>=0){
        if(!alive(j.input->duration>0&&j.packet->pts!=AV_NOPTS_VALUE?(float)(j.packet->pts*av_q2d(input->time_base)*AV_TIME_BASE/j.input->duration):0))return AVERROR_EXIT;
        if(j.packet->stream_index!=index){av_packet_unref(j.packet);continue;}
        if(!convert){av_packet_rescale_ts(j.packet,input->time_base,output->time_base);j.packet->stream_index=output->index;j.packet->pos=-1;status=av_interleaved_write_frame(j.output,j.packet);wrote=true;}
        else status=avcodec_send_packet(j.decode,j.packet);
        av_packet_unref(j.packet);if(status<0)return status;if(convert&&(status=receiveFrames())<0)return status;
    }
    if(status!=AVERROR_EOF)return status;
    if(convert){if((status=avcodec_send_packet(j.decode,nullptr))<0||(status=receiveFrames())<0||(status=resample(nullptr))<0||(status=drainFifo(true))<0)return status;
        if((status=avcodec_send_frame(j.encode,nullptr))<0||(status=writePackets())<0)return status;}
    if(!wrote||!alive(1))return AVERROR_EXIT;
    if((status=av_write_trailer(j.output))<0)return status;
    avio_flush(j.output->pb);if(j.output->pb->error<0)return j.output->pb->error;
    return avio_closep(&j.output->pb);
}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_exportAac(JNIEnv* e,jobject,jstring source,jstring target,jobject progress){
    try{int code=progress?m4aRun(e,source,target,progress,false):AVERROR(EINVAL);if(code<0){char detail[AV_ERROR_MAX_STRING_SIZE];av_strerror(code,detail,sizeof(detail));std::string message="AAC export failed: "+std::to_string(code)+" ("+detail+")";fail(e,message.c_str());}}catch(const std::exception&){fail(e,"AAC export failed");}
}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_exportConvertAac(JNIEnv* e,jobject,jstring source,jstring target,jobject progress){
    try{int code=progress?m4aRun(e,source,target,progress,true):AVERROR(EINVAL);if(code<0){char detail[AV_ERROR_MAX_STRING_SIZE];av_strerror(code,detail,sizeof(detail));std::string message="AAC conversion failed: "+std::to_string(code)+" ("+detail+")";fail(e,message.c_str());}}catch(const std::exception&){fail(e,"AAC conversion failed");}
}


// R2.21: a separate monitor survives a removed renderer and a paused mixer. It never opens IAudioClient.
struct OutputRouteWatch;
class OutputRouteCallbacks final:public IMMNotificationClient,public IAudioEndpointVolumeCallback,public IAudioVolumeDuckNotification {
    std::atomic<ULONG> refs{1};OutputRouteWatch* watch;
    void changed();
    void communication(bool active);
public:
    explicit OutputRouteCallbacks(OutputRouteWatch* value):watch(value){}
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID id,void** out) override {
        if(!out)return E_POINTER;*out=nullptr;
        if(id==__uuidof(IUnknown)||id==__uuidof(IMMNotificationClient))*out=static_cast<IMMNotificationClient*>(this);
        else if(id==__uuidof(IAudioEndpointVolumeCallback))*out=static_cast<IAudioEndpointVolumeCallback*>(this);
        else if(id==__uuidof(IAudioVolumeDuckNotification))*out=static_cast<IAudioVolumeDuckNotification*>(this);
        else return E_NOINTERFACE;AddRef();return S_OK;
    }
    ULONG STDMETHODCALLTYPE AddRef() override{return ++refs;}
    ULONG STDMETHODCALLTYPE Release() override{auto n=--refs;if(!n)delete this;return n;}
    HRESULT STDMETHODCALLTYPE OnVolumeDuckNotification(LPCWSTR,UINT32 count) override{communication(count>0);return S_OK;}
    HRESULT STDMETHODCALLTYPE OnVolumeUnduckNotification(LPCWSTR) override{communication(false);return S_OK;}
    HRESULT STDMETHODCALLTYPE OnNotify(PAUDIO_VOLUME_NOTIFICATION_DATA) override{changed();return S_OK;}
    HRESULT STDMETHODCALLTYPE OnDefaultDeviceChanged(EDataFlow flow,ERole role,LPCWSTR) override{if(flow==eRender&&role==eMultimedia)changed();return S_OK;}
    HRESULT STDMETHODCALLTYPE OnDeviceAdded(LPCWSTR) override{changed();return S_OK;}
    HRESULT STDMETHODCALLTYPE OnDeviceRemoved(LPCWSTR) override{changed();return S_OK;}
    HRESULT STDMETHODCALLTYPE OnDeviceStateChanged(LPCWSTR,DWORD) override{changed();return S_OK;}
    HRESULT STDMETHODCALLTYPE OnPropertyValueChanged(LPCWSTR,const PROPERTYKEY) override{return S_OK;}
};
struct OutputRouteValue {
    std::wstring id;bool available=false,muted=false,interrupted=false;float volume=1.f;
    bool operator==(const OutputRouteValue& b)const{return id==b.id&&available==b.available&&muted==b.muted&&volume==b.volume&&interrupted==b.interrupted;}
};
struct OutputRouteWatch {
    HANDLE ready=CreateEventW(nullptr,TRUE,FALSE,nullptr),wake=CreateEventW(nullptr,FALSE,FALSE,nullptr),thread=nullptr;
    std::atomic<uint64_t> interruptions{0};std::atomic<bool> stopping{false},communicating{false};std::atomic<HRESULT> status{E_PENDING};
    std::wstring requested;std::mutex mutex;std::vector<OutputRouteValue> queue;bool overflow=false;
    void push(const OutputRouteValue& value){if(value.id.empty())return;std::lock_guard<std::mutex> lock(mutex);if(queue.size()==64){overflow=true;return;}queue.push_back(value);}
    ~OutputRouteWatch(){stopping=true;SetEvent(wake);if(thread){WaitForSingleObject(thread,INFINITE);CloseHandle(thread);}CloseHandle(ready);CloseHandle(wake);}
};
void OutputRouteCallbacks::changed(){SetEvent(watch->wake);}
void OutputRouteCallbacks::communication(bool active){if(active)++watch->interruptions;watch->communicating=active;changed();}
static void emitOutputRouteState(OutputRouteWatch* w,OutputRouteValue value,OutputRouteValue& previous,bool& havePrevious,uint64_t& seenInterruptions){
    value.interrupted=w->communicating.load();
    auto incidents=w->interruptions.load();if(incidents!=seenInterruptions){auto interrupted=value;interrupted.interrupted=true;w->push(interrupted);seenInterruptions=incidents;}
    if(havePrevious&&value.id!=previous.id){auto gone=previous;gone.available=false;w->push(gone);}
    if(!havePrevious||!(value==previous)){w->push(value);previous=value;havePrevious=true;}
}
static DWORD WINAPI outputRouteThread(void* arg){
    auto* w=static_cast<OutputRouteWatch*>(arg);HRESULT hr=CoInitializeEx(nullptr,COINIT_MULTITHREADED);bool com=SUCCEEDED(hr);
    IMMDeviceEnumerator* en=nullptr;IAudioEndpointVolume* volume=nullptr;IAudioSessionManager2* sessions=nullptr;OutputRouteCallbacks* callback=nullptr;
    std::wstring attached;OutputRouteValue previous;bool havePrevious=false;uint64_t seenInterruptions=0;
    auto detach=[&](){if(sessions){sessions->UnregisterDuckNotification(callback);sessions->Release();sessions=nullptr;}if(volume){volume->UnregisterControlChangeNotify(callback);volume->Release();volume=nullptr;}attached.clear();w->communicating=false;};
    if(SUCCEEDED(hr))hr=CoCreateInstance(__uuidof(MMDeviceEnumerator),nullptr,CLSCTX_ALL,__uuidof(IMMDeviceEnumerator),(void**)&en);
    if(SUCCEEDED(hr)){callback=new OutputRouteCallbacks(w);hr=en->RegisterEndpointNotificationCallback(callback);}
    w->status=hr;SetEvent(w->ready);
    while(SUCCEEDED(hr)&&!w->stopping){
        IMMDevice* device=nullptr;OutputRouteValue value;value.id=w->requested;
        HRESULT found=w->requested.empty()?en->GetDefaultAudioEndpoint(eRender,eMultimedia,&device):en->GetDevice(w->requested.c_str(),&device);
        if(SUCCEEDED(found)&&device){LPWSTR id=nullptr;DWORD state=0;
            if(SUCCEEDED(device->GetId(&id))&&id){value.id=id;CoTaskMemFree(id);}
            value.available=SUCCEEDED(device->GetState(&state))&&state==DEVICE_STATE_ACTIVE;
        }
        if(value.id.empty()&&havePrevious)value.id=previous.id;
        if(volume&&(!value.available||value.id!=attached))detach();
        if(value.available&&!volume){
            auto result=device->Activate(__uuidof(IAudioEndpointVolume),CLSCTX_ALL,nullptr,(void**)&volume);
            if(SUCCEEDED(result))result=volume->RegisterControlChangeNotify(callback);
            if(SUCCEEDED(result))result=device->Activate(__uuidof(IAudioSessionManager2),CLSCTX_ALL,nullptr,(void**)&sessions);
            // Observer only: NULL receives all communications notifications without changing Windows ducking.
            // https://learn.microsoft.com/windows/win32/api/audiopolicy/nf-audiopolicy-iaudiosessionmanager2-registerducknotification
            if(SUCCEEDED(result))result=sessions->RegisterDuckNotification(nullptr,callback);
            if(FAILED(result)){detach();value.available=false;}else attached=value.id;
        }
        if(volume){BOOL muted=FALSE;float scalar=1.f;
            auto result=volume->GetMute(&muted);if(SUCCEEDED(result))result=volume->GetMasterVolumeLevelScalar(&scalar);
            if(FAILED(result)){detach();value.available=false;}else if(!std::isfinite(scalar)||scalar<0.f||scalar>1.f){w->status=E_FAIL;if(device)device->Release();break;}
            else{value.muted=muted!=FALSE;value.volume=scalar;}
        }
        emitOutputRouteState(w,value,previous,havePrevious,seenInterruptions);
        if(device)device->Release();
        // Callbacks wake immediately. Periodic checks cover coalesced notifications and device-service recovery.
        WaitForSingleObject(w->wake,500);
    }
    detach();
    if(en){if(callback)en->UnregisterEndpointNotificationCallback(callback);en->Release();}
    if(callback)callback->Release();if(com)CoUninitialize();return 0;
}
static std::unordered_map<int64_t,std::shared_ptr<OutputRouteWatch>> outputRouteWatches;
extern "C" JNIEXPORT jlong JNICALL Java_com_musicglass_desktop_NativeAudio_routeWatchOpen(JNIEnv* e,jobject,jstring requested){
    auto w=std::make_shared<OutputRouteWatch>();
    if(requested){auto n=e->GetStringLength(requested);if(n<1||n>4096){fail(e,"Invalid endpoint identifier");return 0;}
        auto chars=e->GetStringChars(requested,nullptr);if(!chars)return 0;w->requested.assign((const wchar_t*)chars,n);e->ReleaseStringChars(requested,chars);
        if(w->requested.find(L'\0')!=std::wstring::npos){fail(e,"Invalid endpoint identifier");return 0;}}
    w->thread=CreateThread(nullptr,0,outputRouteThread,w.get(),0,nullptr);
    if(!w->thread||WaitForSingleObject(w->ready,5000)!=WAIT_OBJECT_0||FAILED(w->status)){fail(e,"Windows output monitoring could not start");return 0;}
    auto id=nextHandle++;{std::lock_guard<std::mutex> lock(handlesMutex);outputRouteWatches[id]=w;}return id;
}
extern "C" JNIEXPORT jobjectArray JNICALL Java_com_musicglass_desktop_NativeAudio_routeWatchPoll(JNIEnv* e,jobject,jlong id){
    std::shared_ptr<OutputRouteWatch> w;{std::lock_guard<std::mutex> lock(handlesMutex);auto it=outputRouteWatches.find(id);if(it==outputRouteWatches.end()){fail(e,"Output monitor is closed");return nullptr;}w=it->second;}
    std::vector<OutputRouteValue> values;{std::lock_guard<std::mutex> lock(w->mutex);if(w->overflow||FAILED(w->status)){fail(e,"Windows output monitoring failed");return nullptr;}values.swap(w->queue);}
    auto type=e->FindClass("java/lang/String");if(!type)return nullptr;auto result=e->NewObjectArray((jsize)values.size()*5,type,nullptr);e->DeleteLocalRef(type);if(!result)return nullptr;
    size_t at=0;for(const auto& value:values){std::ostringstream scalar;scalar.imbue(std::locale::classic());scalar<<std::setprecision(9)<<value.volume;auto ascii=scalar.str();
        std::wstring fields[5]={value.id,value.available?L"1":L"0",value.muted?L"1":L"0",std::wstring(ascii.begin(),ascii.end()),value.interrupted?L"1":L"0"};
        for(const auto& field:fields){auto text=e->NewString((const jchar*)field.data(),(jsize)field.size());if(!text)return nullptr;e->SetObjectArrayElement(result,(jsize)at++,text);e->DeleteLocalRef(text);if(e->ExceptionCheck())return nullptr;}}
    return result;
}
extern "C" JNIEXPORT void JNICALL Java_com_musicglass_desktop_NativeAudio_routeWatchClose(JNIEnv*,jobject,jlong id){
    std::shared_ptr<OutputRouteWatch> w;{std::lock_guard<std::mutex> lock(handlesMutex);auto it=outputRouteWatches.find(id);if(it!=outputRouteWatches.end()){w=it->second;outputRouteWatches.erase(it);}}
}

// Headless ABI/lifetime/queue contract probe. No enumerator, endpoint, volume service or audio client is opened.
extern "C" JNIEXPORT jlongArray JNICALL Java_com_musicglass_desktop_NativeAudio_routeWatchContractProbe(JNIEnv* e,jobject){
    jlong values[8]={};
    {OutputRouteWatch w;auto* callback=new OutputRouteCallbacks(&w);void* volume=nullptr;void* duck=nullptr;
        values[0]=SUCCEEDED(callback->QueryInterface(__uuidof(IAudioEndpointVolumeCallback),&volume));
        if(volume)static_cast<IAudioEndpointVolumeCallback*>(volume)->Release();
        values[1]=SUCCEEDED(callback->QueryInterface(__uuidof(IAudioVolumeDuckNotification),&duck));
        if(duck)static_cast<IAudioVolumeDuckNotification*>(duck)->Release();
        callback->OnVolumeDuckNotification(L"contract",1);values[2]=w.communicating.load();
        callback->OnVolumeUnduckNotification(L"contract");values[3]=w.communicating.load();
        callback->OnNotify(nullptr);callback->OnDeviceRemoved(L"contract");callback->Release();
        OutputRouteValue state,previous;state.id=L"contract";bool have=false;uint64_t seen=0;
        emitOutputRouteState(&w,state,previous,have,seen);values[6]=w.queue.at(0).interrupted;values[7]=w.queue.at(1).interrupted;w.queue.clear();
        for(int i=0;i<65;i++)w.push(state);
        values[4]=(jlong)w.queue.size();values[5]=w.overflow;
    }
    auto result=e->NewLongArray(8);if(result)e->SetLongArrayRegion(result,0,8,values);return result;
}
