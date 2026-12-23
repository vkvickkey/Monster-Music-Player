/*
 * MadMax FFmpeg demuxer.
 *
 * Opens audio files that Media3 has no extractor for (Monkey's Audio, WMA, TAK, WavPack,
 * Musepack, TTA, DSF, DSDIFF) with FFmpeg's libavformat, decodes them with libavcodec and
 * returns interleaved PCM to Kotlin (com.madmax.player.engine.ffmpeg.FfmpegDemuxer). The
 * Kotlin side wraps this in a Media3 Extractor that outputs "audio/raw", so everything after
 * it (DSP, mixer, output, bit-perfect) is MadMax's normal path.
 *
 * The file is read through a duplicated file descriptor with pread(), so FFmpeg can seek
 * anywhere in the file (several of these formats keep seek tables or tags at the end).
 *
 * Output sample kinds (must match FfmpegDemuxer.KIND_*):
 *   0 = 16-bit signed, 1 = 24-bit signed packed (3 bytes), 2 = 32-bit signed, 3 = 32-bit float.
 * All little-endian, channels interleaved.
 */

#include <jni.h>
#include <android/log.h>
#include <cerrno>
#include <cmath>
#include <cstdarg>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <sys/stat.h>
#include <unistd.h>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/avutil.h>
#include <libavutil/channel_layout.h>
#include <libavutil/mathematics.h>
#include <libavutil/samplefmt.h>
}

#define TAG "MadMaxFfmpeg"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

constexpr int KIND_S16 = 0;
constexpr int KIND_S24 = 1;
constexpr int KIND_S32 = 2;
constexpr int KIND_FLOAT = 3;

constexpr int RESULT_END = -1;
constexpr int RESULT_ERROR = -2;

/** Highest output rate MadMax's pipeline accepts (SampleRatePolicy.STANDARD_RATES tops out at 768 kHz). */
constexpr int MAX_OUTPUT_RATE = 768000;

// DSD decodes to DSD rate / 8 (DSD512 → 2.8224 MHz). The extractor decimates that to 88.2 or
// 176.4 kHz before it reaches the pipeline, so DSD codecs may go this high.
constexpr int MAX_DSD_DECODED_RATE = 2822400;
constexpr int IO_BUFFER_SIZE = 64 * 1024;

thread_local std::string gLastError;

struct Demuxer {
    int fd = -1;
    int64_t fileSize = 0;
    int64_t pos = 0;
    int64_t bytesRead = 0;

    AVIOContext *avio = nullptr;
    AVFormatContext *fmt = nullptr;
    AVCodecContext *dec = nullptr;
    const AVCodec *codec = nullptr;
    AVPacket *pkt = nullptr;
    AVFrame *frame = nullptr;
    int streamIndex = -1;
    AVRational timeBase{1, 1};
    int64_t startPts = 0;

    int kind = KIND_S16;
    int channels = 0;
    int sampleRate = 0;
    int bitsPerRawSample = 0;
    int64_t durationUs = -1;

    bool haveFrame = false;   // frame holds decoded samples not yet fully returned
    int frameOffset = 0;      // samples (per channel) of [frame] already returned
    int64_t framePtsUs = 0;   // presentation time of the first sample of [frame]
    int64_t nextPtsUs = 0;    // expected time of the next frame when it has no timestamp
    int64_t lastPtsUs = 0;    // time of the chunk returned by the last read
    bool inputEnded = false;  // av_read_frame reached the end; decoder is being drained
    bool decoderEnded = false;
};

std::string errorText(int err) {
    char buf[AV_ERROR_MAX_STRING_SIZE] = {0};
    av_strerror(err, buf, sizeof(buf));
    return std::string(buf);
}

void setError(const std::string &message) {
    gLastError = message;
    LOGE("%s", message.c_str());
}

int ioRead(void *opaque, uint8_t *buf, int size) {
    auto *d = static_cast<Demuxer *>(opaque);
    ssize_t n;
    do {
        n = pread64(d->fd, buf, static_cast<size_t>(size), d->pos);
    } while (n < 0 && errno == EINTR);
    if (n < 0) return AVERROR(errno);
    if (n == 0) return AVERROR_EOF;
    d->pos += n;
    d->bytesRead += n;
    return static_cast<int>(n);
}

int64_t ioSeek(void *opaque, int64_t offset, int whence) {
    auto *d = static_cast<Demuxer *>(opaque);
    whence &= ~AVSEEK_FORCE;
    if (whence == AVSEEK_SIZE) return d->fileSize;
    int64_t target;
    switch (whence) {
        case SEEK_SET: target = offset; break;
        case SEEK_CUR: target = d->pos + offset; break;
        case SEEK_END: target = d->fileSize + offset; break;
        default: return AVERROR(EINVAL);
    }
    if (target < 0) return AVERROR(EINVAL);
    d->pos = target;
    return target;
}

void ffmpegLog(void *avcl, int level, const char *format, va_list args) {
    if (level > av_log_get_level()) return;
    char line[1024];
    vsnprintf(line, sizeof(line), format, args);
    int prio = level <= AV_LOG_ERROR ? ANDROID_LOG_ERROR
             : level <= AV_LOG_WARNING ? ANDROID_LOG_WARN : ANDROID_LOG_INFO;
    __android_log_print(prio, TAG, "ffmpeg: %s", line);
}

void destroy(Demuxer *d) {
    if (!d) return;
    if (d->frame) av_frame_free(&d->frame);
    if (d->pkt) av_packet_free(&d->pkt);
    if (d->dec) avcodec_free_context(&d->dec);
    if (d->fmt) avformat_close_input(&d->fmt);  // does not free a custom AVIOContext
    if (d->avio) {
        av_freep(&d->avio->buffer);
        avio_context_free(&d->avio);
    }
    if (d->fd >= 0) close(d->fd);
    delete d;
}

int64_t toUs(const Demuxer *d, int64_t ts) {
    return av_rescale_q(ts - d->startPts, d->timeBase, AVRational{1, 1000000});
}

/**
 * Decodes the next frame into d->frame. Returns 0 on success, RESULT_END at the end of the
 * stream, RESULT_ERROR on a fatal error. Damaged packets are skipped with a warning.
 */
int decodeNext(Demuxer *d) {
    while (true) {
        int r = avcodec_receive_frame(d->dec, d->frame);
        if (r == 0) {
            int64_t ts = d->frame->best_effort_timestamp;
            d->framePtsUs = ts != AV_NOPTS_VALUE ? toUs(d, ts) : d->nextPtsUs;
            if (d->framePtsUs < 0) d->framePtsUs = 0;
            d->frameOffset = 0;
            d->haveFrame = true;
            return 0;
        }
        if (r == AVERROR_EOF) {
            d->decoderEnded = true;
            return RESULT_END;
        }
        if (r != AVERROR(EAGAIN)) {
            setError("Decoder error: " + errorText(r));
            return RESULT_ERROR;
        }

        // The decoder needs more input.
        if (d->inputEnded) {
            // Already sent the drain request; EAGAIN here would loop forever.
            d->decoderEnded = true;
            return RESULT_END;
        }
        r = av_read_frame(d->fmt, d->pkt);
        if (r < 0) {
            if (r != AVERROR_EOF) LOGW("Read error treated as end of file: %s", errorText(r).c_str());
            d->inputEnded = true;
            avcodec_send_packet(d->dec, nullptr);  // start draining
            continue;
        }
        if (d->pkt->stream_index != d->streamIndex) {
            av_packet_unref(d->pkt);
            continue;
        }
        r = avcodec_send_packet(d->dec, d->pkt);
        av_packet_unref(d->pkt);
        if (r < 0 && r != AVERROR(EAGAIN)) {
            LOGW("Skipping a damaged packet: %s", errorText(r).c_str());
        }
    }
}

int kindFor(AVSampleFormat sampleFormat, int bitsPerRawSample) {
    switch (av_get_packed_sample_fmt(sampleFormat)) {
        case AV_SAMPLE_FMT_U8:
        case AV_SAMPLE_FMT_S16:
            return KIND_S16;
        case AV_SAMPLE_FMT_S32:
        case AV_SAMPLE_FMT_S64:
            if (bitsPerRawSample > 0 && bitsPerRawSample <= 16) return KIND_S16;
            if (bitsPerRawSample > 0 && bitsPerRawSample <= 24) return KIND_S24;
            return KIND_S32;
        default:  // FLT, DBL
            return KIND_FLOAT;
    }
}

int bytesPerSample(int kind) {
    switch (kind) {
        case KIND_S16: return 2;
        case KIND_S24: return 3;
        default: return 4;
    }
}

/** Reads sample [i] of channel [ch] as a left-aligned 32-bit integer. */
inline int32_t sampleS32(const AVFrame *f, AVSampleFormat packed, bool planar, int ch, int i, int nch) {
    const uint8_t *p = planar ? f->extended_data[ch] : f->extended_data[0];
    const int idx = planar ? i : i * nch + ch;
    switch (packed) {
        case AV_SAMPLE_FMT_U8:  return (static_cast<int32_t>(p[idx]) - 128) * (1 << 24);
        case AV_SAMPLE_FMT_S16: return static_cast<int32_t>(reinterpret_cast<const int16_t *>(p)[idx]) * (1 << 16);
        case AV_SAMPLE_FMT_S32: return reinterpret_cast<const int32_t *>(p)[idx];
        case AV_SAMPLE_FMT_S64: return static_cast<int32_t>(reinterpret_cast<const int64_t *>(p)[idx] >> 32);
        case AV_SAMPLE_FMT_FLT:
        case AV_SAMPLE_FMT_DBL: {
            double x = packed == AV_SAMPLE_FMT_FLT
                       ? reinterpret_cast<const float *>(p)[idx]
                       : reinterpret_cast<const double *>(p)[idx];
            double v = std::floor(x * 2147483648.0 + 0.5);
            if (v > 2147483647.0) v = 2147483647.0;
            if (v < -2147483648.0) v = -2147483648.0;
            return static_cast<int32_t>(v);
        }
        default: return 0;
    }
}

/** Reads sample [i] of channel [ch] as float in [-1, 1). */
inline float sampleFloat(const AVFrame *f, AVSampleFormat packed, bool planar, int ch, int i, int nch) {
    const uint8_t *p = planar ? f->extended_data[ch] : f->extended_data[0];
    const int idx = planar ? i : i * nch + ch;
    switch (packed) {
        case AV_SAMPLE_FMT_FLT: return reinterpret_cast<const float *>(p)[idx];
        case AV_SAMPLE_FMT_DBL: return static_cast<float>(reinterpret_cast<const double *>(p)[idx]);
        default: return static_cast<float>(sampleS32(f, packed, planar, ch, i, nch) / 2147483648.0);
    }
}

/** Writes [count] samples per channel of [f], starting at [first], into [out]. */
void convert(const Demuxer *d, const AVFrame *f, int first, int count, uint8_t *out) {
    const auto format = static_cast<AVSampleFormat>(f->format);
    const AVSampleFormat packed = av_get_packed_sample_fmt(format);
    const bool planar = av_sample_fmt_is_planar(format) != 0;
    const int nch = d->channels;

    for (int i = first; i < first + count; ++i) {
        for (int ch = 0; ch < nch; ++ch) {
            switch (d->kind) {
                case KIND_S16: {
                    auto v = static_cast<int16_t>(sampleS32(f, packed, planar, ch, i, nch) >> 16);
                    std::memcpy(out, &v, 2);
                    out += 2;
                    break;
                }
                case KIND_S24: {
                    int32_t v = sampleS32(f, packed, planar, ch, i, nch) >> 8;
                    out[0] = static_cast<uint8_t>(v & 0xFF);
                    out[1] = static_cast<uint8_t>((v >> 8) & 0xFF);
                    out[2] = static_cast<uint8_t>((v >> 16) & 0xFF);
                    out += 3;
                    break;
                }
                case KIND_S32: {
                    int32_t v = sampleS32(f, packed, planar, ch, i, nch);
                    std::memcpy(out, &v, 4);
                    out += 4;
                    break;
                }
                default: {
                    float v = sampleFloat(f, packed, planar, ch, i, nch);
                    std::memcpy(out, &v, 4);
                    out += 4;
                    break;
                }
            }
        }
    }
}

Demuxer *openDemuxer(int sourceFd) {
    gLastError.clear();
    auto *d = new Demuxer();

    d->fd = dup(sourceFd);
    if (d->fd < 0) {
        setError(std::string("dup() failed: ") + strerror(errno));
        destroy(d);
        return nullptr;
    }
    struct stat st{};
    if (fstat(d->fd, &st) == 0) d->fileSize = static_cast<int64_t>(st.st_size);

    auto *ioBuffer = static_cast<uint8_t *>(av_malloc(IO_BUFFER_SIZE));
    d->avio = avio_alloc_context(ioBuffer, IO_BUFFER_SIZE, 0, d, ioRead, nullptr, ioSeek);
    d->fmt = avformat_alloc_context();
    if (!ioBuffer || !d->avio || !d->fmt) {
        if (!d->avio) av_free(ioBuffer);
        setError("Out of memory");
        destroy(d);
        return nullptr;
    }
    d->fmt->pb = d->avio;
    d->fmt->flags |= AVFMT_FLAG_CUSTOM_IO;

    int r = avformat_open_input(&d->fmt, nullptr, nullptr, nullptr);
    if (r < 0) {  // avformat_open_input frees and nulls d->fmt on failure
        setError("Unrecognized or damaged file: " + errorText(r));
        destroy(d);
        return nullptr;
    }
    r = avformat_find_stream_info(d->fmt, nullptr);
    if (r < 0) LOGW("avformat_find_stream_info: %s", errorText(r).c_str());

    d->streamIndex = av_find_best_stream(d->fmt, AVMEDIA_TYPE_AUDIO, -1, -1, &d->codec, 0);
    if (d->streamIndex < 0 || !d->codec) {
        setError("No playable audio stream (codec not included in this FFmpeg build?)");
        destroy(d);
        return nullptr;
    }
    for (unsigned i = 0; i < d->fmt->nb_streams; ++i) {
        if (static_cast<int>(i) != d->streamIndex) d->fmt->streams[i]->discard = AVDISCARD_ALL;
    }
    AVStream *st0 = d->fmt->streams[d->streamIndex];
    d->timeBase = st0->time_base;
    d->startPts = st0->start_time != AV_NOPTS_VALUE ? st0->start_time : 0;

    d->dec = avcodec_alloc_context3(d->codec);
    if (!d->dec || avcodec_parameters_to_context(d->dec, st0->codecpar) < 0) {
        setError("Could not set up the decoder");
        destroy(d);
        return nullptr;
    }
    d->dec->pkt_timebase = st0->time_base;
    r = avcodec_open2(d->dec, d->codec, nullptr);
    if (r < 0) {
        setError(std::string("Could not open decoder ") + d->codec->name + ": " + errorText(r));
        destroy(d);
        return nullptr;
    }

    d->pkt = av_packet_alloc();
    d->frame = av_frame_alloc();
    if (!d->pkt || !d->frame) {
        setError("Out of memory");
        destroy(d);
        return nullptr;
    }

    if (st0->duration != AV_NOPTS_VALUE && st0->duration > 0) {
        d->durationUs = av_rescale_q(st0->duration, st0->time_base, AVRational{1, 1000000});
    } else if (d->fmt->duration != AV_NOPTS_VALUE && d->fmt->duration > 0) {
        d->durationUs = d->fmt->duration;  // AV_TIME_BASE is microseconds
    }

    // Some decoders (WavPack, for one) only know the sample format after the first block,
    // so decode one frame now and keep it for the first read.
    r = decodeNext(d);
    if (r != 0) {
        if (gLastError.empty()) setError("The file contains no audio");
        destroy(d);
        return nullptr;
    }
    d->channels = d->frame->ch_layout.nb_channels;
    d->sampleRate = d->frame->sample_rate;
    d->bitsPerRawSample = d->dec->bits_per_raw_sample;
    d->kind = kindFor(static_cast<AVSampleFormat>(d->frame->format), d->bitsPerRawSample);

    if (d->channels < 1 || d->channels > 8) {
        setError("Unsupported channel count " + std::to_string(d->channels));
        destroy(d);
        return nullptr;
    }
    const bool isDsd = std::strncmp(d->codec->name, "dsd_", 4) == 0;
    const int maxRate = isDsd ? MAX_DSD_DECODED_RATE : MAX_OUTPUT_RATE;
    if (d->sampleRate <= 0 || d->sampleRate > maxRate) {
        setError("Unsupported decoded sample rate " + std::to_string(d->sampleRate) + " Hz");
        destroy(d);
        return nullptr;
    }

    LOGI("Opened %s / %s: %d ch, %d Hz, %s, raw bits %d, kind %d, duration %lld us",
         d->fmt->iformat->name, d->codec->name, d->channels, d->sampleRate,
         av_get_sample_fmt_name(static_cast<AVSampleFormat>(d->frame->format)),
         d->bitsPerRawSample, d->kind, static_cast<long long>(d->durationUs));
    return d;
}

/** Copies up to out.length bytes of PCM into [out]; see RESULT_* for negative values. */
int readInto(Demuxer *d, JNIEnv *env, jbyteArray out) {
    if (d->decoderEnded && !d->haveFrame) return RESULT_END;
    if (!d->haveFrame) {
        int r = decodeNext(d);
        if (r != 0) return r;
    }

    AVFrame *f = d->frame;
    if (f->ch_layout.nb_channels != d->channels || f->sample_rate != d->sampleRate) {
        // A mid-stream format change would need a new Media3 format; drop such frames.
        LOGW("Dropping a frame with a different format (%d ch, %d Hz)",
             f->ch_layout.nb_channels, f->sample_rate);
        av_frame_unref(f);
        d->haveFrame = false;
        return 0;
    }

    const int frameBytes = d->channels * bytesPerSample(d->kind);
    const jsize capacity = env->GetArrayLength(out);
    const int maxSamples = capacity / frameBytes;
    if (maxSamples <= 0) {
        setError("Output buffer too small");
        return RESULT_ERROR;
    }
    const int remaining = f->nb_samples - d->frameOffset;
    const int count = remaining < maxSamples ? remaining : maxSamples;

    void *dst = env->GetPrimitiveArrayCritical(out, nullptr);
    if (!dst) {
        setError("Could not access the output buffer");
        return RESULT_ERROR;
    }
    convert(d, f, d->frameOffset, count, static_cast<uint8_t *>(dst));
    env->ReleasePrimitiveArrayCritical(out, dst, 0);

    d->lastPtsUs = d->framePtsUs + av_rescale(d->frameOffset, 1000000, d->sampleRate);
    d->frameOffset += count;
    if (d->frameOffset >= f->nb_samples) {
        d->nextPtsUs = d->framePtsUs + av_rescale(f->nb_samples, 1000000, d->sampleRate);
        av_frame_unref(f);
        d->haveFrame = false;
    }
    return count * frameBytes;
}

bool seekTo(Demuxer *d, int64_t timeUs) {
    if (timeUs < 0) timeUs = 0;
    int64_t ts = av_rescale_q(timeUs, AVRational{1, 1000000}, d->timeBase) + d->startPts;
    int r = av_seek_frame(d->fmt, d->streamIndex, ts, AVSEEK_FLAG_BACKWARD);
    if (r < 0) {
        r = avformat_seek_file(d->fmt, -1, INT64_MIN, timeUs, timeUs, 0);
    }
    avcodec_flush_buffers(d->dec);
    av_frame_unref(d->frame);
    d->haveFrame = false;
    d->frameOffset = 0;
    d->inputEnded = false;
    d->decoderEnded = false;
    d->nextPtsUs = timeUs;
    if (r < 0) {
        setError("Seek failed: " + errorText(r));
        return false;
    }
    return true;
}

inline Demuxer *from(jlong handle) {
    return reinterpret_cast<Demuxer *>(static_cast<intptr_t>(handle));
}

}  // namespace

#define JNI_FN(name) Java_com_madmax_player_engine_ffmpeg_FfmpegDemuxer_##name

extern "C" {

JNIEXPORT jint JNI_OnLoad(JavaVM *, void *) {
    av_log_set_level(AV_LOG_WARNING);
    av_log_set_callback(ffmpegLog);
    return JNI_VERSION_1_6;
}

JNIEXPORT jlong JNICALL JNI_FN(nativeOpen)(JNIEnv *, jclass, jint fd) {
    return static_cast<jlong>(reinterpret_cast<intptr_t>(openDemuxer(fd)));
}

JNIEXPORT jstring JNICALL JNI_FN(nativeLastError)(JNIEnv *env, jclass) {
    return env->NewStringUTF(gLastError.c_str());
}

/** Fills [info] with {kind, channels, sampleRate, bitsPerRawSample}. */
JNIEXPORT void JNICALL JNI_FN(nativeGetInfo)(JNIEnv *env, jclass, jlong handle, jintArray info) {
    Demuxer *d = from(handle);
    jint values[4] = {d->kind, d->channels, d->sampleRate, d->bitsPerRawSample};
    env->SetIntArrayRegion(info, 0, 4, values);
}

JNIEXPORT jstring JNICALL JNI_FN(nativeGetCodecName)(JNIEnv *env, jclass, jlong handle) {
    Demuxer *d = from(handle);
    std::string name = std::string(d->fmt->iformat->name) + "/" + d->codec->name;
    return env->NewStringUTF(name.c_str());
}

JNIEXPORT jlong JNICALL JNI_FN(nativeGetDurationUs)(JNIEnv *, jclass, jlong handle) {
    return from(handle)->durationUs;
}

JNIEXPORT jlong JNICALL JNI_FN(nativeGetFileSize)(JNIEnv *, jclass, jlong handle) {
    return from(handle)->fileSize;
}

JNIEXPORT jlong JNICALL JNI_FN(nativeGetBytesRead)(JNIEnv *, jclass, jlong handle) {
    return from(handle)->bytesRead;
}

JNIEXPORT jlong JNICALL JNI_FN(nativeGetLastPtsUs)(JNIEnv *, jclass, jlong handle) {
    return from(handle)->lastPtsUs;
}

JNIEXPORT jint JNICALL JNI_FN(nativeRead)(JNIEnv *env, jclass, jlong handle, jbyteArray out) {
    return readInto(from(handle), env, out);
}

JNIEXPORT jboolean JNICALL JNI_FN(nativeSeek)(JNIEnv *, jclass, jlong handle, jlong timeUs) {
    return seekTo(from(handle), timeUs) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL JNI_FN(nativeClose)(JNIEnv *, jclass, jlong handle) {
    destroy(from(handle));
}

}  // extern "C"
