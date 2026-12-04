//! Rust replacement for `TMessagesProj/jni/jni.c`.
//!
//! Implements `JNI_OnLoad`/`JNI_OnUnload`, BoringSSL AES-IGE/CTR/CBC & PBKDF2
//! JNI entry points, and directory size/cleanup/atime utilities.

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{
    get_array_length, get_byte_array_elements, get_direct_buffer_address, jboolean, jbyteArray,
    jclass, jint, jlong, jobject, jstring, release_byte_array_elements, JNIEnv, JniUtfString,
    JavaVM, JNI_ABORT, JNI_OK, JNI_TRUE, JNI_VERSION_1_6,
};
#[cfg(not(test))]
use std::os::raw::{c_char, c_int, c_uint, c_void};
use std::path::Path;
use std::time::UNIX_EPOCH;

pub const LISTDIR_DOCTYPE_ALL: i32 = 0;
pub const LISTDIR_DOCTYPE_OTHER_THAN_MUSIC: i32 = 1;
pub const LISTDIR_DOCTYPE_MUSIC: i32 = 2;
pub const LISTDIR_DOCTYPE2_EMOJI: i32 = 3;
pub const LISTDIR_DOCTYPE2_TEMP: i32 = 4;
pub const LISTDIR_DOCTYPE2_OTHER: i32 = 5;

const AES_ENCRYPT: i32 = 1;
const AES_DECRYPT: i32 = 0;

#[repr(C, align(8))]
struct AesKeyBuf([u64; 64]);

#[cfg(not(test))]
extern "C" {
    fn registerNativeTgNetFunctions(vm: *mut JavaVM, env: *mut JNIEnv) -> c_int;
    fn videoOnJNILoad(vm: *mut JavaVM, env: *mut JNIEnv) -> c_int;
    fn imageOnJNILoad(vm: *mut JavaVM, env: *mut JNIEnv) -> c_int;
    fn tgvoipOnJNILoad(vm: *mut JavaVM, env: *mut JNIEnv) -> c_int;

    fn AES_set_encrypt_key(user_key: *const u8, bits: c_int, key: *mut AesKeyBuf) -> c_int;
    fn AES_set_decrypt_key(user_key: *const u8, bits: c_int, key: *mut AesKeyBuf) -> c_int;
    fn AES_ige_encrypt(
        in_buf: *const u8,
        out_buf: *mut u8,
        length: usize,
        key: *const AesKeyBuf,
        ivec: *mut u8,
        enc: c_int,
    );
    fn AES_encrypt(in_block: *const u8, out_block: *mut u8, key: *const AesKeyBuf);
    fn AES_ctr128_encrypt(
        in_buf: *const u8,
        out_buf: *mut u8,
        length: usize,
        key: *const AesKeyBuf,
        ivec: *mut u8,
        ecount_buf: *mut u8,
        num: *mut c_uint,
    );
    fn AES_cbc_encrypt(
        in_buf: *const u8,
        out_buf: *mut u8,
        length: usize,
        key: *const AesKeyBuf,
        ivec: *mut u8,
        enc: c_int,
    );

    fn EVP_sha512() -> *const c_void;
    fn PKCS5_PBKDF2_HMAC(
        pass: *const c_char,
        passlen: c_int,
        salt: *const u8,
        saltlen: c_int,
        iter: c_int,
        digest: *const c_void,
        keylen: c_int,
        out: *mut u8,
    ) -> c_int;

    fn srand(seed: c_uint);
    fn time(tloc: *mut c_void) -> i64;
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn JNI_OnLoad(vm: *mut JavaVM, _reserved: *mut c_void) -> jint {
    let mut env_raw: *mut c_void = std::ptr::null_mut();
    srand(time(std::ptr::null_mut()) as c_uint);

    let Some(get_env) = (*(*vm)).GetEnv else {
        return -1;
    };
    if get_env(vm, &mut env_raw, JNI_VERSION_1_6) != JNI_OK {
        return -1;
    }
    let env = env_raw as *mut JNIEnv;

    if imageOnJNILoad(vm, env) != JNI_TRUE as c_int {
        return -1;
    }
    if videoOnJNILoad(vm, env) != JNI_TRUE as c_int {
        return -1;
    }
    if registerNativeTgNetFunctions(vm, env) != JNI_TRUE as c_int {
        return -1;
    }
    tgvoipOnJNILoad(vm, env);

    JNI_VERSION_1_6
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn JNI_OnUnload(_vm: *mut JavaVM, _reserved: *mut c_void) {}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_aesIgeEncryption(
    env: *mut JNIEnv,
    _class: jclass,
    buffer: jobject,
    key: jbyteArray,
    iv: jbyteArray,
    encrypt: jboolean,
    offset: jint,
    length: jint,
) {
    let what = (get_direct_buffer_address(env, buffer) as *mut u8).offset(offset as isize);
    let key_buff = get_byte_array_elements(env, key) as *mut u8;
    let iv_buff = get_byte_array_elements(env, iv) as *mut u8;

    let mut akey = AesKeyBuf([0u64; 64]);
    if encrypt == 0 {
        AES_set_decrypt_key(key_buff, 32 * 8, &mut akey);
        AES_ige_encrypt(what, what, length as usize, &akey, iv_buff, AES_DECRYPT);
    } else {
        AES_set_encrypt_key(key_buff, 32 * 8, &mut akey);
        AES_ige_encrypt(what, what, length as usize, &akey, iv_buff, AES_ENCRYPT);
    }

    release_byte_array_elements(env, key, key_buff as *mut i8, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_buff as *mut i8, 0);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_aesIgeEncryptionByteArray(
    env: *mut JNIEnv,
    _class: jclass,
    buffer: jbyteArray,
    key: jbyteArray,
    iv: jbyteArray,
    encrypt: jboolean,
    _offset: jint,
    length: jint,
) {
    let buffer_buff = get_byte_array_elements(env, buffer) as *mut u8;
    let key_buff = get_byte_array_elements(env, key) as *mut u8;
    let iv_buff = get_byte_array_elements(env, iv) as *mut u8;

    let mut akey = AesKeyBuf([0u64; 64]);
    if encrypt == 0 {
        AES_set_decrypt_key(key_buff, 32 * 8, &mut akey);
        AES_ige_encrypt(
            buffer_buff,
            buffer_buff,
            length as usize,
            &akey,
            iv_buff,
            AES_DECRYPT,
        );
    } else {
        AES_set_encrypt_key(key_buff, 32 * 8, &mut akey);
        AES_ige_encrypt(
            buffer_buff,
            buffer_buff,
            length as usize,
            &akey,
            iv_buff,
            AES_ENCRYPT,
        );
    }

    release_byte_array_elements(env, key, key_buff as *mut i8, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_buff as *mut i8, 0);
    release_byte_array_elements(env, buffer, buffer_buff as *mut i8, 0);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_pbkdf2(
    env: *mut JNIEnv,
    _class: jclass,
    password: jbyteArray,
    salt: jbyteArray,
    dst: jbyteArray,
    iterations: jint,
) -> jint {
    let password_buff = get_byte_array_elements(env, password);
    let password_len = get_array_length(env, password);
    let salt_buff = get_byte_array_elements(env, salt) as *mut u8;
    let salt_len = get_array_length(env, salt);
    let dst_buff = get_byte_array_elements(env, dst) as *mut u8;
    let dst_len = get_array_length(env, dst);

    let result = PKCS5_PBKDF2_HMAC(
        password_buff as *const c_char,
        password_len,
        salt_buff,
        salt_len,
        iterations,
        EVP_sha512(),
        dst_len,
        dst_buff,
    );

    release_byte_array_elements(env, password, password_buff, JNI_ABORT);
    release_byte_array_elements(env, salt, salt_buff as *mut i8, JNI_ABORT);
    release_byte_array_elements(env, dst, dst_buff as *mut i8, 0);
    result
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_aesCtrDecryption(
    env: *mut JNIEnv,
    _class: jclass,
    buffer: jobject,
    key: jbyteArray,
    iv: jbyteArray,
    offset: jint,
    length: jint,
) {
    let what = (get_direct_buffer_address(env, buffer) as *mut u8).offset(offset as isize);
    let key_buff = get_byte_array_elements(env, key) as *mut u8;
    let iv_buff = get_byte_array_elements(env, iv) as *mut u8;

    let mut akey = AesKeyBuf([0u64; 64]);
    let mut num: c_uint = 0;
    let mut count = [0u8; 16];
    AES_set_encrypt_key(key_buff, 32 * 8, &mut akey);
    AES_ctr128_encrypt(
        what,
        what,
        length as usize,
        &akey,
        iv_buff,
        count.as_mut_ptr(),
        &mut num,
    );

    release_byte_array_elements(env, key, key_buff as *mut i8, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_buff as *mut i8, JNI_ABORT);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_aesCtrDecryptionByteArray(
    env: *mut JNIEnv,
    _class: jclass,
    buffer: jbyteArray,
    key: jbyteArray,
    iv: jbyteArray,
    offset: jint,
    length: jlong,
    file_offset: jint,
) {
    let buffer_buff = get_byte_array_elements(env, buffer) as *mut u8;
    let key_buff = get_byte_array_elements(env, key) as *mut u8;
    let iv_buff = get_byte_array_elements(env, iv) as *mut u8;

    let mut akey = AesKeyBuf([0u64; 64]);
    let mut count = [0u8; 16];
    AES_set_encrypt_key(key_buff, 32 * 8, &mut akey);
    let mut num = (file_offset % 16) as c_uint;

    let o1 = file_offset / 16;
    *iv_buff.add(15) = (o1 & 0xff) as u8;
    *iv_buff.add(14) = ((o1 >> 8) & 0xff) as u8;
    *iv_buff.add(13) = ((o1 >> 16) & 0xff) as u8;
    *iv_buff.add(12) = ((o1 >> 24) & 0xff) as u8;
    AES_encrypt(iv_buff, count.as_mut_ptr(), &akey);

    let o2 = (file_offset + 15) / 16;
    *iv_buff.add(15) = (o2 & 0xff) as u8;
    *iv_buff.add(14) = ((o2 >> 8) & 0xff) as u8;
    *iv_buff.add(13) = ((o2 >> 16) & 0xff) as u8;
    *iv_buff.add(12) = ((o2 >> 24) & 0xff) as u8;

    let data_ptr = buffer_buff.offset(offset as isize);
    AES_ctr128_encrypt(
        data_ptr,
        data_ptr,
        length as usize,
        &akey,
        iv_buff,
        count.as_mut_ptr(),
        &mut num,
    );

    release_byte_array_elements(env, key, key_buff as *mut i8, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_buff as *mut i8, JNI_ABORT);
    release_byte_array_elements(env, buffer, buffer_buff as *mut i8, 0);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_aesCbcEncryptionByteArray(
    env: *mut JNIEnv,
    _class: jclass,
    buffer: jbyteArray,
    key: jbyteArray,
    iv: jbyteArray,
    _offset: jint,
    length: jint,
    file_offset: jint,
    encrypt: jint,
) {
    let buffer_buff = get_byte_array_elements(env, buffer) as *mut u8;
    let key_buff = get_byte_array_elements(env, key) as *mut u8;
    let iv_buff = get_byte_array_elements(env, iv) as *mut u8;

    let mut akey = AesKeyBuf([0u64; 64]);
    if encrypt != 0 {
        AES_set_encrypt_key(key_buff, 32 * 8, &mut akey);
    } else {
        AES_set_decrypt_key(key_buff, 32 * 8, &mut akey);
        if file_offset != 0 {
            let o = (file_offset + 15) / 16;
            *iv_buff.add(15) = (o & 0xff) as u8;
            *iv_buff.add(14) = ((o >> 8) & 0xff) as u8;
            *iv_buff.add(13) = ((o >> 16) & 0xff) as u8;
            *iv_buff.add(12) = ((o >> 24) & 0xff) as u8;
        }
    }

    AES_cbc_encrypt(
        buffer_buff,
        buffer_buff,
        length as usize,
        &akey,
        iv_buff,
        encrypt,
    );

    release_byte_array_elements(env, buffer, buffer_buff as *mut i8, 0);
    release_byte_array_elements(env, key, key_buff as *mut i8, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_buff as *mut i8, JNI_ABORT);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_aesCbcEncryption(
    env: *mut JNIEnv,
    _class: jclass,
    buffer: jobject,
    key: jbyteArray,
    iv: jbyteArray,
    offset: jint,
    length: jint,
    encrypt: jint,
) {
    let buffer_buff = (get_direct_buffer_address(env, buffer) as *mut u8).offset(offset as isize);
    let key_buff = get_byte_array_elements(env, key) as *mut u8;
    let iv_buff = get_byte_array_elements(env, iv) as *mut u8;

    let mut akey = AesKeyBuf([0u64; 64]);
    if encrypt != 0 {
        AES_set_encrypt_key(key_buff, 32 * 8, &mut akey);
    } else {
        AES_set_decrypt_key(key_buff, 32 * 8, &mut akey);
    }

    let ptr = buffer_buff.offset(offset as isize);
    AES_cbc_encrypt(ptr, ptr, length as usize, &akey, iv_buff, encrypt);

    release_byte_array_elements(env, key, key_buff as *mut i8, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_buff as *mut i8, JNI_ABORT);
}

fn should_skip_by_doctype(name: &str, doc_type: i32) -> bool {
    if doc_type <= 0 || name.len() <= 4 {
        return false;
    }
    let lower = name.to_ascii_lowercase();
    let is_music = lower.ends_with(".mp3") || lower.ends_with(".m4a");
    let is_emoji = lower.ends_with(".tgs") || (name.len() > 5 && lower.ends_with(".webm"));
    let is_temp = lower.ends_with(".tmp")
        || (name.len() > 5 && lower.ends_with(".temp"))
        || (name.len() > 8 && lower.ends_with(".preload"));

    (is_music && doc_type == LISTDIR_DOCTYPE_OTHER_THAN_MUSIC)
        || (!is_music && doc_type == LISTDIR_DOCTYPE_MUSIC)
        || (is_emoji && doc_type == LISTDIR_DOCTYPE2_OTHER)
        || (!is_emoji && doc_type == LISTDIR_DOCTYPE2_EMOJI)
        || (is_temp && doc_type == LISTDIR_DOCTYPE2_OTHER)
        || (!is_temp && doc_type == LISTDIR_DOCTYPE2_TEMP)
}

pub fn listdir_rust(dir_path: &Path, mode: i32, doc_type: i32, time_sec: i64, subdirs: bool) -> i64 {
    let mut value: i64 = 0;
    let Ok(entries) = std::fs::read_dir(dir_path) else {
        return 0;
    };
    for entry in entries.flatten() {
        let file_name = entry.file_name();
        let name = file_name.to_string_lossy();
        if name.starts_with('.') {
            continue;
        }
        if should_skip_by_doctype(&name, doc_type) {
            continue;
        }
        let path = entry.path();
        let Ok(ft) = entry.file_type() else {
            continue;
        };
        if ft.is_dir() {
            if subdirs {
                value += listdir_rust(&path, mode, doc_type, time_sec, subdirs);
            }
        } else if let Ok(meta) = std::fs::metadata(&path) {
            if mode == 0 {
                value += meta.len() as i64;
            } else if mode == 1 {
                let atime = meta
                    .accessed()
                    .ok()
                    .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                    .map(|d| d.as_secs() as i64)
                    .unwrap_or(0);
                let mtime = meta
                    .modified()
                    .ok()
                    .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                    .map(|d| d.as_secs() as i64)
                    .unwrap_or(0);
                let check_time = if atime != 0 { atime } else { mtime };
                if check_time < time_sec {
                    let _ = std::fs::remove_file(&path);
                }
            }
        }
    }
    value
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_getDirSize(
    env: *mut JNIEnv,
    _class: jclass,
    path: jstring,
    doc_type: jint,
    subdirs: jboolean,
) -> jlong {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    let p = path_str.as_c_str().to_string_lossy();
    listdir_rust(Path::new(p.as_ref()), 0, doc_type, 0, subdirs != 0)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_getLastUsageFileTime(
    env: *mut JNIEnv,
    _class: jclass,
    path: jstring,
) -> jlong {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    let p = path_str.as_c_str().to_string_lossy();
    let Ok(meta) = std::fs::metadata(p.as_ref()) else {
        return 0;
    };
    let atime = meta
        .accessed()
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0);
    if atime > 316_000_000 {
        atime
    } else {
        meta.modified()
            .ok()
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_secs() as i64)
            .unwrap_or(0)
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_clearDir(
    env: *mut JNIEnv,
    _class: jclass,
    path: jstring,
    doc_type: jint,
    time_sec: jlong,
    subdirs: jboolean,
) {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return;
    };
    let p = path_str.as_c_str().to_string_lossy();
    listdir_rust(Path::new(p.as_ref()), 1, doc_type, time_sec, subdirs != 0);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn doctype_filtering_matches_c_rules() {
        assert!(should_skip_by_doctype("song.mp3", LISTDIR_DOCTYPE_OTHER_THAN_MUSIC));
        assert!(!should_skip_by_doctype("song.mp3", LISTDIR_DOCTYPE_MUSIC));
        assert!(should_skip_by_doctype("photo.jpg", LISTDIR_DOCTYPE_MUSIC));
        assert!(!should_skip_by_doctype("anim.tgs", LISTDIR_DOCTYPE2_EMOJI));
        assert!(should_skip_by_doctype("anim.webm", LISTDIR_DOCTYPE2_OTHER));
        assert!(!should_skip_by_doctype("part.preload", LISTDIR_DOCTYPE2_TEMP));
    }

    #[test]
    fn listdir_computes_size_and_respects_dotfiles() {
        let dir = std::env::temp_dir().join("nfgram_jni_entry_test");
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        std::fs::write(dir.join("a.bin"), b"12345").unwrap();
        std::fs::write(dir.join(".hidden"), b"123456789").unwrap();
        let sz = listdir_rust(&dir, 0, LISTDIR_DOCTYPE_ALL, 0, true);
        assert_eq!(sz, 5);
        let _ = std::fs::remove_dir_all(&dir);
    }
}
