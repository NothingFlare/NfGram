//! Raw JNI ABI definitions matching Android NDK `jni.h` (JNI 1.6)
//! and safe RAII helpers for zero-overhead JNI interop.

#![allow(non_camel_case_types, non_snake_case, dead_code)]

use std::ffi::{CStr, CString};
use std::os::raw::{c_char, c_double, c_float, c_int, c_void};

pub type jboolean = u8;
pub type jbyte = i8;
pub type jchar = u16;
pub type jshort = i16;
pub type jint = i32;
pub type jlong = i64;
pub type jfloat = f32;
pub type jdouble = f64;
pub type jsize = jint;

pub type jobject = *mut c_void;
pub type jclass = jobject;
pub type jstring = jobject;
pub type jarray = jobject;
pub type jobjectArray = jarray;
pub type jbooleanArray = jarray;
pub type jbyteArray = jarray;
pub type jcharArray = jarray;
pub type jshortArray = jarray;
pub type jintArray = jarray;
pub type jlongArray = jarray;
pub type jfloatArray = jarray;
pub type jdoubleArray = jarray;
pub type jthrowable = jobject;
pub type jweak = jobject;

pub type jfieldID = *mut c_void;
pub type jmethodID = *mut c_void;

pub const JNI_OK: jint = 0;
pub const JNI_TRUE: jboolean = 1;
pub const JNI_FALSE: jboolean = 0;
pub const JNI_VERSION_1_6: jint = 0x0001_0006;
pub const JNI_ABORT: jint = 2;

pub type JavaVM = *const JNIInvokeInterface;

#[repr(C)]
pub struct JNIInvokeInterface {
    pub reserved0: *mut c_void,
    pub reserved1: *mut c_void,
    pub reserved2: *mut c_void,
    pub DestroyJavaVM: Option<unsafe extern "C" fn(*mut JavaVM) -> jint>,
    pub AttachCurrentThread:
        Option<unsafe extern "C" fn(*mut JavaVM, *mut *mut JNIEnv, *mut c_void) -> jint>,
    pub DetachCurrentThread: Option<unsafe extern "C" fn(*mut JavaVM) -> jint>,
    pub GetEnv: Option<unsafe extern "C" fn(*mut JavaVM, *mut *mut c_void, jint) -> jint>,
}

#[repr(C)]
#[derive(Copy, Clone)]
pub union jvalue {
    pub z: jboolean,
    pub b: jbyte,
    pub c: jchar,
    pub s: jshort,
    pub i: jint,
    pub j: jlong,
    pub f: jfloat,
    pub d: jdouble,
    pub l: jobject,
}

pub type JNIEnv = *const JNINativeInterface;

#[repr(C)]
pub struct JNINativeInterface {
    pub reserved0: *mut c_void,
    pub reserved1: *mut c_void,
    pub reserved2: *mut c_void,
    pub reserved3: *mut c_void,

    pub GetVersion: Option<unsafe extern "C" fn(*mut JNIEnv) -> jint>,
    pub DefineClass: Option<
        unsafe extern "C" fn(*mut JNIEnv, *const c_char, jobject, *const jbyte, jsize) -> jclass,
    >,
    pub FindClass: Option<unsafe extern "C" fn(*mut JNIEnv, *const c_char) -> jclass>,

    pub FromReflectedMethod: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jmethodID>,
    pub FromReflectedField: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jfieldID>,
    pub ToReflectedMethod:
        Option<unsafe extern "C" fn(*mut JNIEnv, jclass, jmethodID, jboolean) -> jobject>,

    pub GetSuperclass: Option<unsafe extern "C" fn(*mut JNIEnv, jclass) -> jclass>,
    pub IsAssignableFrom: Option<unsafe extern "C" fn(*mut JNIEnv, jclass, jclass) -> jboolean>,
    pub ToReflectedField:
        Option<unsafe extern "C" fn(*mut JNIEnv, jclass, jfieldID, jboolean) -> jobject>,

    pub Throw: Option<unsafe extern "C" fn(*mut JNIEnv, jthrowable) -> jint>,
    pub ThrowNew: Option<unsafe extern "C" fn(*mut JNIEnv, jclass, *const c_char) -> jint>,
    pub ExceptionOccurred: Option<unsafe extern "C" fn(*mut JNIEnv) -> jthrowable>,
    pub ExceptionDescribe: Option<unsafe extern "C" fn(*mut JNIEnv)>,
    pub ExceptionClear: Option<unsafe extern "C" fn(*mut JNIEnv)>,
    pub FatalError: Option<unsafe extern "C" fn(*mut JNIEnv, *const c_char) -> !>,

    pub PushLocalFrame: Option<unsafe extern "C" fn(*mut JNIEnv, jint) -> jint>,
    pub PopLocalFrame: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jobject>,

    pub NewGlobalRef: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jobject>,
    pub DeleteGlobalRef: Option<unsafe extern "C" fn(*mut JNIEnv, jobject)>,
    pub DeleteLocalRef: Option<unsafe extern "C" fn(*mut JNIEnv, jobject)>,
    pub IsSameObject: Option<unsafe extern "C" fn(*mut JNIEnv, jobject, jobject) -> jboolean>,

    pub NewLocalRef: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jobject>,
    pub EnsureLocalCapacity: Option<unsafe extern "C" fn(*mut JNIEnv, jint) -> jint>,

    pub AllocObject: Option<unsafe extern "C" fn(*mut JNIEnv, jclass) -> jobject>,
    pub NewObject: *const c_void,
    pub NewObjectV: *const c_void,
    pub NewObjectA:
        Option<unsafe extern "C" fn(*mut JNIEnv, jclass, jmethodID, *const jvalue) -> jobject>,

    pub GetObjectClass: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jclass>,
    pub IsInstanceOf: Option<unsafe extern "C" fn(*mut JNIEnv, jobject, jclass) -> jboolean>,
    pub GetMethodID:
        Option<unsafe extern "C" fn(*mut JNIEnv, jclass, *const c_char, *const c_char) -> jmethodID>,

    // 29 Call<Type>Method{,V,A} slots + CallVoidMethodA
    pub _call_methods: [*const c_void; 29],
    pub CallVoidMethodA:
        Option<unsafe extern "C" fn(*mut JNIEnv, jobject, jmethodID, *const jvalue)>,
    // 30 CallNonvirtual<Type>Method{,V,A} slots
    pub _call_nonvirtual_methods: [*const c_void; 30],

    pub GetFieldID:
        Option<unsafe extern "C" fn(*mut JNIEnv, jclass, *const c_char, *const c_char) -> jfieldID>,
    pub GetObjectField: Option<unsafe extern "C" fn(*mut JNIEnv, jobject, jfieldID) -> jobject>,
    pub GetBooleanField: Option<unsafe extern "C" fn(*mut JNIEnv, jobject, jfieldID) -> jboolean>,
    pub _get_fields_rest: [*const c_void; 7],
    pub _set_fields: [*const c_void; 9],

    pub GetStaticMethodID:
        Option<unsafe extern "C" fn(*mut JNIEnv, jclass, *const c_char, *const c_char) -> jmethodID>,
    // 30 CallStatic<Type>Method{,V,A} slots
    pub _call_static_methods: [*const c_void; 30],

    pub GetStaticFieldID:
        Option<unsafe extern "C" fn(*mut JNIEnv, jclass, *const c_char, *const c_char) -> jfieldID>,
    pub _get_static_fields: [*const c_void; 9],
    pub _set_static_fields: [*const c_void; 9],

    pub NewString: Option<unsafe extern "C" fn(*mut JNIEnv, *const jchar, jsize) -> jstring>,
    pub GetStringLength: Option<unsafe extern "C" fn(*mut JNIEnv, jstring) -> jsize>,
    pub GetStringChars:
        Option<unsafe extern "C" fn(*mut JNIEnv, jstring, *mut jboolean) -> *const jchar>,
    pub ReleaseStringChars: Option<unsafe extern "C" fn(*mut JNIEnv, jstring, *const jchar)>,
    pub NewStringUTF: Option<unsafe extern "C" fn(*mut JNIEnv, *const c_char) -> jstring>,
    pub GetStringUTFLength: Option<unsafe extern "C" fn(*mut JNIEnv, jstring) -> jsize>,
    pub GetStringUTFChars:
        Option<unsafe extern "C" fn(*mut JNIEnv, jstring, *mut jboolean) -> *const c_char>,
    pub ReleaseStringUTFChars: Option<unsafe extern "C" fn(*mut JNIEnv, jstring, *const c_char)>,
    pub GetArrayLength: Option<unsafe extern "C" fn(*mut JNIEnv, jarray) -> jsize>,
    pub NewObjectArray:
        Option<unsafe extern "C" fn(*mut JNIEnv, jsize, jclass, jobject) -> jobjectArray>,
    pub GetObjectArrayElement:
        Option<unsafe extern "C" fn(*mut JNIEnv, jobjectArray, jsize) -> jobject>,
    pub SetObjectArrayElement:
        Option<unsafe extern "C" fn(*mut JNIEnv, jobjectArray, jsize, jobject)>,

    pub NewBooleanArray: Option<unsafe extern "C" fn(*mut JNIEnv, jsize) -> jbooleanArray>,
    pub NewByteArray: Option<unsafe extern "C" fn(*mut JNIEnv, jsize) -> jbyteArray>,
    pub NewCharArray: Option<unsafe extern "C" fn(*mut JNIEnv, jsize) -> jcharArray>,
    pub NewShortArray: Option<unsafe extern "C" fn(*mut JNIEnv, jsize) -> jshortArray>,
    pub NewIntArray: Option<unsafe extern "C" fn(*mut JNIEnv, jsize) -> jintArray>,
    pub NewLongArray: Option<unsafe extern "C" fn(*mut JNIEnv, jsize) -> jlongArray>,
    pub NewFloatArray: Option<unsafe extern "C" fn(*mut JNIEnv, jsize) -> jfloatArray>,
    pub NewDoubleArray: Option<unsafe extern "C" fn(*mut JNIEnv, jsize) -> jdoubleArray>,

    pub _get_array_elements_bool: *const c_void,
    pub GetByteArrayElements:
        Option<unsafe extern "C" fn(*mut JNIEnv, jbyteArray, *mut jboolean) -> *mut jbyte>,
    pub _get_array_elements_char: *const c_void,
    pub GetShortArrayElements:
        Option<unsafe extern "C" fn(*mut JNIEnv, jshortArray, *mut jboolean) -> *mut jshort>,
    pub GetIntArrayElements:
        Option<unsafe extern "C" fn(*mut JNIEnv, jintArray, *mut jboolean) -> *mut jint>,
    pub _get_array_elements_rest: [*const c_void; 3],

    pub _release_array_elements_bool: *const c_void,
    pub ReleaseByteArrayElements:
        Option<unsafe extern "C" fn(*mut JNIEnv, jbyteArray, *mut jbyte, jint)>,
    pub _release_array_elements_char: *const c_void,
    pub ReleaseShortArrayElements:
        Option<unsafe extern "C" fn(*mut JNIEnv, jshortArray, *mut jshort, jint)>,
    pub ReleaseIntArrayElements:
        Option<unsafe extern "C" fn(*mut JNIEnv, jintArray, *mut jint, jint)>,
    pub _release_array_elements_rest: [*const c_void; 3],
    pub _get_array_region: [*const c_void; 8],

    pub SetBooleanArrayRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jbooleanArray, jsize, jsize, *const jboolean)>,
    pub SetByteArrayRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jbyteArray, jsize, jsize, *const jbyte)>,
    pub SetCharArrayRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jcharArray, jsize, jsize, *const jchar)>,
    pub SetShortArrayRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jshortArray, jsize, jsize, *const jshort)>,
    pub SetIntArrayRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jintArray, jsize, jsize, *const jint)>,
    pub SetLongArrayRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jlongArray, jsize, jsize, *const jlong)>,
    pub SetFloatArrayRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jfloatArray, jsize, jsize, *const c_float)>,
    pub SetDoubleArrayRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jdoubleArray, jsize, jsize, *const c_double)>,

    pub RegisterNatives:
        Option<unsafe extern "C" fn(*mut JNIEnv, jclass, *const c_void, jint) -> jint>,
    pub UnregisterNatives: Option<unsafe extern "C" fn(*mut JNIEnv, jclass) -> jint>,
    pub MonitorEnter: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jint>,
    pub MonitorExit: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jint>,
    pub GetJavaVM: Option<unsafe extern "C" fn(*mut JNIEnv, *mut *mut c_void) -> jint>,

    pub GetStringRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jstring, jsize, jsize, *mut jchar)>,
    pub GetStringUTFRegion:
        Option<unsafe extern "C" fn(*mut JNIEnv, jstring, jsize, jsize, *mut c_char)>,

    pub GetPrimitiveArrayCritical:
        Option<unsafe extern "C" fn(*mut JNIEnv, jarray, *mut jboolean) -> *mut c_void>,
    pub ReleasePrimitiveArrayCritical:
        Option<unsafe extern "C" fn(*mut JNIEnv, jarray, *mut c_void, jint)>,

    pub GetStringCritical:
        Option<unsafe extern "C" fn(*mut JNIEnv, jstring, *mut jboolean) -> *const jchar>,
    pub ReleaseStringCritical: Option<unsafe extern "C" fn(*mut JNIEnv, jstring, *const jchar)>,

    pub NewWeakGlobalRef: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jweak>,
    pub DeleteWeakGlobalRef: Option<unsafe extern "C" fn(*mut JNIEnv, jweak)>,

    pub ExceptionCheck: Option<unsafe extern "C" fn(*mut JNIEnv) -> jboolean>,

    pub NewDirectByteBuffer:
        Option<unsafe extern "C" fn(*mut JNIEnv, *mut c_void, jlong) -> jobject>,
    pub GetDirectBufferAddress: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> *mut c_void>,
    pub GetDirectBufferCapacity: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> jlong>,

    pub GetObjectRefType: Option<unsafe extern "C" fn(*mut JNIEnv, jobject) -> c_int>,
}

/// RAII guard for `GetStringUTFChars` / `ReleaseStringUTFChars`.
pub struct JniUtfString {
    env: *mut JNIEnv,
    jstr: jstring,
    ptr: *const c_char,
}

impl JniUtfString {
    /// Safety: `env` must be a valid `JNIEnv*` and `jstr` a valid `jstring` (or null).
    pub unsafe fn from_raw(env: *mut JNIEnv, jstr: jstring) -> Option<Self> {
        if env.is_null() || jstr.is_null() {
            return None;
        }
        let f = (*(*env)).GetStringUTFChars?;
        let ptr = f(env, jstr, std::ptr::null_mut());
        if ptr.is_null() {
            return None;
        }
        Some(Self { env, jstr, ptr })
    }

    pub fn as_ptr(&self) -> *const c_char {
        self.ptr
    }

    pub fn as_c_str(&self) -> &CStr {
        unsafe { CStr::from_ptr(self.ptr) }
    }
}

impl Drop for JniUtfString {
    fn drop(&mut self) {
        unsafe {
            if let Some(f) = (*(*self.env)).ReleaseStringUTFChars {
                f(self.env, self.jstr, self.ptr);
            }
        }
    }
}

#[inline]
pub unsafe fn find_class(env: *mut JNIEnv, name: &CStr) -> jclass {
    if let Some(f) = (*(*env)).FindClass {
        f(env, name.as_ptr())
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn throw_new(env: *mut JNIEnv, class: jclass, msg: *const c_char) -> jint {
    if class.is_null() {
        return -1;
    }
    if let Some(f) = (*(*env)).ThrowNew {
        f(env, class, msg)
    } else {
        -1
    }
}

#[inline]
pub unsafe fn new_string_utf(env: *mut JNIEnv, s: *const c_char) -> jstring {
    if let Some(f) = (*(*env)).NewStringUTF {
        f(env, s)
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn new_string_utf_str(env: *mut JNIEnv, s: &str) -> jstring {
    match CString::new(s) {
        Ok(cstr) => new_string_utf(env, cstr.as_ptr()),
        Err(_) => std::ptr::null_mut(),
    }
}

#[inline]
pub unsafe fn new_byte_array(env: *mut JNIEnv, len: jsize) -> jbyteArray {
    if let Some(f) = (*(*env)).NewByteArray {
        f(env, len)
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn set_byte_array_region(
    env: *mut JNIEnv,
    array: jbyteArray,
    start: jsize,
    len: jsize,
    buf: *const jbyte,
) {
    if let Some(f) = (*(*env)).SetByteArrayRegion {
        f(env, array, start, len, buf);
    }
}

#[inline]
pub unsafe fn get_direct_buffer_address(env: *mut JNIEnv, buf: jobject) -> *mut c_void {
    if let Some(f) = (*(*env)).GetDirectBufferAddress {
        f(env, buf)
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn get_direct_buffer_capacity(env: *mut JNIEnv, buf: jobject) -> jlong {
    if let Some(f) = (*(*env)).GetDirectBufferCapacity {
        f(env, buf)
    } else {
        -1
    }
}

#[inline]
pub unsafe fn get_object_class(env: *mut JNIEnv, obj: jobject) -> jclass {
    if let Some(f) = (*(*env)).GetObjectClass {
        f(env, obj)
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn get_method_id(
    env: *mut JNIEnv,
    class: jclass,
    name: &CStr,
    sig: &CStr,
) -> jmethodID {
    if let Some(f) = (*(*env)).GetMethodID {
        f(env, class, name.as_ptr(), sig.as_ptr())
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn new_object_a(
    env: *mut JNIEnv,
    class: jclass,
    method: jmethodID,
    args: &[jvalue],
) -> jobject {
    if let Some(f) = (*(*env)).NewObjectA {
        f(env, class, method, args.as_ptr())
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn new_object_array(
    env: *mut JNIEnv,
    len: jsize,
    element_class: jclass,
    initial: jobject,
) -> jobjectArray {
    if let Some(f) = (*(*env)).NewObjectArray {
        f(env, len, element_class, initial)
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn set_object_array_element(
    env: *mut JNIEnv,
    array: jobjectArray,
    index: jsize,
    val: jobject,
) {
    if let Some(f) = (*(*env)).SetObjectArrayElement {
        f(env, array, index, val);
    }
}

#[inline]
pub unsafe fn new_int_array(env: *mut JNIEnv, len: jsize) -> jintArray {
    if let Some(f) = (*(*env)).NewIntArray {
        f(env, len)
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn set_int_array_region(
    env: *mut JNIEnv,
    array: jintArray,
    start: jsize,
    len: jsize,
    buf: *const jint,
) {
    if let Some(f) = (*(*env)).SetIntArrayRegion {
        f(env, array, start, len, buf);
    }
}

#[repr(C)]
pub struct JNINativeMethod {
    pub name: *const c_char,
    pub signature: *const c_char,
    pub fn_ptr: *mut c_void,
}

#[inline]
pub unsafe fn register_natives(
    env: *mut JNIEnv,
    class: jclass,
    methods: &[JNINativeMethod],
) -> jint {
    if class.is_null() {
        return -1;
    }
    if let Some(f) = (*(*env)).RegisterNatives {
        f(
            env,
            class,
            methods.as_ptr() as *const c_void,
            methods.len() as jint,
        )
    } else {
        -1
    }
}

#[inline]
pub unsafe fn exception_check(env: *mut JNIEnv) -> bool {
    if let Some(f) = (*(*env)).ExceptionCheck {
        f(env) != 0
    } else {
        false
    }
}

#[inline]
pub unsafe fn exception_clear(env: *mut JNIEnv) {
    if let Some(f) = (*(*env)).ExceptionClear {
        f(env);
    }
}

#[inline]
pub unsafe fn delete_local_ref(env: *mut JNIEnv, obj: jobject) {
    if let Some(f) = (*(*env)).DeleteLocalRef {
        f(env, obj);
    }
}

#[inline]
pub unsafe fn get_field_id(
    env: *mut JNIEnv,
    class: jclass,
    name: &CStr,
    sig: &CStr,
) -> jfieldID {
    if let Some(f) = (*(*env)).GetFieldID {
        f(env, class, name.as_ptr(), sig.as_ptr())
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn get_boolean_field(env: *mut JNIEnv, obj: jobject, field: jfieldID) -> jboolean {
    if let Some(f) = (*(*env)).GetBooleanField {
        f(env, obj, field)
    } else {
        0
    }
}

#[inline]
pub unsafe fn call_void_method_a(
    env: *mut JNIEnv,
    obj: jobject,
    method: jmethodID,
    args: &[jvalue],
) {
    if let Some(f) = (*(*env)).CallVoidMethodA {
        f(env, obj, method, args.as_ptr());
    }
}

#[inline]
pub unsafe fn new_short_array(env: *mut JNIEnv, len: jsize) -> jshortArray {
    if let Some(f) = (*(*env)).NewShortArray {
        f(env, len)
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn set_short_array_region(
    env: *mut JNIEnv,
    array: jshortArray,
    start: jsize,
    len: jsize,
    buf: *const jshort,
) {
    if let Some(f) = (*(*env)).SetShortArrayRegion {
        f(env, array, start, len, buf);
    }
}

#[inline]
pub unsafe fn get_short_array_elements(env: *mut JNIEnv, array: jshortArray) -> *mut jshort {
    if let Some(f) = (*(*env)).GetShortArrayElements {
        f(env, array, std::ptr::null_mut())
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn release_short_array_elements(
    env: *mut JNIEnv,
    array: jshortArray,
    elems: *mut jshort,
    mode: jint,
) {
    if let Some(f) = (*(*env)).ReleaseShortArrayElements {
        f(env, array, elems, mode);
    }
}

#[inline]
pub unsafe fn get_array_length(env: *mut JNIEnv, array: jarray) -> jsize {
    if let Some(f) = (*(*env)).GetArrayLength {
        f(env, array)
    } else {
        0
    }
}

#[inline]
pub unsafe fn get_int_array_elements(env: *mut JNIEnv, array: jintArray) -> *mut jint {
    if let Some(f) = (*(*env)).GetIntArrayElements {
        f(env, array, std::ptr::null_mut())
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn release_int_array_elements(
    env: *mut JNIEnv,
    array: jintArray,
    elems: *mut jint,
    mode: jint,
) {
    if let Some(f) = (*(*env)).ReleaseIntArrayElements {
        f(env, array, elems, mode);
    }
}

#[inline]
pub unsafe fn get_byte_array_elements(env: *mut JNIEnv, array: jbyteArray) -> *mut jbyte {
    if let Some(f) = (*(*env)).GetByteArrayElements {
        f(env, array, std::ptr::null_mut())
    } else {
        std::ptr::null_mut()
    }
}

#[inline]
pub unsafe fn release_byte_array_elements(
    env: *mut JNIEnv,
    array: jbyteArray,
    elems: *mut jbyte,
    mode: jint,
) {
    if let Some(f) = (*(*env)).ReleaseByteArrayElements {
        f(env, array, elems, mode);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::mem::{offset_of, size_of};

    #[test]
    fn jni_vtable_offsets_match_ndk() {
        let ptr_sz = size_of::<*const c_void>();
        assert_eq!(offset_of!(JNINativeInterface, FindClass), 6 * ptr_sz);
        assert_eq!(offset_of!(JNINativeInterface, ThrowNew), 14 * ptr_sz);
        assert_eq!(offset_of!(JNINativeInterface, NewStringUTF), 167 * ptr_sz);
        assert_eq!(offset_of!(JNINativeInterface, GetStringUTFChars), 169 * ptr_sz);
        assert_eq!(offset_of!(JNINativeInterface, ReleaseStringUTFChars), 170 * ptr_sz);
        assert_eq!(offset_of!(JNINativeInterface, NewByteArray), 176 * ptr_sz);
        assert_eq!(offset_of!(JNINativeInterface, SetByteArrayRegion), 208 * ptr_sz);
        assert_eq!(offset_of!(JNINativeInterface, GetDirectBufferAddress), 230 * ptr_sz);
        assert_eq!(offset_of!(JNINativeInterface, GetObjectRefType), 232 * ptr_sz);
    }
}
