//! Rust replacement for `TMessagesProj/jni/utilities.cpp`.
//!
//! Preserves 100% of original behavior including Breakpad minidump setup,
//! and fixes the `std::string("/proc/self/fd/") + int` bug in `readlinkFd`
//! by formatting the integer file descriptor properly.

use crate::jni_abi::{jclass, jint, jstring, new_string_utf_str, JNIEnv, JniUtfString};
#[cfg(unix)]
use std::os::raw::c_char;

#[cfg(unix)]
extern "C" {
    fn nfgram_setup_breakpad_handler(dump_path: *const c_char);
}

#[cfg(unix)]
fn read_symlink_cstr(path: &std::ffi::CStr) -> Option<String> {
    use std::ffi::OsStr;
    use std::os::unix::ffi::OsStrExt;
    let path_ref = std::path::Path::new(OsStr::from_bytes(path.to_bytes()));
    let target = std::fs::read_link(path_ref).ok()?;
    Some(target.to_string_lossy().into_owned())
}

#[cfg(not(unix))]
fn read_symlink_cstr(_path: &std::ffi::CStr) -> Option<String> {
    None
}

#[inline]
fn format_proc_fd_path(fd: jint) -> String {
    format!("/proc/self/fd/{}", fd)
}

#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_readlink(
    env: *mut JNIEnv,
    _clazz: jclass,
    path: jstring,
) -> jstring {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return std::ptr::null_mut();
    };
    match read_symlink_cstr(path_str.as_c_str()) {
        Some(target) => new_string_utf_str(env, &target),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_readlinkFd(
    env: *mut JNIEnv,
    _clazz: jclass,
    fd: jint,
) -> jstring {
    let fd_path = format_proc_fd_path(fd);
    let Ok(c_path) = std::ffi::CString::new(fd_path) else {
        return std::ptr::null_mut();
    };
    match read_symlink_cstr(&c_path) {
        Some(target) => new_string_utf_str(env, &target),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_setupNativeCrashesListener(
    env: *mut JNIEnv,
    _clazz: jclass,
    path: jstring,
) {
    let Some(dump_path) = JniUtfString::from_raw(env, path) else {
        return;
    };
    #[cfg(unix)]
    {
        nfgram_setup_breakpad_handler(dump_path.as_ptr());
    }
    #[cfg(not(unix))]
    {
        let _ = dump_path;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn proc_fd_path_formats_decimal_fd() {
        assert_eq!(format_proc_fd_path(42), "/proc/self/fd/42");
        assert_eq!(format_proc_fd_path(0), "/proc/self/fd/0");
    }
}
