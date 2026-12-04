//! Rust replacement for core MTProto constructors from `TMessagesProj/jni/tgnet/MTProtoScheme.cpp`.

#![allow(dead_code)]

use crate::tgnet::native_byte_buffer::TgNativeByteBuffer;
use crate::tgnet::tl_object::TgTlObject;

pub const TL_VECTOR_CONSTRUCTOR: u32 = 0x1cb5_c415;
pub const TL_FUTURE_SALT_CONSTRUCTOR: u32 = 0x0949_d9dc;
pub const TL_MSGS_STATE_INFO_CONSTRUCTOR: u32 = 0x04de_b57d;
pub const TL_RES_PQ_CONSTRUCTOR: u32 = 0x0516_2463;
pub const TL_REQ_PQ_MULTI_CONSTRUCTOR: u32 = 0xbe7e_8ef1;
pub const TL_P_Q_INNER_DATA_CONSTRUCTOR: u32 = 0x83c9_5aec;
pub const TL_P_Q_INNER_DATA_TEMP_CONSTRUCTOR: u32 = 0x3c6a_84d4;
pub const TL_REQ_DH_PARAMS_CONSTRUCTOR: u32 = 0xd712_e4be;
pub const TL_SERVER_DH_PARAMS_FAIL_CONSTRUCTOR: u32 = 0x79cb_045d;
pub const TL_SERVER_DH_PARAMS_OK_CONSTRUCTOR: u32 = 0xd0e8_075c;
pub const TL_SET_CLIENT_DH_PARAMS_CONSTRUCTOR: u32 = 0xf504_5f1f;
pub const TL_DH_GEN_OK_CONSTRUCTOR: u32 = 0x3bcbf734;
pub const TL_DH_GEN_RETRY_CONSTRUCTOR: u32 = 0x46dc_1fb9;
pub const TL_DH_GEN_FAIL_CONSTRUCTOR: u32 = 0xa69d_ae02;
pub const TL_MSGS_ACK_CONSTRUCTOR: u32 = 0x62d6_b459;
pub const TL_PING_CONSTRUCTOR: u32 = 0x7abe_77ec;
pub const TL_PONG_CONSTRUCTOR: u32 = 0x3477_73c5;
pub const TL_RPC_ERROR_CONSTRUCTOR: u32 = 0x2144_ca19;
pub const TL_BAD_MSG_NOTIFICATION_CONSTRUCTOR: u32 = 0xa7ef_f811;
pub const TL_GZIP_PACKED_CONSTRUCTOR: u32 = 0x3072_cfa1;
pub const TL_MSG_CONTAINER_CONSTRUCTOR: u32 = 0x73f1_f8dc;

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct TlFutureSalt {
    pub valid_since: i32,
    pub valid_until: i32,
    pub salt: i64,
}

impl TgTlObject for TlFutureSalt {
    fn read_params(&mut self, stream: &mut TgNativeByteBuffer, _instance_num: i32) -> Result<(), ()> {
        self.valid_since = stream.read_int32()?;
        self.valid_until = stream.read_int32()?;
        self.salt = stream.read_int64()?;
        Ok(())
    }

    fn serialize_to_stream(&self, stream: &mut TgNativeByteBuffer) {
        let _ = stream.write_uint32(TL_FUTURE_SALT_CONSTRUCTOR);
        let _ = stream.write_int32(self.valid_since);
        let _ = stream.write_int32(self.valid_until);
        let _ = stream.write_int64(self.salt);
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct TlMsgsAck {
    pub msg_ids: Vec<i64>,
}

impl TgTlObject for TlMsgsAck {
    fn read_params(&mut self, stream: &mut TgNativeByteBuffer, _instance_num: i32) -> Result<(), ()> {
        let magic = stream.read_uint32()?;
        if magic != TL_VECTOR_CONSTRUCTOR {
            return Err(());
        }
        let count = stream.read_int32()?;
        if count < 0 {
            return Err(());
        }
        self.msg_ids.clear();
        self.msg_ids.reserve(count as usize);
        for _ in 0..count {
            self.msg_ids.push(stream.read_int64()?);
        }
        Ok(())
    }

    fn serialize_to_stream(&self, stream: &mut TgNativeByteBuffer) {
        let _ = stream.write_uint32(TL_MSGS_ACK_CONSTRUCTOR);
        let _ = stream.write_uint32(TL_VECTOR_CONSTRUCTOR);
        let _ = stream.write_int32(self.msg_ids.len() as i32);
        for &id in &self.msg_ids {
            let _ = stream.write_int64(id);
        }
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct TlPing {
    pub ping_id: i64,
}

impl TgTlObject for TlPing {
    fn read_params(&mut self, stream: &mut TgNativeByteBuffer, _instance_num: i32) -> Result<(), ()> {
        self.ping_id = stream.read_int64()?;
        Ok(())
    }

    fn serialize_to_stream(&self, stream: &mut TgNativeByteBuffer) {
        let _ = stream.write_uint32(TL_PING_CONSTRUCTOR);
        let _ = stream.write_int64(self.ping_id);
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct TlPong {
    pub msg_id: i64,
    pub ping_id: i64,
}

impl TgTlObject for TlPong {
    fn read_params(&mut self, stream: &mut TgNativeByteBuffer, _instance_num: i32) -> Result<(), ()> {
        self.msg_id = stream.read_int64()?;
        self.ping_id = stream.read_int64()?;
        Ok(())
    }

    fn serialize_to_stream(&self, stream: &mut TgNativeByteBuffer) {
        let _ = stream.write_uint32(TL_PONG_CONSTRUCTOR);
        let _ = stream.write_int64(self.msg_id);
        let _ = stream.write_int64(self.ping_id);
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct TlRpcError {
    pub error_code: i32,
    pub error_message: String,
}

impl TgTlObject for TlRpcError {
    fn read_params(&mut self, stream: &mut TgNativeByteBuffer, _instance_num: i32) -> Result<(), ()> {
        self.error_code = stream.read_int32()?;
        self.error_message = stream.read_string()?;
        Ok(())
    }

    fn serialize_to_stream(&self, stream: &mut TgNativeByteBuffer) {
        let _ = stream.write_uint32(TL_RPC_ERROR_CONSTRUCTOR);
        let _ = stream.write_int32(self.error_code);
        let _ = stream.write_string(&self.error_message);
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct TlResPq {
    pub nonce: [u8; 16],
    pub server_nonce: [u8; 16],
    pub pq: Vec<u8>,
    pub server_public_key_fingerprints: Vec<i64>,
}

impl TgTlObject for TlResPq {
    fn read_params(&mut self, stream: &mut TgNativeByteBuffer, _instance_num: i32) -> Result<(), ()> {
        let n = stream.read_bytes(16)?;
        self.nonce.copy_from_slice(&n.bytes);
        let sn = stream.read_bytes(16)?;
        self.server_nonce.copy_from_slice(&sn.bytes);
        self.pq = stream.read_byte_array()?.bytes;
        let magic = stream.read_uint32()?;
        if magic != TL_VECTOR_CONSTRUCTOR {
            return Err(());
        }
        let count = stream.read_int32()?;
        if count < 0 {
            return Err(());
        }
        self.server_public_key_fingerprints.clear();
        self.server_public_key_fingerprints.reserve(count as usize);
        for _ in 0..count {
            self.server_public_key_fingerprints.push(stream.read_int64()?);
        }
        Ok(())
    }

    fn serialize_to_stream(&self, stream: &mut TgNativeByteBuffer) {
        let _ = stream.write_uint32(TL_RES_PQ_CONSTRUCTOR);
        let _ = stream.write_bytes(&self.nonce);
        let _ = stream.write_bytes(&self.server_nonce);
        let _ = stream.write_byte_array(&self.pq);
        let _ = stream.write_uint32(TL_VECTOR_CONSTRUCTOR);
        let _ = stream.write_int32(self.server_public_key_fingerprints.len() as i32);
        for &fp in &self.server_public_key_fingerprints {
            let _ = stream.write_int64(fp);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn mtproto_msgs_ack_and_rpc_error_roundtrip() {
        let ack = TlMsgsAck {
            msg_ids: vec![1001, 1003, 1005],
        };
        let mut buf = TgNativeByteBuffer::with_size(ack.get_object_size());
        ack.serialize_to_stream(&mut buf);
        buf.flip();
        assert_eq!(buf.read_uint32().unwrap(), TL_MSGS_ACK_CONSTRUCTOR);
        let mut ack_decoded = TlMsgsAck::default();
        ack_decoded.read_params(&mut buf, 0).unwrap();
        assert_eq!(ack_decoded, ack);

        let err = TlRpcError {
            error_code: 420,
            error_message: "FLOOD_WAIT_10".to_string(),
        };
        let mut ebuf = TgNativeByteBuffer::with_size(err.get_object_size());
        err.serialize_to_stream(&mut ebuf);
        ebuf.flip();
        assert_eq!(ebuf.read_uint32().unwrap(), TL_RPC_ERROR_CONSTRUCTOR);
        let mut err_decoded = TlRpcError::default();
        err_decoded.read_params(&mut ebuf, 0).unwrap();
        assert_eq!(err_decoded, err);
    }
}
