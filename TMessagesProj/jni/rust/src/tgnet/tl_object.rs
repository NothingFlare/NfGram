//! Rust replacement for `TMessagesProj/jni/tgnet/TLObject.cpp`.

use crate::tgnet::native_byte_buffer::TgNativeByteBuffer;

pub trait TgTlObject {
    fn read_params(&mut self, _stream: &mut TgNativeByteBuffer, _instance_num: i32) -> Result<(), ()> {
        Ok(())
    }

    fn serialize_to_stream(&self, _stream: &mut TgNativeByteBuffer) {}

    fn get_object_size(&self) -> usize {
        let mut calc = TgNativeByteBuffer::for_size_calculation();
        self.serialize_to_stream(&mut calc);
        calc.capacity()
    }

    fn is_need_layer(&self) -> bool {
        false
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    struct SampleTl(i32);
    impl TgTlObject for SampleTl {
        fn serialize_to_stream(&self, stream: &mut TgNativeByteBuffer) {
            let _ = stream.write_int32(self.0);
        }
    }

    #[test]
    fn tl_object_size_calculation_matches_serialized_bytes() {
        let obj = SampleTl(42);
        assert_eq!(obj.get_object_size(), 4);
    }
}
