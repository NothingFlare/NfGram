#include <cstdint>
#include <android/log.h>
#include "breakpad/src/client/linux/handler/exception_handler.h"
#include "breakpad/src/client/linux/handler/minidump_descriptor.h"
#include "tgnet/NativeByteBuffer.h"
#include "tgnet/BuffersStorage.h"
#include <libyuv.h>
#include <rlottie.h>
#include <map>
#include <memory>

extern "C" {
#include "libavformat/avio.h"
#include "libavcodec/codec.h"
#include "libavformat/avformat.h"
#include "libavutil/opt.h"
#include "libswscale/swscale.h"
}

namespace {
bool nfgramDumpCallback(const google_breakpad::MinidumpDescriptor &descriptor,
                        void *context,
                        bool succeeded) {
    __android_log_print(ANDROID_LOG_DEBUG, "tmessages",
                        "Wrote breakpad minidump at %s succeeded=%d\n",
                        descriptor.path(), succeeded);
    return false;
}
} // namespace

extern "C" {

void nfgram_setup_breakpad_handler(const char *dump_path) {
    if (dump_path == nullptr) {
        return;
    }
    google_breakpad::MinidumpDescriptor descriptor(dump_path);
    new google_breakpad::ExceptionHandler(descriptor, nullptr, nfgramDumpCallback, nullptr, true, -1);
}

int64_t nfgram_alloc_native_byte_buffer(uint32_t length, uint8_t **out_bytes) {
    NativeByteBuffer *buffer = BuffersStorage::getInstance().getFreeBuffer(length);
    if (buffer == nullptr) {
        if (out_bytes != nullptr) {
            *out_bytes = nullptr;
        }
        return 0;
    }
    if (out_bytes != nullptr) {
        *out_bytes = buffer->bytes();
    }
    return reinterpret_cast<int64_t>(buffer);
}

void nfgram_nv12_to_argb(const uint8_t *src_y,
                         int src_stride_y,
                         const uint8_t *src_uv,
                         int src_stride_uv,
                         uint8_t *dst_argb,
                         int dst_stride_argb,
                         int width,
                         int height) {
    libyuv::NV12ToARGB(src_y, src_stride_y, src_uv, src_stride_uv, dst_argb, dst_stride_argb, width, height);
}

static rlottie::FitzModifier to_fitz_modifier(int32_t fitz_modifier) {
    switch (fitz_modifier) {
        case 12: return rlottie::FitzModifier::Type12;
        case 3:  return rlottie::FitzModifier::Type3;
        case 4:  return rlottie::FitzModifier::Type4;
        case 5:  return rlottie::FitzModifier::Type5;
        case 6:  return rlottie::FitzModifier::Type6;
        default: return rlottie::FitzModifier::None;
    }
}

static std::map<int32_t, int32_t> *make_color_map(const int32_t *color_pairs, size_t pair_count) {
    if (color_pairs == nullptr || pair_count == 0) {
        return nullptr;
    }
    auto *colors = new std::map<int32_t, int32_t>();
    for (size_t i = 0; i < pair_count; i++) {
        (*colors)[color_pairs[i * 2]] = color_pairs[i * 2 + 1];
    }
    return colors;
}

void *nfgram_rlottie_load_from_data(const char *json,
                                    const char *key,
                                    const int32_t *color_pairs,
                                    size_t pair_count,
                                    int32_t fitz_modifier) {
    if (json == nullptr || key == nullptr) {
        return nullptr;
    }
    auto *colors = make_color_map(color_pairs, pair_count);
    auto anim = rlottie::Animation::loadFromData(json, key, colors, to_fitz_modifier(fitz_modifier));
    return anim.release();
}

void *nfgram_rlottie_load_from_file(const char *path,
                                    const int32_t *color_pairs,
                                    size_t pair_count,
                                    int32_t fitz_modifier) {
    if (path == nullptr) {
        return nullptr;
    }
    auto *colors = make_color_map(color_pairs, pair_count);
    auto anim = rlottie::Animation::loadFromFile(path, colors, to_fitz_modifier(fitz_modifier));
    return anim.release();
}

void nfgram_rlottie_destroy(void *anim) {
    delete static_cast<rlottie::Animation *>(anim);
}

size_t nfgram_rlottie_total_frame(void *anim) {
    return anim ? static_cast<rlottie::Animation *>(anim)->totalFrame() : 0;
}

double nfgram_rlottie_frame_rate(void *anim) {
    return anim ? static_cast<rlottie::Animation *>(anim)->frameRate() : 0.0;
}

double nfgram_rlottie_duration(void *anim) {
    return anim ? static_cast<rlottie::Animation *>(anim)->duration() : 0.0;
}

void nfgram_rlottie_set_layer_color(void *anim, const char *layer, float r, float g, float b) {
    if (anim && layer) {
        static_cast<rlottie::Animation *>(anim)->setValue<rlottie::Property::Color>(
            layer, rlottie::Color(r, g, b));
    }
}

void nfgram_rlottie_replace_colors(void *anim, const int32_t *color_pairs, size_t pair_count) {
    if (!anim || !color_pairs) {
        return;
    }
    auto *a = static_cast<rlottie::Animation *>(anim);
    if (a->colorMap) {
        for (size_t i = 0; i < pair_count; i++) {
            (*a->colorMap)[color_pairs[i * 2]] = color_pairs[i * 2 + 1];
        }
    }
    a->resetCurrentFrame();
}

bool nfgram_rlottie_render_sync(void *anim,
                                size_t frame,
                                uint32_t *pixels,
                                size_t w,
                                size_t h,
                                size_t stride,
                                bool clear) {
    if (!anim || !pixels) {
        return false;
    }
    bool result = false;
    rlottie::Surface surface(pixels, w, h, stride);
    static_cast<rlottie::Animation *>(anim)->renderSync(frame, surface, clear, &result);
    return result;
}

void nfgram_argb_to_i420(const uint8_t *src_argb,
                         int src_stride_argb,
                         uint8_t *dst_y,
                         int dst_stride_y,
                         uint8_t *dst_u,
                         int dst_stride_u,
                         uint8_t *dst_v,
                         int dst_stride_v,
                         int width,
                         int height) {
    libyuv::ARGBToI420(src_argb, src_stride_argb,
                       dst_y, dst_stride_y,
                       dst_u, dst_stride_u,
                       dst_v, dst_stride_v,
                       width, height);
}

void nfgram_argb_to_nv21(const uint8_t *src_argb,
                         int src_stride_argb,
                         uint8_t *dst_y,
                         int dst_stride_y,
                         uint8_t *dst_vu,
                         int dst_stride_vu,
                         int width,
                         int height) {
    libyuv::ARGBToNV21(src_argb, src_stride_argb,
                       dst_y, dst_stride_y,
                       dst_vu, dst_stride_vu,
                       width, height);
}

void nfgram_argb_to_nv12(const uint8_t *src_argb,
                         int src_stride_argb,
                         uint8_t *dst_y,
                         int dst_stride_y,
                         uint8_t *dst_uv,
                         int dst_stride_uv,
                         int width,
                         int height) {
    libyuv::ARGBToNV12(src_argb, src_stride_argb,
                       dst_y, dst_stride_y,
                       dst_uv, dst_stride_uv,
                       width, height);
}

struct NfGramWebmEncoderContext {
    AVCodecContext *codec_ctx = nullptr;
    AVFormatContext *fmt_ctx = nullptr;
    AVStream *video_stream = nullptr;
    AVFrame *frame = nullptr;
    int frame_count = 0;
    SwsContext *sws_ctx = nullptr;
};

static void nfgram_webm_free_ctx(NfGramWebmEncoderContext *ctx) {
    if (!ctx) return;
    if (ctx->frame) av_frame_free(&ctx->frame);
    if (ctx->codec_ctx) avcodec_free_context(&ctx->codec_ctx);
    if (ctx->sws_ctx) sws_freeContext(ctx->sws_ctx);
    if (ctx->fmt_ctx) {
        if (ctx->fmt_ctx->oformat && !(ctx->fmt_ctx->oformat->flags & AVFMT_NOFILE)) {
            avio_closep(&ctx->fmt_ctx->pb);
        }
        avformat_free_context(ctx->fmt_ctx);
    }
    delete ctx;
}

void *nfgram_webm_create(const char *output_path, int width, int height, int fps, int64_t bitrate) {
    if (!output_path) return nullptr;
    auto *ctx = new NfGramWebmEncoderContext();

    avformat_alloc_output_context2(&ctx->fmt_ctx, nullptr, "matroska", output_path);
    if (!ctx->fmt_ctx) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    if (!(ctx->fmt_ctx->oformat->flags & AVFMT_NOFILE)) {
        if (avio_open(&ctx->fmt_ctx->pb, output_path, AVIO_FLAG_WRITE) < 0) {
            nfgram_webm_free_ctx(ctx);
            return nullptr;
        }
    }

    const AVCodec *codec = avcodec_find_encoder(AV_CODEC_ID_VP9);
    if (!codec) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    ctx->codec_ctx = avcodec_alloc_context3(codec);
    if (!ctx->codec_ctx) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    ctx->codec_ctx->codec_id = AV_CODEC_ID_VP9;
    ctx->codec_ctx->codec_type = AVMEDIA_TYPE_VIDEO;
    ctx->codec_ctx->width = width;
    ctx->codec_ctx->height = height;
    ctx->codec_ctx->pix_fmt = AV_PIX_FMT_YUVA420P;
    ctx->codec_ctx->color_range = AVCOL_RANGE_MPEG;
    ctx->codec_ctx->color_primaries = AVCOL_PRI_BT709;
    ctx->codec_ctx->colorspace = AVCOL_SPC_BT709;
    ctx->codec_ctx->time_base = AVRational{1, fps};
    ctx->codec_ctx->framerate = AVRational{fps, 1};
    ctx->codec_ctx->bit_rate = bitrate;
    ctx->codec_ctx->rc_min_rate = bitrate / 8;
    ctx->codec_ctx->rc_max_rate = bitrate;

    if (ctx->fmt_ctx->oformat->flags & AVFMT_GLOBALHEADER) {
        ctx->codec_ctx->flags |= AV_CODEC_FLAG_GLOBAL_HEADER;
    }

    ctx->video_stream = avformat_new_stream(ctx->fmt_ctx, codec);
    if (!ctx->video_stream) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    ctx->video_stream->codecpar->codec_id = ctx->codec_ctx->codec_id;
    ctx->video_stream->codecpar->codec_type = ctx->codec_ctx->codec_type;
    ctx->video_stream->codecpar->width = ctx->codec_ctx->width;
    ctx->video_stream->codecpar->height = ctx->codec_ctx->height;
    ctx->video_stream->codecpar->format = ctx->codec_ctx->pix_fmt;
    ctx->video_stream->time_base = ctx->codec_ctx->time_base;

    if (avcodec_open2(ctx->codec_ctx, codec, nullptr) < 0) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    ctx->sws_ctx = sws_getContext(width, height, AV_PIX_FMT_RGBA, width, height, AV_PIX_FMT_YUVA420P, 0, nullptr, nullptr, nullptr);
    if (!ctx->sws_ctx) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    ctx->frame = av_frame_alloc();
    if (!ctx->frame) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }
    ctx->frame->format = ctx->codec_ctx->pix_fmt;
    ctx->frame->width = ctx->codec_ctx->width;
    ctx->frame->height = ctx->codec_ctx->height;
    if (av_frame_get_buffer(ctx->frame, 0) < 0) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    if (avcodec_parameters_from_context(ctx->video_stream->codecpar, ctx->codec_ctx) < 0) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    if (avformat_write_header(ctx->fmt_ctx, nullptr) < 0) {
        nfgram_webm_free_ctx(ctx);
        return nullptr;
    }

    return ctx;
}

bool nfgram_webm_write_frame(void *raw_ctx, const uint8_t *pixels, int width, int height) {
    auto *ctx = static_cast<NfGramWebmEncoderContext *>(raw_ctx);
    if (!ctx || !pixels) return false;

    if (av_frame_make_writable(ctx->frame) < 0) return false;

    const uint8_t *srcSlice[1] = {pixels};
    int srcStride[1] = {4 * width};
    sws_scale(ctx->sws_ctx, srcSlice, srcStride, 0, ctx->codec_ctx->height, ctx->frame->data, ctx->frame->linesize);

    ctx->frame->pts = ctx->frame_count++;
    if (avcodec_send_frame(ctx->codec_ctx, ctx->frame) < 0) return false;

    AVPacket pkt;
    av_init_packet(&pkt);
    pkt.data = nullptr;
    pkt.size = 0;

    int ret = 0;
    while (ret >= 0) {
        ret = avcodec_receive_packet(ctx->codec_ctx, &pkt);
        if (ret == AVERROR(EAGAIN) || ret == AVERROR_EOF) break;
        if (ret < 0) return false;
        av_packet_rescale_ts(&pkt, ctx->codec_ctx->time_base, ctx->video_stream->time_base);
        pkt.stream_index = ctx->video_stream->index;
        av_interleaved_write_frame(ctx->fmt_ctx, &pkt);
        av_packet_unref(&pkt);
    }
    return true;
}

void nfgram_webm_stop(void *raw_ctx) {
    auto *ctx = static_cast<NfGramWebmEncoderContext *>(raw_ctx);
    if (!ctx || !ctx->fmt_ctx) return;

    avcodec_send_frame(ctx->codec_ctx, nullptr);
    AVPacket pkt;
    av_init_packet(&pkt);
    pkt.data = nullptr;
    pkt.size = 0;

    while (true) {
        int ret = avcodec_receive_packet(ctx->codec_ctx, &pkt);
        if (ret == AVERROR(EAGAIN) || ret == AVERROR_EOF) break;
        if (ret < 0) {
            nfgram_webm_free_ctx(ctx);
            return;
        }
        av_packet_rescale_ts(&pkt, ctx->codec_ctx->time_base, ctx->video_stream->time_base);
        pkt.stream_index = ctx->video_stream->index;
        av_interleaved_write_frame(ctx->fmt_ctx, &pkt);
        av_packet_unref(&pkt);
    }

    av_write_trailer(ctx->fmt_ctx);
    nfgram_webm_free_ctx(ctx);
}

} // extern "C"
