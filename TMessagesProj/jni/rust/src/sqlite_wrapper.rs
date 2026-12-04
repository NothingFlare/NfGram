//! Rust replacement for `TMessagesProj/jni/SqliteWrapper.cpp`.
//!
//! Implements all 23 JNI entry points for `SQLitePreparedStatement`,
//! `SQLiteDatabase`, and `SQLiteCursor` with identical error handling and
//! `org/telegram/SQLite/SQLiteException` throwing semantics.

#![allow(dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{
    find_class, get_direct_buffer_address, jbyte, jbyteArray, jdouble, jint, jlong, jobject,
    jstring, new_byte_array, new_string_utf, set_byte_array_region, throw_new, JNIEnv,
    JniUtfString,
};
#[cfg(not(test))]
use std::ffi::CStr;
#[cfg(not(test))]
use std::os::raw::{c_char, c_double, c_void};
use std::os::raw::c_int;

const SQLITE_OK: c_int = 0;
const SQLITE_BUSY: c_int = 5;
const SQLITE_ROW: c_int = 100;
const SQLITE_DONE: c_int = 101;
const SQLITE_NULL: c_int = 5;

const SQLITE_STATIC: usize = 0;
const SQLITE_TRANSIENT: usize = usize::MAX; // (void(*)(void*))-1

#[repr(C)]
pub struct sqlite3 {
    _private: [u8; 0],
}

#[repr(C)]
pub struct sqlite3_stmt {
    _private: [u8; 0],
}

#[cfg(not(test))]
extern "C" {
    static mut sqlite3_temp_directory: *mut c_char;

    fn sqlite3_errmsg(db: *mut sqlite3) -> *const c_char;
    fn sqlite3_db_handle(stmt: *mut sqlite3_stmt) -> *mut sqlite3;
    fn sqlite3_step(stmt: *mut sqlite3_stmt) -> c_int;
    fn sqlite3_prepare_v2(
        db: *mut sqlite3,
        z_sql: *const c_char,
        n_byte: c_int,
        pp_stmt: *mut *mut sqlite3_stmt,
        pz_tail: *mut *const c_char,
    ) -> c_int;
    fn sqlite3_reset(stmt: *mut sqlite3_stmt) -> c_int;
    fn sqlite3_finalize(stmt: *mut sqlite3_stmt) -> c_int;

    fn sqlite3_bind_blob(
        stmt: *mut sqlite3_stmt,
        idx: c_int,
        val: *const c_void,
        n: c_int,
        destructor: usize,
    ) -> c_int;
    fn sqlite3_bind_text(
        stmt: *mut sqlite3_stmt,
        idx: c_int,
        val: *const c_char,
        n: c_int,
        destructor: usize,
    ) -> c_int;
    fn sqlite3_bind_int(stmt: *mut sqlite3_stmt, idx: c_int, val: c_int) -> c_int;
    fn sqlite3_bind_int64(stmt: *mut sqlite3_stmt, idx: c_int, val: i64) -> c_int;
    fn sqlite3_bind_double(stmt: *mut sqlite3_stmt, idx: c_int, val: c_double) -> c_int;
    fn sqlite3_bind_null(stmt: *mut sqlite3_stmt, idx: c_int) -> c_int;

    fn sqlite3_open(filename: *const c_char, pp_db: *mut *mut sqlite3) -> c_int;
    fn sqlite3_close(db: *mut sqlite3) -> c_int;
    fn sqlite3_exec(
        db: *mut sqlite3,
        sql: *const c_char,
        callback: *const c_void,
        arg: *const c_void,
        errmsg: *mut *mut c_char,
    ) -> c_int;
    fn sqlite3_free(ptr: *mut c_void);
    fn sqlite3_mprintf(fmt: *const c_char, ...) -> *mut c_char;

    fn sqlite3_column_count(stmt: *mut sqlite3_stmt) -> c_int;
    fn sqlite3_column_type(stmt: *mut sqlite3_stmt, i_col: c_int) -> c_int;
    fn sqlite3_column_int(stmt: *mut sqlite3_stmt, i_col: c_int) -> c_int;
    fn sqlite3_column_int64(stmt: *mut sqlite3_stmt, i_col: c_int) -> i64;
    fn sqlite3_column_double(stmt: *mut sqlite3_stmt, i_col: c_int) -> c_double;
    fn sqlite3_column_text(stmt: *mut sqlite3_stmt, i_col: c_int) -> *const u8;
    fn sqlite3_column_blob(stmt: *mut sqlite3_stmt, i_col: c_int) -> *const c_void;
    fn sqlite3_column_bytes(stmt: *mut sqlite3_stmt, i_col: c_int) -> c_int;

    fn nfgram_alloc_native_byte_buffer(length: u32, out_bytes: *mut *mut u8) -> jlong;
}

#[cfg(not(test))]
unsafe fn throw_sqlite3_exception(env: *mut JNIEnv, handle: *mut sqlite3, _errcode: c_int) {
    let errmsg = sqlite3_errmsg(handle);
    let cls_name = CStr::from_bytes_with_nul_unchecked(b"org/telegram/SQLite/SQLiteException\0");
    let ex_class = find_class(env, cls_name);
    throw_new(env, ex_class, errmsg);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_step(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
) -> jint {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let errcode = sqlite3_step(handle);
    match errcode {
        SQLITE_ROW => 0,
        SQLITE_DONE => 1,
        SQLITE_BUSY => -1,
        _ => {
            throw_sqlite3_exception(env, sqlite3_db_handle(handle), errcode);
            0
        }
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_prepare(
    env: *mut JNIEnv,
    _object: jobject,
    sqlite_handle: jlong,
    sql: jstring,
) -> jlong {
    let handle = sqlite_handle as isize as *mut sqlite3;
    let sql_str = JniUtfString::from_raw(env, sql);
    let sql_ptr = sql_str.as_ref().map_or(std::ptr::null(), |s| s.as_ptr());

    let mut stmt_handle: *mut sqlite3_stmt = std::ptr::null_mut();
    let errcode = sqlite3_prepare_v2(handle, sql_ptr, -1, &mut stmt_handle, std::ptr::null_mut());
    if errcode != SQLITE_OK {
        throw_sqlite3_exception(env, handle, errcode);
    }
    stmt_handle as isize as jlong
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_reset(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
) {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let errcode = sqlite3_reset(handle);
    if errcode != SQLITE_OK {
        throw_sqlite3_exception(env, sqlite3_db_handle(handle), errcode);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_finalize(
    _env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
) {
    sqlite3_finalize(statement_handle as isize as *mut sqlite3_stmt);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_bindByteBuffer(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    index: jint,
    value: jobject,
    length: jint,
) {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let buf = get_direct_buffer_address(env, value);
    let errcode = sqlite3_bind_blob(handle, index, buf, length, SQLITE_STATIC);
    if errcode != SQLITE_OK {
        throw_sqlite3_exception(env, sqlite3_db_handle(handle), errcode);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_bindString(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    index: jint,
    value: jstring,
) {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let value_str = JniUtfString::from_raw(env, value);
    let value_ptr = value_str.as_ref().map_or(std::ptr::null(), |s| s.as_ptr());

    let errcode = sqlite3_bind_text(handle, index, value_ptr, -1, SQLITE_TRANSIENT);
    if errcode != SQLITE_OK {
        throw_sqlite3_exception(env, sqlite3_db_handle(handle), errcode);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_bindInt(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    index: jint,
    value: jint,
) {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let errcode = sqlite3_bind_int(handle, index, value);
    if errcode != SQLITE_OK {
        throw_sqlite3_exception(env, sqlite3_db_handle(handle), errcode);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_bindLong(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    index: jint,
    value: jlong,
) {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let errcode = sqlite3_bind_int64(handle, index, value);
    if errcode != SQLITE_OK {
        throw_sqlite3_exception(env, sqlite3_db_handle(handle), errcode);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_bindDouble(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    index: jint,
    value: jdouble,
) {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let errcode = sqlite3_bind_double(handle, index, value);
    if errcode != SQLITE_OK {
        throw_sqlite3_exception(env, sqlite3_db_handle(handle), errcode);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLitePreparedStatement_bindNull(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    index: jint,
) {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let errcode = sqlite3_bind_null(handle, index);
    if errcode != SQLITE_OK {
        throw_sqlite3_exception(env, sqlite3_db_handle(handle), errcode);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteDatabase_closedb(
    env: *mut JNIEnv,
    _object: jobject,
    sqlite_handle: jlong,
) {
    let handle = sqlite_handle as isize as *mut sqlite3;
    let err = sqlite3_close(handle);
    if err != SQLITE_OK {
        throw_sqlite3_exception(env, handle, err);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteDatabase_beginTransaction(
    _env: *mut JNIEnv,
    _object: jobject,
    sqlite_handle: jlong,
) {
    let handle = sqlite_handle as isize as *mut sqlite3;
    let sql = CStr::from_bytes_with_nul_unchecked(b"BEGIN\0");
    sqlite3_exec(
        handle,
        sql.as_ptr(),
        std::ptr::null(),
        std::ptr::null(),
        std::ptr::null_mut(),
    );
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteDatabase_commitTransaction(
    _env: *mut JNIEnv,
    _object: jobject,
    sqlite_handle: jlong,
) {
    let handle = sqlite_handle as isize as *mut sqlite3;
    let sql = CStr::from_bytes_with_nul_unchecked(b"COMMIT\0");
    sqlite3_exec(
        handle,
        sql.as_ptr(),
        std::ptr::null(),
        std::ptr::null(),
        std::ptr::null_mut(),
    );
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteDatabase_opendb(
    env: *mut JNIEnv,
    _object: jobject,
    file_name: jstring,
    temp_dir: jstring,
) -> jlong {
    let file_name_str = JniUtfString::from_raw(env, file_name);
    let temp_dir_str = JniUtfString::from_raw(env, temp_dir);

    if let Some(ref td) = temp_dir_str {
        if !sqlite3_temp_directory.is_null() {
            let cur = CStr::from_ptr(sqlite3_temp_directory);
            if cur != td.as_c_str() {
                sqlite3_free(sqlite3_temp_directory as *mut c_void);
                sqlite3_temp_directory = std::ptr::null_mut();
            }
        }
        if sqlite3_temp_directory.is_null() {
            let fmt = CStr::from_bytes_with_nul_unchecked(b"%s\0");
            sqlite3_temp_directory = sqlite3_mprintf(fmt.as_ptr(), td.as_ptr());
        }
    }

    let fn_ptr = file_name_str
        .as_ref()
        .map_or(std::ptr::null(), |s| s.as_ptr());
    let mut handle: *mut sqlite3 = std::ptr::null_mut();
    let err = sqlite3_open(fn_ptr, &mut handle);
    if err != SQLITE_OK {
        throw_sqlite3_exception(env, handle, err);
    }
    handle as isize as jlong
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnCount(
    _env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
) -> jint {
    sqlite3_column_count(statement_handle as isize as *mut sqlite3_stmt)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnType(
    _env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    column_index: jint,
) -> jint {
    sqlite3_column_type(statement_handle as isize as *mut sqlite3_stmt, column_index)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnIsNull(
    _env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    column_index: jint,
) -> jint {
    let val_type = sqlite3_column_type(statement_handle as isize as *mut sqlite3_stmt, column_index);
    if val_type == SQLITE_NULL {
        1
    } else {
        0
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnIntValue(
    _env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    column_index: jint,
) -> jint {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    if sqlite3_column_type(handle, column_index) == SQLITE_NULL {
        return 0;
    }
    sqlite3_column_int(handle, column_index)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnLongValue(
    _env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    column_index: jint,
) -> jlong {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    if sqlite3_column_type(handle, column_index) == SQLITE_NULL {
        return 0;
    }
    sqlite3_column_int64(handle, column_index)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnDoubleValue(
    _env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    column_index: jint,
) -> jdouble {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    if sqlite3_column_type(handle, column_index) == SQLITE_NULL {
        return 0.0;
    }
    sqlite3_column_double(handle, column_index)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnStringValue(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    column_index: jint,
) -> jstring {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let s = sqlite3_column_text(handle, column_index) as *const c_char;
    if !s.is_null() {
        new_string_utf(env, s)
    } else {
        std::ptr::null_mut()
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnByteArrayValue(
    env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    column_index: jint,
) -> jbyteArray {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let buf = sqlite3_column_blob(handle, column_index) as *const jbyte;
    let length = sqlite3_column_bytes(handle, column_index);
    if !buf.is_null() && length > 0 {
        let result = new_byte_array(env, length);
        set_byte_array_region(env, result, 0, length, buf);
        result
    } else {
        std::ptr::null_mut()
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_SQLite_SQLiteCursor_columnByteBufferValue(
    _env: *mut JNIEnv,
    _object: jobject,
    statement_handle: jlong,
    column_index: jint,
) -> jlong {
    let handle = statement_handle as isize as *mut sqlite3_stmt;
    let length = sqlite3_column_bytes(handle, column_index);
    if length <= 0 {
        return 0;
    }
    let len_u32 = length as u32;
    let mut dst_bytes: *mut u8 = std::ptr::null_mut();
    let buffer_ptr = nfgram_alloc_native_byte_buffer(len_u32, &mut dst_bytes);
    if buffer_ptr == 0 || dst_bytes.is_null() {
        return 0;
    }
    let src = sqlite3_column_blob(handle, column_index) as *const u8;
    if src.is_null() {
        return 0;
    }
    std::ptr::copy_nonoverlapping(src, dst_bytes, len_u32 as usize);
    buffer_ptr
}
