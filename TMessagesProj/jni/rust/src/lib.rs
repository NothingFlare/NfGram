//! NfGram native Rust layer (`libnfgram_native.a`).
//!
//! Incremental strangler-fig replacement for `TMessagesProj/jni` C/C++ modules,
//! preserving 100% JNI ABI and behavioral compatibility.

pub mod audio;
pub mod exoplayer;
pub mod fast_edge;
pub mod genann;
pub mod gifvideo;
pub mod image;
pub mod intro_renderer;
pub mod jni_abi;
pub mod jni_entry;
pub mod lottie;
pub mod native_loader;
pub mod secureid_ocr;
pub mod sqlite_wrapper;
pub mod tgnet;
pub mod tgnet_wrapper;
pub mod utilities;
pub mod video;
pub mod webm_encoder;
