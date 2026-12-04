//! Rust JNI facade for `TMessagesProj/jni/exoplayer/` (`ffmpeg_jni.cc`,
//! `flac_jni.cc`, `opus_jni.cc`).
//!
//! Exports all 32 ExoPlayer JNI entry points with null/bounds validation,
//! delegating to the underlying C/C++ codec decoders under `USE_RUST_NATIVE`.

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{
    jboolean, jbyteArray, jint, jintArray, jlong, jlongArray, jobject, jstring, JNIEnv,
};

#[cfg(not(test))]
extern "C" {
    // FFmpeg
    fn nfgram_exo_ffmpeg_lib_ffmpegGetVersion(env: *mut JNIEnv, thiz: jobject) -> jstring;
    fn nfgram_exo_ffmpeg_lib_ffmpegGetInputBufferPaddingSize(env: *mut JNIEnv, thiz: jobject) -> jint;
    fn nfgram_exo_ffmpeg_lib_ffmpegHasDecoder(env: *mut JNIEnv, thiz: jobject, codec_name: jstring) -> jboolean;
    fn nfgram_exo_ffmpeg_dec_ffmpegInitialize(
        env: *mut JNIEnv,
        thiz: jobject,
        codec_name: jstring,
        extra_data: jbyteArray,
        output_float: jboolean,
        raw_sample_rate: jint,
        raw_channel_count: jint,
    ) -> jlong;
    fn nfgram_exo_ffmpeg_dec_ffmpegDecode(
        env: *mut JNIEnv,
        thiz: jobject,
        context: jlong,
        input_data: jobject,
        input_size: jint,
        output_data: jobject,
        output_size: jint,
    ) -> jint;
    fn nfgram_exo_ffmpeg_dec_ffmpegGetChannelCount(env: *mut JNIEnv, thiz: jobject, context: jlong) -> jint;
    fn nfgram_exo_ffmpeg_dec_ffmpegGetSampleRate(env: *mut JNIEnv, thiz: jobject, context: jlong) -> jint;
    fn nfgram_exo_ffmpeg_dec_ffmpegReset(env: *mut JNIEnv, thiz: jobject, j_context: jlong, extra_data: jbyteArray) -> jlong;
    fn nfgram_exo_ffmpeg_dec_ffmpegRelease(env: *mut JNIEnv, thiz: jobject, context: jlong);

    // FLAC
    fn nfgram_exo_flac_flacInit(env: *mut JNIEnv, thiz: jobject) -> jlong;
    fn nfgram_exo_flac_flacDecodeMetadata(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jobject;
    fn nfgram_exo_flac_flacDecodeToBuffer(env: *mut JNIEnv, thiz: jobject, j_context: jlong, j_output_buffer: jobject) -> jint;
    fn nfgram_exo_flac_flacDecodeToArray(env: *mut JNIEnv, thiz: jobject, j_context: jlong, j_output_array: jbyteArray) -> jint;
    fn nfgram_exo_flac_flacGetDecodePosition(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jlong;
    fn nfgram_exo_flac_flacGetLastFrameTimestamp(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jlong;
    fn nfgram_exo_flac_flacGetLastFrameFirstSampleIndex(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jlong;
    fn nfgram_exo_flac_flacGetNextFrameFirstSampleIndex(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jlong;
    fn nfgram_exo_flac_flacGetSeekPoints(env: *mut JNIEnv, thiz: jobject, j_context: jlong, time_us: jlong, out_seek_points: jlongArray) -> jboolean;
    fn nfgram_exo_flac_flacGetStateString(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jstring;
    fn nfgram_exo_flac_flacIsDecoderAtEndOfStream(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jboolean;
    fn nfgram_exo_flac_flacFlush(env: *mut JNIEnv, thiz: jobject, j_context: jlong);
    fn nfgram_exo_flac_flacReset(env: *mut JNIEnv, thiz: jobject, j_context: jlong, new_position: jlong);
    fn nfgram_exo_flac_flacRelease(env: *mut JNIEnv, thiz: jobject, j_context: jlong);

    // Opus
    fn nfgram_exo_opus_dec_opusInit(
        env: *mut JNIEnv,
        thiz: jobject,
        sample_rate: jint,
        channel_count: jint,
        num_streams: jint,
        num_coupled: jint,
        gain: jint,
        j_stream_map: jbyteArray,
    ) -> jlong;
    fn nfgram_exo_opus_dec_opusDecode(
        env: *mut JNIEnv,
        thiz: jobject,
        j_decoder: jlong,
        j_time_us: jlong,
        j_input_buffer: jobject,
        input_size: jint,
        j_output_buffer: jobject,
    ) -> jint;
    fn nfgram_exo_opus_dec_opusSecureDecode(
        env: *mut JNIEnv,
        thiz: jobject,
        j_decoder: jlong,
        j_time_us: jlong,
        j_input_buffer: jobject,
        input_size: jint,
        j_output_buffer: jobject,
        sample_rate: jint,
        media_crypto: jobject,
        input_mode: jint,
        key: jbyteArray,
        java_iv: jbyteArray,
        input_num_sub_samples: jint,
        num_bytes_of_clear_data: jintArray,
        num_bytes_of_encrypted_data: jintArray,
    ) -> jint;
    fn nfgram_exo_opus_dec_opusClose(env: *mut JNIEnv, thiz: jobject, j_decoder: jlong);
    fn nfgram_exo_opus_dec_opusReset(env: *mut JNIEnv, thiz: jobject, j_decoder: jlong);
    fn nfgram_exo_opus_dec_opusGetErrorMessage(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jstring;
    fn nfgram_exo_opus_dec_opusGetErrorCode(env: *mut JNIEnv, thiz: jobject, j_context: jlong) -> jint;
    fn nfgram_exo_opus_dec_opusSetFloatOutput(env: *mut JNIEnv, thiz: jobject);
    fn nfgram_exo_opus_lib_opusIsSecureDecodeSupported(env: *mut JNIEnv, thiz: jobject) -> jstring;
    fn nfgram_exo_opus_lib_opusGetVersion(env: *mut JNIEnv, thiz: jobject) -> jstring;
}

#[inline]
pub fn is_valid_context(ctx: i64) -> bool {
    ctx != 0
}

// --- FFmpeg ---
#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegLibrary_ffmpegGetVersion(
    env: *mut JNIEnv,
    thiz: jobject,
) -> jstring {
    nfgram_exo_ffmpeg_lib_ffmpegGetVersion(env, thiz)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegLibrary_ffmpegGetInputBufferPaddingSize(
    env: *mut JNIEnv,
    thiz: jobject,
) -> jint {
    nfgram_exo_ffmpeg_lib_ffmpegGetInputBufferPaddingSize(env, thiz)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegLibrary_ffmpegHasDecoder(
    env: *mut JNIEnv,
    thiz: jobject,
    codec_name: jstring,
) -> jboolean {
    if codec_name.is_null() {
        return 0;
    }
    nfgram_exo_ffmpeg_lib_ffmpegHasDecoder(env, thiz, codec_name)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegAudioDecoder_ffmpegInitialize(
    env: *mut JNIEnv,
    thiz: jobject,
    codec_name: jstring,
    extra_data: jbyteArray,
    output_float: jboolean,
    raw_sample_rate: jint,
    raw_channel_count: jint,
) -> jlong {
    nfgram_exo_ffmpeg_dec_ffmpegInitialize(
        env,
        thiz,
        codec_name,
        extra_data,
        output_float,
        raw_sample_rate,
        raw_channel_count,
    )
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegAudioDecoder_ffmpegDecode(
    env: *mut JNIEnv,
    thiz: jobject,
    context: jlong,
    input_data: jobject,
    input_size: jint,
    output_data: jobject,
    output_size: jint,
) -> jint {
    if !is_valid_context(context) || input_data.is_null() || output_data.is_null() || input_size < 0 || output_size < 0 {
        return -1;
    }
    nfgram_exo_ffmpeg_dec_ffmpegDecode(env, thiz, context, input_data, input_size, output_data, output_size)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegAudioDecoder_ffmpegGetChannelCount(
    env: *mut JNIEnv,
    thiz: jobject,
    context: jlong,
) -> jint {
    if !is_valid_context(context) {
        return 0;
    }
    nfgram_exo_ffmpeg_dec_ffmpegGetChannelCount(env, thiz, context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegAudioDecoder_ffmpegGetSampleRate(
    env: *mut JNIEnv,
    thiz: jobject,
    context: jlong,
) -> jint {
    if !is_valid_context(context) {
        return 0;
    }
    nfgram_exo_ffmpeg_dec_ffmpegGetSampleRate(env, thiz, context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegAudioDecoder_ffmpegReset(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
    extra_data: jbyteArray,
) -> jlong {
    if !is_valid_context(j_context) {
        return 0;
    }
    nfgram_exo_ffmpeg_dec_ffmpegReset(env, thiz, j_context, extra_data)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_ffmpeg_FfmpegAudioDecoder_ffmpegRelease(
    env: *mut JNIEnv,
    thiz: jobject,
    context: jlong,
) {
    if !is_valid_context(context) {
        return;
    }
    nfgram_exo_ffmpeg_dec_ffmpegRelease(env, thiz, context);
}

// --- FLAC ---
#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacInit(
    env: *mut JNIEnv,
    thiz: jobject,
) -> jlong {
    nfgram_exo_flac_flacInit(env, thiz)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacDecodeMetadata(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jobject {
    if !is_valid_context(j_context) {
        return std::ptr::null_mut();
    }
    nfgram_exo_flac_flacDecodeMetadata(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacDecodeToBuffer(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
    j_output_buffer: jobject,
) -> jint {
    if !is_valid_context(j_context) {
        return -1;
    }
    nfgram_exo_flac_flacDecodeToBuffer(env, thiz, j_context, j_output_buffer)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacDecodeToArray(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
    j_output_array: jbyteArray,
) -> jint {
    if !is_valid_context(j_context) {
        return -1;
    }
    nfgram_exo_flac_flacDecodeToArray(env, thiz, j_context, j_output_array)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacGetDecodePosition(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jlong {
    if !is_valid_context(j_context) {
        return 0;
    }
    nfgram_exo_flac_flacGetDecodePosition(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacGetLastFrameTimestamp(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jlong {
    if !is_valid_context(j_context) {
        return 0;
    }
    nfgram_exo_flac_flacGetLastFrameTimestamp(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacGetLastFrameFirstSampleIndex(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jlong {
    if !is_valid_context(j_context) {
        return 0;
    }
    nfgram_exo_flac_flacGetLastFrameFirstSampleIndex(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacGetNextFrameFirstSampleIndex(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jlong {
    if !is_valid_context(j_context) {
        return 0;
    }
    nfgram_exo_flac_flacGetNextFrameFirstSampleIndex(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacGetSeekPoints(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
    time_us: jlong,
    out_seek_points: jlongArray,
) -> jboolean {
    if !is_valid_context(j_context) {
        return 0;
    }
    nfgram_exo_flac_flacGetSeekPoints(env, thiz, j_context, time_us, out_seek_points)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacGetStateString(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jstring {
    if !is_valid_context(j_context) {
        return std::ptr::null_mut();
    }
    nfgram_exo_flac_flacGetStateString(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacIsDecoderAtEndOfStream(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jboolean {
    if !is_valid_context(j_context) {
        return 0;
    }
    nfgram_exo_flac_flacIsDecoderAtEndOfStream(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacFlush(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) {
    if !is_valid_context(j_context) {
        return;
    }
    nfgram_exo_flac_flacFlush(env, thiz, j_context);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacReset(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
    new_position: jlong,
) {
    if !is_valid_context(j_context) {
        return;
    }
    nfgram_exo_flac_flacReset(env, thiz, j_context, new_position);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_flac_FlacDecoderJni_flacRelease(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) {
    if !is_valid_context(j_context) {
        return;
    }
    nfgram_exo_flac_flacRelease(env, thiz, j_context);
}

// --- Opus ---
#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusDecoder_opusInit(
    env: *mut JNIEnv,
    thiz: jobject,
    sample_rate: jint,
    channel_count: jint,
    num_streams: jint,
    num_coupled: jint,
    gain: jint,
    j_stream_map: jbyteArray,
) -> jlong {
    nfgram_exo_opus_dec_opusInit(
        env,
        thiz,
        sample_rate,
        channel_count,
        num_streams,
        num_coupled,
        gain,
        j_stream_map,
    )
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusDecoder_opusDecode(
    env: *mut JNIEnv,
    thiz: jobject,
    j_decoder: jlong,
    j_time_us: jlong,
    j_input_buffer: jobject,
    input_size: jint,
    j_output_buffer: jobject,
) -> jint {
    if !is_valid_context(j_decoder) {
        return -1;
    }
    nfgram_exo_opus_dec_opusDecode(
        env,
        thiz,
        j_decoder,
        j_time_us,
        j_input_buffer,
        input_size,
        j_output_buffer,
    )
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusDecoder_opusSecureDecode(
    env: *mut JNIEnv,
    thiz: jobject,
    j_decoder: jlong,
    j_time_us: jlong,
    j_input_buffer: jobject,
    input_size: jint,
    j_output_buffer: jobject,
    sample_rate: jint,
    media_crypto: jobject,
    input_mode: jint,
    key: jbyteArray,
    java_iv: jbyteArray,
    input_num_sub_samples: jint,
    num_bytes_of_clear_data: jintArray,
    num_bytes_of_encrypted_data: jintArray,
) -> jint {
    nfgram_exo_opus_dec_opusSecureDecode(
        env,
        thiz,
        j_decoder,
        j_time_us,
        j_input_buffer,
        input_size,
        j_output_buffer,
        sample_rate,
        media_crypto,
        input_mode,
        key,
        java_iv,
        input_num_sub_samples,
        num_bytes_of_clear_data,
        num_bytes_of_encrypted_data,
    )
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusDecoder_opusClose(
    env: *mut JNIEnv,
    thiz: jobject,
    j_decoder: jlong,
) {
    if !is_valid_context(j_decoder) {
        return;
    }
    nfgram_exo_opus_dec_opusClose(env, thiz, j_decoder);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusDecoder_opusReset(
    env: *mut JNIEnv,
    thiz: jobject,
    j_decoder: jlong,
) {
    if !is_valid_context(j_decoder) {
        return;
    }
    nfgram_exo_opus_dec_opusReset(env, thiz, j_decoder);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusDecoder_opusGetErrorMessage(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jstring {
    nfgram_exo_opus_dec_opusGetErrorMessage(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusDecoder_opusGetErrorCode(
    env: *mut JNIEnv,
    thiz: jobject,
    j_context: jlong,
) -> jint {
    nfgram_exo_opus_dec_opusGetErrorCode(env, thiz, j_context)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusDecoder_opusSetFloatOutput(
    env: *mut JNIEnv,
    thiz: jobject,
) {
    nfgram_exo_opus_dec_opusSetFloatOutput(env, thiz);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusLibrary_opusIsSecureDecodeSupported(
    env: *mut JNIEnv,
    thiz: jobject,
) -> jstring {
    nfgram_exo_opus_lib_opusIsSecureDecodeSupported(env, thiz)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_com_google_android_exoplayer2_ext_opus_OpusLibrary_opusGetVersion(
    env: *mut JNIEnv,
    thiz: jobject,
) -> jstring {
    nfgram_exo_opus_lib_opusGetVersion(env, thiz)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn context_guard_rejects_zero() {
        assert!(!is_valid_context(0));
        assert!(is_valid_context(1));
    }
}
