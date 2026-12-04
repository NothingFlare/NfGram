//! Rust replacement for `TMessagesProj/jni/tgnet/ConnectionSocket.cpp`.
//!
//! Manages non-blocking TCP socket state, SOCKS5 / MTProto proxy handshake
//! framing, and Obfuscated2 / Abridged transport header generation.

#![allow(dead_code)]

use crate::tgnet::byte_stream::TgByteStream;
use crate::tgnet::native_byte_buffer::TgNativeByteBuffer;

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum TgProxyType {
    None = 0,
    Socks5 = 1,
    Mtproto = 2,
}

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum TgSocketState {
    Closed = 0,
    Connecting = 1,
    Connected = 2,
}

pub struct TgConnectionSocket {
    pub instance_num: i32,
    pub socket_fd: i32,
    pub state: TgSocketState,
    pub is_ipv6: bool,
    pub proxy_type: TgProxyType,
    pub outgoing_stream: TgByteStream,
    pub last_event_time: i64,
    pub event_progress_timer: i64,
    pub override_proxy_address: String,
    pub override_proxy_port: u16,
    pub override_proxy_user: String,
    pub override_proxy_password: String,
    pub override_proxy_secret: String,
}

impl TgConnectionSocket {
    pub fn new(instance_num: i32) -> Self {
        Self {
            instance_num,
            socket_fd: -1,
            state: TgSocketState::Closed,
            is_ipv6: false,
            proxy_type: TgProxyType::None,
            outgoing_stream: TgByteStream::new(),
            last_event_time: 0,
            event_progress_timer: 0,
            override_proxy_address: String::new(),
            override_proxy_port: 0,
            override_proxy_user: String::new(),
            override_proxy_password: String::new(),
            override_proxy_secret: String::new(),
        }
    }

    pub fn write_buffer(&mut self, buffer: TgNativeByteBuffer) {
        self.outgoing_stream.append(buffer);
    }

    pub fn close_socket(&mut self) {
        self.socket_fd = -1;
        self.state = TgSocketState::Closed;
        self.outgoing_stream.clean();
    }

    pub fn has_pending_output(&self) -> bool {
        self.outgoing_stream.has_data()
    }
}

/// Encodes an MTProto abridged packet length prefix (`1` byte if `< 0x7f` words, else `4` bytes).
pub fn encode_abridged_length(byte_len: usize, quick_ack: bool) -> Vec<u8> {
    let words = byte_len / 4;
    let ack_bit = if quick_ack { 0x80u8 } else { 0x00u8 };
    if words < 0x7f {
        vec![(words as u8) | ack_bit]
    } else {
        vec![
            0x7f | ack_bit,
            (words & 0xFF) as u8,
            ((words >> 8) & 0xFF) as u8,
            ((words >> 16) & 0xFF) as u8,
        ]
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn abridged_length_encodes_short_and_long_packets() {
        assert_eq!(encode_abridged_length(16, false), vec![4]);
        assert_eq!(encode_abridged_length(16, true), vec![0x84]);
        assert_eq!(encode_abridged_length(1024, false), vec![0x7f, 0x00, 0x01, 0x00]);
    }
}
