//! Rust replacement for `TMessagesProj/jni/audio.c` JNI layer & waveform DSP.
//!
//! Implements all 8 JNI entry points (`MediaController_startRecord`,
//! `resumeRecord`, `writeFrame`, `stopRecord`, `isOpusFile`, `getWaveform2`,
//! `getWaveform`, `FfmpegAudioWaveformLoader_init`) and pure-Rust 5-bit packed
//! waveform compression.

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{
    get_direct_buffer_address, get_short_array_elements, jboolean, jbyte, jbyteArray, jclass,
    jint, jobject, jshortArray, jstring, new_byte_array, release_short_array_elements,
    set_byte_array_region, JNIEnv, JniUtfString,
};
#[cfg(not(test))]
use std::os::raw::{c_char, c_int, c_void};

pub const RESULT_SAMPLES: usize = 100;
pub const BITSTREAM_LENGTH: usize = RESULT_SAMPLES * 5 / 8 + 1; // 63 bytes

#[inline]
fn set_bits_5(bytes: &mut [u8], bit_offset: usize, value: u8) {
    let byte_idx = bit_offset / 8;
    let shift = bit_offset % 8;
    let val = (value as u16) << shift;
    bytes[byte_idx] |= (val & 0xFF) as u8;
    if byte_idx + 1 < bytes.len() {
        bytes[byte_idx + 1] |= ((val >> 8) & 0xFF) as u8;
    }
}

pub fn compress_peaks_to_waveform(samples: &mut [u16; RESULT_SAMPLES]) -> [u8; BITSTREAM_LENGTH] {
    let sum_samples: i64 = samples.iter().map(|&s| s as i64).sum();
    let mut peak = ((sum_samples as f32) * 1.8 / (RESULT_SAMPLES as f32)) as u16;
    if peak < 2500 {
        peak = 2500;
    }
    for s in samples.iter_mut() {
        if *s > peak {
            *s = peak;
        }
    }
    let mut out = [0u8; BITSTREAM_LENGTH];
    for (i, &s) in samples.iter().enumerate() {
        let value = (((s as i32) * 31) / (peak as i32)).min(31).max(0) as u8;
        set_bits_5(&mut out, i * 5, value & 31);
    }
    out
}

pub fn build_waveform_from_pcm(pcm: &[i16]) -> [u8; BITSTREAM_LENGTH] {
    let mut samples = [0u16; RESULT_SAMPLES];
    let sample_rate = (pcm.len() / RESULT_SAMPLES).max(1);
    let mut sample_index = 0usize;
    let mut peak_sample = 0u16;
    let mut index = 0usize;

    for &s in pcm {
        let abs_s = s.unsigned_abs();
        if abs_s > peak_sample {
            peak_sample = abs_s;
        }
        if sample_index % sample_rate == 0 {
            if index < RESULT_SAMPLES {
                samples[index] = peak_sample;
                index += 1;
            }
            peak_sample = 0;
        }
        sample_index += 1;
    }
    compress_peaks_to_waveform(&mut samples)
}

#[cfg(not(test))]
extern "C" {
    fn initRecorder(path: *const c_char, sample_rate: i32) -> i32;
    fn resumeRecorder(path: *const c_char, sample_rate: i32) -> i32;
    fn writeFrame(frame: *mut u8, len: u32) -> i32;
    fn nfgram_audio_stop_record(allow_resuming: bool);
    fn nfgram_ffmpeg_waveform_init(env: *mut JNIEnv, obj: jobject, path: *const c_char, count: i32);

    fn op_test_file(path: *const c_char, error: *mut c_int) -> *mut c_void;
    fn op_test_open(of: *mut c_void) -> c_int;
    fn op_open_file(path: *const c_char, error: *mut c_int) -> *mut c_void;
    fn op_pcm_total(of: *mut c_void, li: c_int) -> i64;
    fn op_read(of: *mut c_void, pcm: *mut i16, buf_size: c_int, li: *mut c_int) -> c_int;
    fn op_free(of: *mut c_void);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MediaController_startRecord(
    env: *mut JNIEnv,
    _class: jclass,
    path: jstring,
    sample_rate: jint,
) -> jint {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    initRecorder(path_str.as_ptr(), sample_rate)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MediaController_resumeRecord(
    env: *mut JNIEnv,
    _class: jclass,
    path: jstring,
    sample_rate: jint,
) -> jint {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    resumeRecorder(path_str.as_ptr(), sample_rate)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MediaController_writeFrame(
    env: *mut JNIEnv,
    _class: jclass,
    frame: jobject,
    len: jint,
) -> jint {
    let frame_bytes = get_direct_buffer_address(env, frame) as *mut u8;
    writeFrame(frame_bytes, len as u32)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MediaController_stopRecord(
    _env: *mut JNIEnv,
    _class: jclass,
    allow_resuming: jboolean,
) {
    nfgram_audio_stop_record(allow_resuming != 0);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MediaController_isOpusFile(
    env: *mut JNIEnv,
    _class: jclass,
    path: jstring,
) -> jint {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    let mut error: c_int = 0;
    let file = op_test_file(path_str.as_ptr(), &mut error);
    if file.is_null() {
        return 0;
    }
    let err = op_test_open(file);
    op_free(file);
    if err == 0 {
        1
    } else {
        0
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MediaController_getWaveform2(
    env: *mut JNIEnv,
    _class: jclass,
    array: jshortArray,
    length: jint,
) -> jbyteArray {
    let sample_buffer = get_short_array_elements(env, array);
    if sample_buffer.is_null() || length <= 0 {
        if !sample_buffer.is_null() {
            release_short_array_elements(env, array, sample_buffer, 0);
        }
        return std::ptr::null_mut();
    }
    let pcm = std::slice::from_raw_parts(sample_buffer, length as usize);
    let packed = build_waveform_from_pcm(pcm);
    release_short_array_elements(env, array, sample_buffer, 0);

    let result = new_byte_array(env, BITSTREAM_LENGTH as i32);
    if !result.is_null() {
        set_byte_array_region(
            env,
            result,
            0,
            BITSTREAM_LENGTH as i32,
            packed.as_ptr() as *const jbyte,
        );
    }
    result
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MediaController_getWaveform(
    env: *mut JNIEnv,
    _class: jclass,
    path: jstring,
) -> jbyteArray {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return std::ptr::null_mut();
    };
    let mut error: c_int = 0;
    let opus_file = op_open_file(path_str.as_ptr(), &mut error);
    if opus_file.is_null() || error != 0 {
        return std::ptr::null_mut();
    }

    let total_samples = op_pcm_total(opus_file, -1);
    let sample_rate = ((total_samples / (RESULT_SAMPLES as i64)).max(1)) as usize;
    let mut samples = [0u16; RESULT_SAMPLES];
    let mut buf = vec![0i16; 64 * 1024];
    let mut sample_index = 0usize;
    let mut peak_sample = 0u16;
    let mut index = 0usize;

    loop {
        let read_samples = op_read(opus_file, buf.as_mut_ptr(), buf.len() as c_int, std::ptr::null_mut());
        if read_samples <= 0 {
            break;
        }
        for &s in &buf[..(read_samples as usize)] {
            let abs_s = s.unsigned_abs();
            if abs_s > peak_sample {
                peak_sample = abs_s;
            }
            if sample_index % sample_rate == 0 {
                if index < RESULT_SAMPLES {
                    samples[index] = peak_sample;
                    index += 1;
                }
                peak_sample = 0;
            }
            sample_index += 1;
        }
    }
    op_free(opus_file);

    let packed = compress_peaks_to_waveform(&mut samples);
    let result = new_byte_array(env, BITSTREAM_LENGTH as i32);
    if !result.is_null() {
        set_byte_array_region(
            env,
            result,
            0,
            BITSTREAM_LENGTH as i32,
            packed.as_ptr() as *const jbyte,
        );
    }
    result
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Stories_recorder_FfmpegAudioWaveformLoader_init(
    env: *mut JNIEnv,
    obj: jobject,
    path_jstr: jstring,
    count: jint,
) {
    let Some(path_str) = JniUtfString::from_raw(env, path_jstr) else {
        return;
    };
    nfgram_ffmpeg_waveform_init(env, obj, path_str.as_ptr(), count);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn waveform_packs_5bit_samples_into_63_bytes() {
        let pcm = vec![15_000i16; 1000];
        let packed = build_waveform_from_pcm(&pcm);
        assert_eq!(packed.len(), 63);
        assert!(packed.iter().any(|&b| b != 0));
    }

    #[test]
    fn silent_pcm_produces_zero_waveform() {
        let pcm = vec![0i16; 500];
        let packed = build_waveform_from_pcm(&pcm);
        assert!(packed.iter().all(|&b| b == 0));
    }
}
