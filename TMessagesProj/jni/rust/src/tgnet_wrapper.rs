//! Rust replacement & JNI facade for `TMessagesProj/jni/TgNetWrapper.cpp`.
//!
//! Exports `registerNativeTgNetFunctions` (called from `JNI_OnLoad`) and
//! memory-safe `check_utf8` (RFC 3629 UTF-8 validation used by `tgnet`).

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{JNIEnv, JavaVM};
#[cfg(not(test))]
use std::os::raw::c_int;

#[cfg(not(test))]
extern "C" {
    fn nfgram_tgnet_register_native_functions(vm: *mut JavaVM, env: *mut JNIEnv) -> c_int;
}

#[inline]
pub fn validate_utf8_bytes(bytes: &[u8]) -> bool {
    std::str::from_utf8(bytes).is_ok()
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn registerNativeTgNetFunctions(vm: *mut JavaVM, env: *mut JNIEnv) -> c_int {
    if vm.is_null() || env.is_null() {
        return 0;
    }
    nfgram_tgnet_register_native_functions(vm, env)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn check_utf8(data: *const u8, len: usize) -> bool {
    if data.is_null() || len == 0 {
        return true;
    }
    let slice = std::slice::from_raw_parts(data, len);
    validate_utf8_bytes(slice)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn utf8_validation_accepts_valid_and_rejects_surrogates_or_overlong() {
        assert!(validate_utf8_bytes(b"Hello, NfGram!"));
        assert!(validate_utf8_bytes("Привет 🚀".as_bytes()));
        assert!(!validate_utf8_bytes(&[0xC0, 0xAF])); // overlong '/'
        assert!(!validate_utf8_bytes(&[0xED, 0xA0, 0x80])); // UTF-16 high surrogate U+D800
        assert!(!validate_utf8_bytes(&[0xF4, 0x90, 0x80, 0x80])); // > U+10FFFF
    }
}
