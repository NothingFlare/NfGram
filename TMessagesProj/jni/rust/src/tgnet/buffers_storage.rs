//! Rust replacement for `TMessagesProj/jni/tgnet/BuffersStorage.cpp`.
//!
//! Thread-safe bucketed pool of `TgNativeByteBuffer` instances matching the
//! exact bucket sizes (`8`, `128`, `1224`, `4296`, `16584`, `40000`, `160000`)
//! and retention caps (`80` / `10`) of `BuffersStorage.cpp`.

#![allow(dead_code)]

use crate::tgnet::native_byte_buffer::TgNativeByteBuffer;
use std::sync::{Mutex, OnceLock};

pub struct TgBuffersStorage {
    free_8: Mutex<Vec<TgNativeByteBuffer>>,
    free_128: Mutex<Vec<TgNativeByteBuffer>>,
    free_1024: Mutex<Vec<TgNativeByteBuffer>>,
    free_4096: Mutex<Vec<TgNativeByteBuffer>>,
    free_16384: Mutex<Vec<TgNativeByteBuffer>>,
    free_32768: Mutex<Vec<TgNativeByteBuffer>>,
    free_big: Mutex<Vec<TgNativeByteBuffer>>,
}

static INSTANCE: OnceLock<TgBuffersStorage> = OnceLock::new();

impl TgBuffersStorage {
    pub fn get_instance() -> &'static TgBuffersStorage {
        INSTANCE.get_or_init(TgBuffersStorage::new)
    }

    pub fn new() -> Self {
        let mut f8 = Vec::with_capacity(4);
        for _ in 0..4 {
            f8.push(TgNativeByteBuffer::with_size(8));
        }
        let mut f128 = Vec::with_capacity(5);
        for _ in 0..5 {
            f128.push(TgNativeByteBuffer::with_size(128));
        }
        Self {
            free_8: Mutex::new(f8),
            free_128: Mutex::new(f128),
            free_1024: Mutex::new(Vec::new()),
            free_4096: Mutex::new(Vec::new()),
            free_16384: Mutex::new(Vec::new()),
            free_32768: Mutex::new(Vec::new()),
            free_big: Mutex::new(Vec::new()),
        }
    }

    fn bucket_for_size(&self, size: usize) -> Option<(usize, &Mutex<Vec<TgNativeByteBuffer>>)> {
        if size <= 8 {
            Some((8, &self.free_8))
        } else if size <= 128 {
            Some((128, &self.free_128))
        } else if size <= 1024 + 200 {
            Some((1024 + 200, &self.free_1024))
        } else if size <= 4096 + 200 {
            Some((4096 + 200, &self.free_4096))
        } else if size <= 16384 + 200 {
            Some((16384 + 200, &self.free_16384))
        } else if size <= 40000 {
            Some((40000, &self.free_32768))
        } else if size <= 160000 {
            Some((160000, &self.free_big))
        } else {
            None
        }
    }

    pub fn get_free_buffer(&self, size: usize) -> TgNativeByteBuffer {
        let mut buf = if let Some((cap, pool)) = self.bucket_for_size(size) {
            let popped = pool.lock().ok().and_then(|mut g| g.pop());
            popped.unwrap_or_else(|| TgNativeByteBuffer::with_size(cap))
        } else {
            TgNativeByteBuffer::with_size(size)
        };
        buf.set_limit(size);
        buf.rewind();
        buf
    }

    pub fn reuse_free_buffer(&self, buffer: TgNativeByteBuffer) {
        let cap = buffer.capacity();
        let target: Option<(usize, &Mutex<Vec<TgNativeByteBuffer>>)> = match cap {
            8 => Some((80, &self.free_8)),
            128 => Some((80, &self.free_128)),
            1224 => Some((10, &self.free_1024)),
            4296 => Some((10, &self.free_4096)),
            16584 => Some((10, &self.free_16384)),
            40000 => Some((10, &self.free_32768)),
            160000 => Some((10, &self.free_big)),
            _ => None,
        };
        if let Some((max_count, pool)) = target {
            if let Ok(mut guard) = pool.lock() {
                if guard.len() < max_count {
                    guard.push(buffer);
                }
            }
        }
    }
}

impl Default for TgBuffersStorage {
    fn default() -> Self {
        Self::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn buffers_storage_pools_and_reuses_buckets() {
        let storage = TgBuffersStorage::new();
        let b1 = storage.get_free_buffer(100);
        assert_eq!(b1.capacity(), 128);
        assert_eq!(b1.limit(), 100);
        storage.reuse_free_buffer(b1);

        let b2 = storage.get_free_buffer(50);
        assert_eq!(b2.capacity(), 128);
        assert_eq!(b2.limit(), 50);
    }
}
