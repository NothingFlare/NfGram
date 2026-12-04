//! Rust replacement for core TL API framing from `TMessagesProj/jni/tgnet/ApiScheme.cpp`.

#![allow(dead_code)]

use crate::tgnet::native_byte_buffer::TgNativeByteBuffer;
use crate::tgnet::tl_object::TgTlObject;

pub const TL_INVOKE_WITH_LAYER_CONSTRUCTOR: u32 = 0xda9b_0d0d;
pub const TL_INIT_CONNECTION_CONSTRUCTOR: u32 = 0xc1cd_5ea9;
pub const TL_CONFIG_CONSTRUCTOR: u32 = 0x330b_4067;
pub const TL_EXPORTED_AUTHORIZATION_CONSTRUCTOR: u32 = 0xb434_e2b8;

#[derive(Debug, Clone, Default)]
pub struct TlInitConnection {
    pub api_id: i32,
    pub device_model: String,
    pub system_version: String,
    pub app_version: String,
    pub system_lang_code: String,
    pub lang_pack: String,
    pub lang_code: String,
    pub query: Vec<u8>,
}

impl TgTlObject for TlInitConnection {
    fn serialize_to_stream(&self, stream: &mut TgNativeByteBuffer) {
        let _ = stream.write_uint32(TL_INIT_CONNECTION_CONSTRUCTOR);
        let _ = stream.write_int32(0); // flags
        let _ = stream.write_int32(self.api_id);
        let _ = stream.write_string(&self.device_model);
        let _ = stream.write_string(&self.system_version);
        let _ = stream.write_string(&self.app_version);
        let _ = stream.write_string(&self.system_lang_code);
        let _ = stream.write_string(&self.lang_pack);
        let _ = stream.write_string(&self.lang_code);
        let _ = stream.write_bytes(&self.query);
    }
}

pub fn wrap_invoke_with_layer(layer: i32, inner_bytes: &[u8]) -> TgNativeByteBuffer {
    let mut calc = TgNativeByteBuffer::for_size_calculation();
    let _ = calc.write_uint32(TL_INVOKE_WITH_LAYER_CONSTRUCTOR);
    let _ = calc.write_int32(layer);
    let _ = calc.write_bytes(inner_bytes);

    let mut out = TgNativeByteBuffer::with_size(calc.capacity());
    let _ = out.write_uint32(TL_INVOKE_WITH_LAYER_CONSTRUCTOR);
    let _ = out.write_int32(layer);
    let _ = out.write_bytes(inner_bytes);
    out.flip();
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn invoke_with_layer_prefixes_layer_and_constructor() {
        let mut buf = wrap_invoke_with_layer(195, &[1, 2, 3, 4]);
        assert_eq!(buf.read_uint32().unwrap(), TL_INVOKE_WITH_LAYER_CONSTRUCTOR);
        assert_eq!(buf.read_int32().unwrap(), 195);
        assert_eq!(buf.read_bytes(4).unwrap().bytes, vec![1, 2, 3, 4]);
    }
}
