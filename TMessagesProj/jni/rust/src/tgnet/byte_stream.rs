//! Rust replacement for `TMessagesProj/jni/tgnet/ByteStream.cpp`.

use crate::tgnet::buffers_storage::TgBuffersStorage;
use crate::tgnet::native_byte_buffer::TgNativeByteBuffer;
use std::collections::VecDeque;

#[derive(Default)]
pub struct TgByteStream {
    buffers_queue: VecDeque<TgNativeByteBuffer>,
}

impl TgByteStream {
    pub fn new() -> Self {
        Self {
            buffers_queue: VecDeque::new(),
        }
    }

    pub fn append(&mut self, buffer: TgNativeByteBuffer) {
        self.buffers_queue.push_back(buffer);
    }

    pub fn has_data(&self) -> bool {
        self.buffers_queue.iter().any(|b| b.has_remaining())
    }

    pub fn get(&self, dst: &mut TgNativeByteBuffer) {
        for buffer in &self.buffers_queue {
            let rem = buffer.remaining();
            let dst_rem = dst.remaining();
            let pos = buffer.position();
            if rem > dst_rem {
                let _ = dst.write_bytes(&buffer.bytes()[pos..pos + dst_rem]);
                break;
            }
            let _ = dst.write_bytes(&buffer.bytes()[pos..pos + rem]);
            if !dst.has_remaining() {
                break;
            }
        }
    }

    pub fn discard(&mut self, mut count: usize) {
        while count > 0 {
            let Some(front) = self.buffers_queue.front_mut() else {
                break;
            };
            let remaining = front.remaining();
            if count < remaining {
                front.set_position(front.position() + count);
                break;
            }
            if let Some(buf) = self.buffers_queue.pop_front() {
                TgBuffersStorage::get_instance().reuse_free_buffer(buf);
            }
            count -= remaining;
        }
    }

    pub fn clean(&mut self) {
        let storage = TgBuffersStorage::get_instance();
        while let Some(buf) = self.buffers_queue.pop_front() {
            storage.reuse_free_buffer(buf);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn byte_stream_append_get_discard_clean() {
        let mut stream = TgByteStream::new();
        assert!(!stream.has_data());

        let b1 = TgNativeByteBuffer::from_bytes(b"hello ".to_vec());
        let b2 = TgNativeByteBuffer::from_bytes(b"world".to_vec());
        stream.append(b1);
        stream.append(b2);
        assert!(stream.has_data());

        let mut dst = TgNativeByteBuffer::with_size(11);
        stream.get(&mut dst);
        assert_eq!(dst.bytes(), b"hello world");

        stream.discard(6);
        let mut dst2 = TgNativeByteBuffer::with_size(5);
        stream.get(&mut dst2);
        assert_eq!(dst2.bytes(), b"world");

        stream.clean();
        assert!(!stream.has_data());
    }
}
