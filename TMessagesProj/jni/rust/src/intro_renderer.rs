//! Rust JNI facade for `TMessagesProj/jni/intro/IntroRenderer.c`.
//!
//! Exports all 13 `Java_org_telegram_messenger_Intro_*` JNI entry points
//! for the OpenGL ES 2.0 onboarding renderer.

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{jclass, jfloat, jint, JNIEnv};

pub type GLuint = u32;

#[cfg(not(test))]
extern "C" {
    fn nfgram_intro_set_background_color(
        env: *mut JNIEnv,
        clazz: jclass,
        r: jfloat,
        g: jfloat,
        b: jfloat,
        a: jfloat,
    );
    fn nfgram_intro_on_draw_frame(env: *mut JNIEnv, clazz: jclass, delta_ms: jint);
    fn nfgram_intro_set_scroll_offset(env: *mut JNIEnv, clazz: jclass, a_offset: f32);
    fn nfgram_intro_set_page(env: *mut JNIEnv, clazz: jclass, page: i32);
    fn nfgram_intro_set_date(env: *mut JNIEnv, clazz: jclass, a: f32);
    fn nfgram_intro_set_ic_textures(
        env: *mut JNIEnv,
        clazz: jclass,
        a_ic_bubble_dot: GLuint,
        a_ic_bubble: GLuint,
        a_ic_cam_lens: GLuint,
        a_ic_cam: GLuint,
        a_ic_pencil: GLuint,
        a_ic_pin: GLuint,
        a_ic_smile_eye: GLuint,
        a_ic_smile: GLuint,
        a_ic_videocam: GLuint,
    );
    fn nfgram_intro_set_telegram_textures(
        env: *mut JNIEnv,
        clazz: jclass,
        a_telegram_sphere: GLuint,
        a_telegram_plane: GLuint,
        a_telegram_mask: GLuint,
    );
    fn nfgram_intro_set_fast_textures(
        env: *mut JNIEnv,
        clazz: jclass,
        a_fast_body: GLuint,
        a_fast_spiral: GLuint,
        a_fast_arrow: GLuint,
        a_fast_arrow_shadow: GLuint,
    );
    fn nfgram_intro_set_free_textures(
        env: *mut JNIEnv,
        clazz: jclass,
        a_knot_up: GLuint,
        a_knot_down: GLuint,
    );
    fn nfgram_intro_set_powerful_textures(
        env: *mut JNIEnv,
        clazz: jclass,
        a_powerful_mask: GLuint,
        a_powerful_star: GLuint,
        a_powerful_infinity: GLuint,
        a_powerful_infinity_white: GLuint,
    );
    fn nfgram_intro_set_private_textures(
        env: *mut JNIEnv,
        clazz: jclass,
        a_private_door: GLuint,
        a_private_screw: GLuint,
    );
    fn nfgram_intro_on_surface_created(env: *mut JNIEnv, clazz: jclass);
    fn nfgram_intro_on_surface_changed(
        env: *mut JNIEnv,
        clazz: jclass,
        a_width_px: i32,
        a_height_px: i32,
        a_scale_factor: f32,
        a1: i32,
    );
}

#[inline]
pub fn is_valid_surface_dims(width_px: i32, height_px: i32, scale_factor: f32) -> bool {
    width_px > 0 && height_px > 0 && scale_factor > 0.0
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setBackgroundColor(
    env: *mut JNIEnv,
    clazz: jclass,
    r: jfloat,
    g: jfloat,
    b: jfloat,
    a: jfloat,
) {
    nfgram_intro_set_background_color(env, clazz, r, g, b, a);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_onDrawFrame(
    env: *mut JNIEnv,
    clazz: jclass,
    delta_ms: jint,
) {
    nfgram_intro_on_draw_frame(env, clazz, delta_ms);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setScrollOffset(
    env: *mut JNIEnv,
    clazz: jclass,
    a_offset: f32,
) {
    nfgram_intro_set_scroll_offset(env, clazz, a_offset);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setPage(
    env: *mut JNIEnv,
    clazz: jclass,
    page: i32,
) {
    nfgram_intro_set_page(env, clazz, page);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setDate(
    env: *mut JNIEnv,
    clazz: jclass,
    a: f32,
) {
    nfgram_intro_set_date(env, clazz, a);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setIcTextures(
    env: *mut JNIEnv,
    clazz: jclass,
    a_ic_bubble_dot: GLuint,
    a_ic_bubble: GLuint,
    a_ic_cam_lens: GLuint,
    a_ic_cam: GLuint,
    a_ic_pencil: GLuint,
    a_ic_pin: GLuint,
    a_ic_smile_eye: GLuint,
    a_ic_smile: GLuint,
    a_ic_videocam: GLuint,
) {
    nfgram_intro_set_ic_textures(
        env,
        clazz,
        a_ic_bubble_dot,
        a_ic_bubble,
        a_ic_cam_lens,
        a_ic_cam,
        a_ic_pencil,
        a_ic_pin,
        a_ic_smile_eye,
        a_ic_smile,
        a_ic_videocam,
    );
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setTelegramTextures(
    env: *mut JNIEnv,
    clazz: jclass,
    a_telegram_sphere: GLuint,
    a_telegram_plane: GLuint,
    a_telegram_mask: GLuint,
) {
    nfgram_intro_set_telegram_textures(env, clazz, a_telegram_sphere, a_telegram_plane, a_telegram_mask);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setFastTextures(
    env: *mut JNIEnv,
    clazz: jclass,
    a_fast_body: GLuint,
    a_fast_spiral: GLuint,
    a_fast_arrow: GLuint,
    a_fast_arrow_shadow: GLuint,
) {
    nfgram_intro_set_fast_textures(
        env,
        clazz,
        a_fast_body,
        a_fast_spiral,
        a_fast_arrow,
        a_fast_arrow_shadow,
    );
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setFreeTextures(
    env: *mut JNIEnv,
    clazz: jclass,
    a_knot_up: GLuint,
    a_knot_down: GLuint,
) {
    nfgram_intro_set_free_textures(env, clazz, a_knot_up, a_knot_down);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setPowerfulTextures(
    env: *mut JNIEnv,
    clazz: jclass,
    a_powerful_mask: GLuint,
    a_powerful_star: GLuint,
    a_powerful_infinity: GLuint,
    a_powerful_infinity_white: GLuint,
) {
    nfgram_intro_set_powerful_textures(
        env,
        clazz,
        a_powerful_mask,
        a_powerful_star,
        a_powerful_infinity,
        a_powerful_infinity_white,
    );
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_setPrivateTextures(
    env: *mut JNIEnv,
    clazz: jclass,
    a_private_door: GLuint,
    a_private_screw: GLuint,
) {
    nfgram_intro_set_private_textures(env, clazz, a_private_door, a_private_screw);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_onSurfaceCreated(
    env: *mut JNIEnv,
    clazz: jclass,
) {
    nfgram_intro_on_surface_created(env, clazz);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Intro_onSurfaceChanged(
    env: *mut JNIEnv,
    clazz: jclass,
    a_width_px: i32,
    a_height_px: i32,
    a_scale_factor: f32,
    a1: i32,
) {
    if !is_valid_surface_dims(a_width_px, a_height_px, a_scale_factor) {
        return;
    }
    nfgram_intro_on_surface_changed(env, clazz, a_width_px, a_height_px, a_scale_factor, a1);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn surface_dim_validation_rejects_zero_scale_or_size() {
        assert!(is_valid_surface_dims(1080, 1920, 2.5));
        assert!(!is_valid_surface_dims(0, 1920, 2.5));
        assert!(!is_valid_surface_dims(1080, 1920, 0.0));
    }
}
