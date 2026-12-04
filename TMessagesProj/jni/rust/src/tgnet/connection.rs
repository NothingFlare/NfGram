//! Rust replacement for `TMessagesProj/jni/tgnet/Connection.cpp`.
//!
//! Manages MTProto 2.0 connection states, reconnection backoff, abridged/padded
//! packet framing, and session association.

#![allow(dead_code)]

use crate::tgnet::connection_session::TgConnectionSession;
use crate::tgnet::connection_socket::TgConnectionSocket;
use crate::tgnet::request::TgConnectionType;

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum TgConnectionState {
    Idle = 0,
    Connecting = 1,
    Connected = 2,
    Reconnecting = 3,
}

pub struct TgConnection {
    pub instance_num: i32,
    pub datacenter_id: u32,
    pub connection_type: TgConnectionType,
    pub connection_token: u32,
    pub state: TgConnectionState,
    pub is_media_connection: bool,
    pub wait_for_reconnect_timer: bool,
    pub failed_connection_count: u32,
    pub socket: TgConnectionSocket,
    pub session: TgConnectionSession,
}

impl TgConnection {
    pub fn new(
        instance_num: i32,
        datacenter_id: u32,
        connection_type: TgConnectionType,
        connection_token: u32,
    ) -> Self {
        let is_media = matches!(
            connection_type,
            TgConnectionType::Download | TgConnectionType::Upload | TgConnectionType::GenericMedia
        );
        Self {
            instance_num,
            datacenter_id,
            connection_type,
            connection_token,
            state: TgConnectionState::Idle,
            is_media_connection: is_media,
            wait_for_reconnect_timer: false,
            failed_connection_count: 0,
            socket: TgConnectionSocket::new(instance_num),
            session: TgConnectionSession::new(instance_num),
        }
    }

    pub fn reconnect_delay_ms(&self) -> u32 {
        match self.failed_connection_count {
            0 => 100,
            1 => 300,
            2 => 500,
            3 => 1000,
            _ => 2000,
        }
    }

    pub fn suspend_connection(&mut self, idle: bool) {
        self.socket.close_socket();
        self.state = if idle {
            TgConnectionState::Idle
        } else {
            TgConnectionState::Reconnecting
        };
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn connection_backoff_scales_with_failures() {
        let mut conn = TgConnection::new(0, 2, TgConnectionType::Generic, 1);
        assert_eq!(conn.reconnect_delay_ms(), 100);
        conn.failed_connection_count = 3;
        assert_eq!(conn.reconnect_delay_ms(), 1000);
        conn.suspend_connection(true);
        assert_eq!(conn.state, TgConnectionState::Idle);
    }
}
