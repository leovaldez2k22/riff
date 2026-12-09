#define NOMINMAX
#include <windows.h>
#include <objbase.h>
#include <cguid.h>
#include <mfapi.h>
#include <mfidl.h>
#include <mfreadwrite.h>
#include <mferror.h>
#include <propidl.h>
#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <limits>
#include <memory>
#include <mutex>
#include <new>
#include <unordered_map>
#include <utility>

#define EXPORT extern "C" __declspec(dllexport)

// T8.5 (G1 = A1): Media Foundation frames for the Theater player and animated covers. The source reader negotiates
// RGB32 through the video processor MFT (a hardware/DXVA transform when one exists, software otherwise) and hands back
// top-down BGRA rows through a bounded C ABI. Callers pass a local path or an https URL; nothing about a source is
// logged, written or returned in an error.
struct ComApartment {
    bool owned=false;
    ComApartment() noexcept { owned=SUCCEEDED(CoInitializeEx(nullptr,COINIT_MULTITHREADED)); }
    ~ComApartment() noexcept { if(owned)CoUninitialize(); }
    ComApartment(ComApartment const&)=delete;
    ComApartment& operator=(ComApartment const&)=delete;
};
static std::mutex mfMutex;
static int mfUsers=0;
static bool mfStarted=false;
static int32_t unexpected() noexcept {
    try {throw;} catch(std::bad_alloc const&) {return E_OUTOFMEMORY;} catch(...) {return E_FAIL;}
}
static int32_t mfAcquire() noexcept {
    std::lock_guard lock(mfMutex);
    if(!mfStarted) {
        HRESULT result=MFStartup(MF_VERSION,MFSTARTUP_FULL);
        if(FAILED(result)) return result;
        mfStarted=true;
    }
    ++mfUsers;
    return S_OK;
}
static void mfRelease() noexcept {
    // Shutdown stays inside the lock: otherwise an open that starts MF again between the unlock and MFShutdown could
    // lose its startup reference to this teardown.
    std::lock_guard lock(mfMutex);
    if(mfUsers>0 && --mfUsers==0 && mfStarted) {
        mfStarted=false;
        MFShutdown();
    }
}
/** One startup reference moves into the reader that consumes it; every other path releases it on unwind. */
struct MfUse {
    bool owned=false;
    MfUse() noexcept {owned=SUCCEEDED(mfAcquire());}
    ~MfUse() noexcept {if(owned)mfRelease();}
    MfUse(MfUse const&)=delete;
    MfUse& operator=(MfUse const&)=delete;
    void keep() noexcept {owned=false;}
};
struct ReaderHandle {
    IMFSourceReader* reader=nullptr;
    ~ReaderHandle() noexcept {if(reader)reader->Release();}
    IMFSourceReader* release() noexcept {auto value=reader;reader=nullptr;return value;}
};
struct VideoStream {
    IMFSourceReader* reader=nullptr;
    std::mutex io;
    std::atomic<bool> closed{false};
    int32_t width=0,height=0,stride=0,maxSize=0;
    int64_t durationMs=0;
    /** A live segment's media source, shut down here: its reader is told to leave it running, for a second pass. */
    IMFMediaSource* source=nullptr;
    ~VideoStream() noexcept {
        if(reader) {reader->Release();reader=nullptr;}
        if(source) {source->Shutdown();source->Release();source=nullptr;}
        mfRelease();
    }
};
static std::mutex registryMutex;
static std::unordered_map<uint64_t,std::shared_ptr<VideoStream>> streams;
static std::atomic<uint64_t> nextVideoId{1};
static void refreshFormat(VideoStream& stream) noexcept {
    if(!stream.reader) return;
    IMFMediaType* type=nullptr;
    if(FAILED(stream.reader->GetCurrentMediaType(MF_SOURCE_READER_FIRST_VIDEO_STREAM,&type)) || !type) return;
    UINT32 width=0,height=0,stride=0;
    if(SUCCEEDED(MFGetAttributeSize(type,MF_MT_FRAME_SIZE,&width,&height)) && width>0 && width<=16384 && height>0 && height<=16384) {
        stream.width=int32_t(width);stream.height=int32_t(height);
    }
    stream.stride=SUCCEEDED(type->GetUINT32(MF_MT_DEFAULT_STRIDE,&stride)) ? int32_t(stride) : stream.width*4;
    type->Release();
}
static int64_t durationOf(IMFSourceReader* reader) noexcept {
    PROPVARIANT value;
    PropVariantInit(&value);
    int64_t duration=0;
    if(SUCCEEDED(reader->GetPresentationAttribute(MF_SOURCE_READER_MEDIASOURCE,MF_PD_DURATION,&value))) {
        if(value.vt==VT_UI8) {
            uint64_t milliseconds=value.uhVal.QuadPart/10000;
            duration=milliseconds>uint64_t(std::numeric_limits<int64_t>::max()) ? std::numeric_limits<int64_t>::max() : int64_t(milliseconds);
        } else if(value.vt==VT_I8 && value.hVal.QuadPart>0) {
            duration=value.hVal.QuadPart/10000;
        }
        PropVariantClear(&value);
    }
    return duration;
}
/** A locked sample: the 2-D path keeps the real pitch (bottom-up frames have a negative one), the flat path uses the
 *  media type stride. Both unlock exactly once. */
struct LockedFrame {
    IMFMediaBuffer* buffer=nullptr;
    IMF2DBuffer* planar=nullptr;
    BYTE* data=nullptr;
    LONG pitch=0;
    DWORD length=0;
    bool planarLocked=false,linearLocked=false;
    ~LockedFrame() noexcept {
        if(planar) {
            if(planarLocked) planar->Unlock2D();
            planar->Release();
        } else if(buffer && linearLocked) buffer->Unlock();
        if(buffer) buffer->Release();
    }
    HRESULT open(IMFSample* sample) {
        HRESULT result=sample->GetBufferByIndex(0,&buffer);
        if(FAILED(result)) return result;
        buffer->GetCurrentLength(&length);
        if(SUCCEEDED(buffer->QueryInterface(IID_IMF2DBuffer,reinterpret_cast<void**>(&planar))) && planar) {
            result=planar->Lock2D(&data,&pitch);
            if(FAILED(result)) return result;
            planarLocked=true;
            return S_OK;
        }
        planar=nullptr;
        DWORD maximum=0;
        result=buffer->Lock(&data,&maximum,&length);
        if(FAILED(result)) return result;
        linearLocked=true;
        return S_OK;
    }
};
static int32_t copySample(VideoStream& stream,IMFSample* sample,uint8_t* out,int32_t capacity,int32_t* outWidth,int32_t* outHeight) {
    LockedFrame frame;
    HRESULT result=frame.open(sample);
    if(FAILED(result)) return result;
    if(!frame.data) return MF_E_INVALID_FORMAT;
    int32_t width=stream.width,height=stream.height;
    if(width<=0 || height<=0 || width>16384 || height>16384) return MF_E_INVALID_FORMAT;
    int64_t rowPitch=frame.planar ? int64_t(frame.pitch) : int64_t(stream.stride);
    if(rowPitch==0) rowPitch=int64_t(width)*4;
    bool bottomUp=rowPitch<0;
    int64_t rowBytes=bottomUp ? -rowPitch : rowPitch;
    if(rowBytes<int64_t(width)*4) rowBytes=int64_t(width)*4;
    if(!frame.planar && frame.length) {
        // A flat buffer may be tightly packed even when the media type advertises a padded stride.
        if(int64_t(frame.length)<rowBytes*(height-1)+int64_t(width)*4) {
            rowBytes=int64_t(width)*4;
            if(int64_t(frame.length)<rowBytes*height) return MF_E_INVALID_FORMAT;
        }
    }
    double scale=1.0;
    if(width>stream.maxSize || height>stream.maxSize) scale=std::min(double(stream.maxSize)/double(width),double(stream.maxSize)/double(height));
    int32_t targetWidth=std::max(1,int32_t(double(width)*scale));
    int32_t targetHeight=std::max(1,int32_t(double(height)*scale));
    if(int64_t(targetWidth)*targetHeight*4>int64_t(capacity)) {
        double shrink=std::sqrt(double(capacity)/(4.0*double(targetWidth)*double(targetHeight)));
        targetWidth=std::max(1,int32_t(double(targetWidth)*shrink));
        targetHeight=std::max(1,int32_t(double(targetHeight)*shrink));
        while(int64_t(targetWidth)*targetHeight*4>int64_t(capacity)) {
            if(targetWidth>1) --targetWidth;
            else if(targetHeight>1) --targetHeight;
            else return E_INVALIDARG;
        }
    }
    const uint8_t* source=frame.data;
    for(int32_t y=0;y<targetHeight;++y) {
        int32_t sourceY=targetHeight==height ? y : int32_t(int64_t(y)*height/targetHeight);
        const uint8_t* row=source+(bottomUp ? int64_t(height-1-sourceY) : int64_t(sourceY))*rowBytes;
        uint8_t* target=out+int64_t(y)*targetWidth*4;
        if(targetWidth==width) std::memcpy(target,row,size_t(width)*4);
        else for(int32_t x=0;x<targetWidth;++x) std::memcpy(target+int64_t(x)*4,row+(int64_t(x)*width/targetWidth)*4,4);
    }
    *outWidth=targetWidth;*outHeight=targetHeight;
    return S_OK;
}
static int32_t readFrame(VideoStream& stream,uint8_t* out,int32_t capacity,int32_t* outWidth,int32_t* outHeight,int64_t* outTimestamp,int32_t* outFlags) {
    DWORD index=0,flags=0;
    LONGLONG timestamp=0;
    IMFSample* sample=nullptr;
    HRESULT result=stream.reader->ReadSample(MF_SOURCE_READER_FIRST_VIDEO_STREAM,0,&index,&flags,&timestamp,&sample);
    if(FAILED(result)) {
        if(sample) sample->Release();
        return result;
    }
    int32_t reported=0;
    if(flags & MF_SOURCE_READERF_CURRENTMEDIATYPECHANGED) {refreshFormat(stream);reported|=2;}
    if(flags & MF_SOURCE_READERF_ENDOFSTREAM) reported|=1;
    if(flags & MF_SOURCE_READERF_ERROR) {
        if(sample) sample->Release();
        return E_FAIL;
    }
    if(!sample) {*outFlags=reported;return S_FALSE;}
    int32_t frameWidth=0,frameHeight=0;
    result=copySample(stream,sample,out,capacity,&frameWidth,&frameHeight);
    sample->Release();
    if(FAILED(result)) return result;
    *outWidth=frameWidth;*outHeight=frameHeight;
    *outTimestamp=timestamp>0 ? int64_t(timestamp/10000) : 0;
    *outFlags=reported;
    return S_OK;
}
EXPORT int32_t rw_video_open(wchar_t const* source,int32_t maxSize,uint64_t* outHandle,int32_t* outWidth,int32_t* outHeight,int64_t* outDurationMs) noexcept {
    if(!source || !outHandle || !outWidth || !outHeight || !outDurationMs) return E_INVALIDARG;
    *outHandle=0;*outWidth=0;*outHeight=0;*outDurationMs=0;
    if(maxSize<16 || maxSize>8192) return E_INVALIDARG;
    size_t length=0;
    while(length<4096 && source[length]) ++length;
    if(length==0 || length==4096) return E_INVALIDARG;
    for(size_t i=0;i<length;++i) if(source[i]<0x20 || source[i]==0x7f) return E_INVALIDARG;
    try {
        ComApartment apartment;
        if(!apartment.owned) return E_FAIL;
        MfUse startup;
        if(!startup.owned) return E_FAIL;
        IMFSourceReader* reader=nullptr;
        int32_t result=S_OK;
        // Pass 0 asks for hardware transforms; pass 1 is the software-only retry MF cannot always choose by itself.
        for(int pass=0;pass<2 && !reader;++pass) {
            IMFAttributes* attributes=nullptr;
            result=MFCreateAttributes(&attributes,4);
            if(SUCCEEDED(result)) {
                attributes->SetUINT32(MF_SOURCE_READER_ENABLE_VIDEO_PROCESSING,TRUE);
                if(pass==0) attributes->SetUINT32(MF_SOURCE_READER_ENABLE_ADVANCED_VIDEO_PROCESSING,TRUE);
                attributes->SetUINT32(MF_READWRITE_ENABLE_HARDWARE_TRANSFORMS,pass==0?TRUE:FALSE);
                result=MFCreateSourceReaderFromURL(source,attributes,&reader);
                attributes->Release();
            }
            if(SUCCEEDED(result)) result=reader->SetStreamSelection(MF_SOURCE_READER_ALL_STREAMS,FALSE);
            if(SUCCEEDED(result)) result=reader->SetStreamSelection(MF_SOURCE_READER_FIRST_VIDEO_STREAM,TRUE);
            IMFMediaType* type=nullptr;
            if(SUCCEEDED(result)) result=MFCreateMediaType(&type);
            if(SUCCEEDED(result)) result=type->SetGUID(MF_MT_MAJOR_TYPE,MFMediaType_Video);
            if(SUCCEEDED(result)) result=type->SetGUID(MF_MT_SUBTYPE,MFVideoFormat_RGB32);
            if(SUCCEEDED(result)) result=reader->SetCurrentMediaType(MF_SOURCE_READER_FIRST_VIDEO_STREAM,nullptr,type);
            if(type) type->Release();
            if(FAILED(result)) {
                if(reader) {reader->Release();reader=nullptr;}
            }
        }
        if(!reader) return result;
        ReaderHandle owned;
        owned.reader=reader;
        auto stream=std::make_shared<VideoStream>();
        stream->reader=owned.release();
        stream->maxSize=maxSize;
        startup.keep();
        refreshFormat(*stream);
        if(stream->width<=0 || stream->height<=0) return MF_E_INVALID_FORMAT;
        stream->durationMs=durationOf(reader);
        uint64_t handle=nextVideoId.fetch_add(1);
        {
            std::lock_guard lock(registryMutex);
            streams.emplace(handle,stream);
        }
        *outHandle=handle;*outWidth=stream->width;*outHeight=stream->height;*outDurationMs=stream->durationMs;
        return S_OK;
    } catch(...) {return unexpected();}
}
EXPORT int32_t rw_video_read_frame(uint64_t handle,uint8_t* bgra,int32_t capacity,int32_t* outWidth,int32_t* outHeight,int64_t* outPtsMs,int32_t* outFlags) noexcept {
    if(!handle || !bgra || capacity<4 || !outWidth || !outHeight || !outPtsMs || !outFlags) return E_INVALIDARG;
    *outWidth=0;*outHeight=0;*outPtsMs=0;*outFlags=0;
    try {
        ComApartment apartment;
        std::shared_ptr<VideoStream> stream;
        {
            std::lock_guard lock(registryMutex);
            auto found=streams.find(handle);
            if(found==streams.end()) return E_INVALIDARG;
            stream=found->second;
        }
        std::lock_guard lock(stream->io);
        if(stream->closed.load() || !stream->reader) return E_INVALIDARG;
        return readFrame(*stream,bgra,capacity,outWidth,outHeight,outPtsMs,outFlags);
    } catch(...) {return unexpected();}
}
EXPORT int32_t rw_video_seek(uint64_t handle,int64_t positionMs) noexcept {
    if(!handle || positionMs<0 || positionMs>std::numeric_limits<int64_t>::max()/10000) return E_INVALIDARG;
    try {
        ComApartment apartment;
        std::shared_ptr<VideoStream> stream;
        {
            std::lock_guard lock(registryMutex);
            auto found=streams.find(handle);
            if(found==streams.end()) return E_INVALIDARG;
            stream=found->second;
        }
        std::lock_guard lock(stream->io);
        if(stream->closed.load() || !stream->reader) return E_INVALIDARG;
        PROPVARIANT position;
        PropVariantInit(&position);
        position.vt=VT_I8;
        position.hVal.QuadPart=positionMs*10000;
        return stream->reader->SetCurrentPosition(GUID_NULL,position);
    } catch(...) {return unexpected();}
}
EXPORT int32_t rw_video_close(uint64_t handle) noexcept {
    if(!handle) return E_INVALIDARG;
    try {
        ComApartment apartment;
        std::shared_ptr<VideoStream> stream;
        {
            std::lock_guard lock(registryMutex);
            auto found=streams.find(handle);
            if(found==streams.end()) return E_INVALIDARG;
            stream=std::move(found->second);
            streams.erase(found);
        }
        stream->closed.store(true);
        // A read in flight owns the reader until it returns; try_lock lets this call finish promptly either way.
        std::unique_lock<std::mutex> lock(stream->io,std::try_to_lock);
        if(lock.owns_lock() && stream->reader) {
            stream->reader->Release();
            stream->reader=nullptr;
        }
        return S_OK;
    } catch(...) {return unexpected();}
}
EXPORT uint32_t rw_video_count() noexcept {
    std::lock_guard lock(registryMutex);
    return uint32_t(streams.size());
}

// Owner, 9 December 2026 ("do the live picture too, fix the native decoder"): a live station's picture. Media
// Foundation's HTTP source cannot follow an endless live response, and its MPEG-TS source reads a whole stream before it
// opens, so an endless feed never opens at all (9 December probes). Riff fetches the station's HLS segments itself,
// keeps only the video, rebases each segment's clocks to near zero (MF gives no frame from a stream whose clock starts
// far from zero) and opens each finished segment from memory here while the one before it plays.

// mfplat.dll exports it (Windows 7 and later), but the MinGW headers do not declare it.
extern "C" HRESULT WINAPI MFCreateMFByteStreamOnStream(IStream* stream,IMFByteStream** byteStream);

/**
 * One finished live segment, decoded from memory (kind 0: MPEG-TS, 1: fragmented MP4). The bytes are copied, so the
 * caller's buffer is free on return; the reader's frames carry the segment's own timestamps.
 */
EXPORT int32_t rw_video_open_memory(uint8_t const* bytes,int32_t count,int32_t kind,int32_t maxSize,uint64_t* outHandle,int32_t* outWidth,int32_t* outHeight,int64_t* outDurationMs) noexcept {
    if(!bytes || count<=0 || !outHandle || !outWidth || !outHeight || !outDurationMs || (kind!=0 && kind!=1)) return E_INVALIDARG;
    *outHandle=0;*outWidth=0;*outHeight=0;*outDurationMs=0;
    if(maxSize<16 || maxSize>8192) return E_INVALIDARG;
    try {
        ComApartment apartment;
        if(!apartment.owned) return E_FAIL;
        MfUse startup;
        if(!startup.owned) return E_FAIL;
        IStream* memory=nullptr;
        HRESULT result=CreateStreamOnHGlobal(nullptr,TRUE,&memory);
        if(FAILED(result)) return result;
        ULONG written=0;
        result=memory->Write(bytes,ULONG(count),&written);
        LARGE_INTEGER origin{};
        if(SUCCEEDED(result)) result=written==ULONG(count) ? memory->Seek(origin,STREAM_SEEK_SET,nullptr) : E_FAIL;
        IMFByteStream* feed=nullptr;
        if(SUCCEEDED(result)) result=MFCreateMFByteStreamOnStream(memory,&feed);
        memory->Release();
        if(FAILED(result)) return result;
        IMFSourceResolver* resolver=nullptr;
        result=MFCreateSourceResolver(&resolver);
        MF_OBJECT_TYPE type=MF_OBJECT_INVALID;
        IUnknown* object=nullptr;
        if(SUCCEEDED(result)) {
            result=resolver->CreateObjectFromByteStream(feed,kind==0 ? L"riff-live.ts" : L"riff-live.mp4",
                MF_RESOLUTION_MEDIASOURCE | MF_RESOLUTION_CONTENT_DOES_NOT_HAVE_TO_MATCH_EXTENSION_OR_MIME_TYPE,nullptr,&type,&object);
            resolver->Release();
        }
        feed->Release();
        if(FAILED(result)) return result;
        IMFMediaSource* source=nullptr;
        result=object->QueryInterface(IID_IMFMediaSource,reinterpret_cast<void**>(&source));
        object->Release();
        if(FAILED(result)) return result;
        IMFSourceReader* reader=nullptr;
        for(int pass=0;pass<2 && !reader;++pass) {
            IMFAttributes* attributes=nullptr;
            result=MFCreateAttributes(&attributes,3);
            if(SUCCEEDED(result)) {
                // Advanced video processing is refused (E_INVALIDARG) on a reader made from a media source; the plain
                // processor converts to RGB32, with hardware transforms on the first pass. The reader leaves the source
                // running when it goes, for the second pass; the stream shuts it down.
                attributes->SetUINT32(MF_SOURCE_READER_ENABLE_VIDEO_PROCESSING,TRUE);
                attributes->SetUINT32(MF_READWRITE_ENABLE_HARDWARE_TRANSFORMS,pass==0?TRUE:FALSE);
                attributes->SetUINT32(MF_SOURCE_READER_DISCONNECT_MEDIASOURCE_ON_SHUTDOWN,TRUE);
                result=MFCreateSourceReaderFromMediaSource(source,attributes,&reader);
                attributes->Release();
            }
            if(SUCCEEDED(result)) result=reader->SetStreamSelection(MF_SOURCE_READER_ALL_STREAMS,FALSE);
            if(SUCCEEDED(result)) result=reader->SetStreamSelection(MF_SOURCE_READER_FIRST_VIDEO_STREAM,TRUE);
            IMFMediaType* wanted=nullptr;
            if(SUCCEEDED(result)) result=MFCreateMediaType(&wanted);
            if(SUCCEEDED(result)) result=wanted->SetGUID(MF_MT_MAJOR_TYPE,MFMediaType_Video);
            if(SUCCEEDED(result)) result=wanted->SetGUID(MF_MT_SUBTYPE,MFVideoFormat_RGB32);
            if(SUCCEEDED(result)) result=reader->SetCurrentMediaType(MF_SOURCE_READER_FIRST_VIDEO_STREAM,nullptr,wanted);
            if(wanted) wanted->Release();
            if(FAILED(result) && reader) {reader->Release();reader=nullptr;}
        }
        if(!reader) {source->Shutdown();source->Release();return result;}
        ReaderHandle owned;
        owned.reader=reader;
        auto stream=std::make_shared<VideoStream>();
        stream->reader=owned.release();
        stream->source=source;
        stream->maxSize=maxSize;
        startup.keep();
        refreshFormat(*stream);
        if(stream->width<=0 || stream->height<=0) return MF_E_INVALID_FORMAT;
        stream->durationMs=durationOf(stream->reader);
        uint64_t handle=nextVideoId.fetch_add(1);
        {
            std::lock_guard lock(registryMutex);
            streams.emplace(handle,stream);
        }
        *outHandle=handle;*outWidth=stream->width;*outHeight=stream->height;*outDurationMs=stream->durationMs;
        return S_OK;
    } catch(...) {return unexpected();}
}
