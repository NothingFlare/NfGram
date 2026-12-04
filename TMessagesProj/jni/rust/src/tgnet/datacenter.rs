//! Rust replacement for `TMessagesProj/jni/tgnet/Datacenter.cpp`.
//!
//! Manages per-datacenter endpoints (IPv4/IPv6/static/download/media/CDN),
//! permanent and temporary auth keys, and server salt lifecycle.

#![allow(dead_code)]

use crate::tgnet::byte_array::TgByteArray;
use crate::tgnet::handshake::TgHandshakeType;
use crate::tgnet::mtproto_scheme::TlFutureSalt;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TgTcpAddress {
    pub address: String,
    pub port: u16,
    pub flags: i32,
    pub secret: String,
}

pub struct TgDatacenter {
    pub datacenter_id: u32,
    pub last_init_version: u32,
    pub last_init_media_version: u32,
    pub is_cdn_datacenter: bool,
    pub authorized: bool,

    pub addresses_ipv4: Vec<TgTcpAddress>,
    pub addresses_ipv6: Vec<TgTcpAddress>,
    pub addresses_ipv4_download: Vec<TgTcpAddress>,
    pub addresses_ipv6_download: Vec<TgTcpAddress>,

    pub current_port_num_ipv4: usize,
    pub current_port_num_ipv6: usize,

    pub auth_key_perm: Option<TgByteArray>,
    pub auth_key_perm_id: i64,
    pub auth_key_temp: Option<TgByteArray>,
    pub auth_key_temp_id: i64,
    pub auth_key_media_temp: Option<TgByteArray>,
    pub auth_key_media_temp_id: i64,

    pub server_salts: Vec<TlFutureSalt>,
}

impl TgDatacenter {
    pub fn new(datacenter_id: u32) -> Self {
        Self {
            datacenter_id,
            last_init_version: 0,
            last_init_media_version: 0,
            is_cdn_datacenter: false,
            authorized: false,
            addresses_ipv4: Vec::new(),
            addresses_ipv6: Vec::new(),
            addresses_ipv4_download: Vec::new(),
            addresses_ipv6_download: Vec::new(),
            current_port_num_ipv4: 0,
            current_port_num_ipv6: 0,
            auth_key_perm: None,
            auth_key_perm_id: 0,
            auth_key_temp: None,
            auth_key_temp_id: 0,
            auth_key_media_temp: None,
            auth_key_media_temp_id: 0,
            server_salts: Vec::new(),
        }
    }

    pub fn add_address_and_port(
        &mut self,
        address: String,
        port: u16,
        flags: i32,
        secret: String,
    ) {
        let is_ipv6 = (flags & 1) != 0;
        let is_download = (flags & 2) != 0;
        let list = match (is_ipv6, is_download) {
            (false, false) => &mut self.addresses_ipv4,
            (true, false) => &mut self.addresses_ipv6,
            (false, true) => &mut self.addresses_ipv4_download,
            (true, true) => &mut self.addresses_ipv6_download,
        };
        if !list.iter().any(|a| a.address == address && a.port == port) {
            list.push(TgTcpAddress {
                address,
                port,
                flags,
                secret,
            });
        }
    }

    pub fn get_server_salt(&mut self, current_time: i32) -> i64 {
        let mut best_salt = 0i64;
        self.server_salts.retain(|s| s.valid_until > current_time);
        for s in &self.server_salts {
            if s.valid_since <= current_time && s.valid_until > current_time {
                best_salt = s.salt;
                break;
            }
        }
        best_salt
    }

    pub fn add_server_salt(&mut self, salt: TlFutureSalt) {
        if !self.server_salts.iter().any(|s| s.salt == salt.salt) {
            self.server_salts.push(salt);
            self.server_salts.sort_by_key(|s| s.valid_since);
        }
    }

    pub fn clear_auth_key(&mut self, key_type: TgHandshakeType) {
        match key_type {
            TgHandshakeType::Perm => {
                self.auth_key_perm = None;
                self.auth_key_perm_id = 0;
            }
            TgHandshakeType::Temp => {
                self.auth_key_temp = None;
                self.auth_key_temp_id = 0;
            }
            TgHandshakeType::MediaTemp => {
                self.auth_key_media_temp = None;
                self.auth_key_media_temp_id = 0;
            }
            TgHandshakeType::Current | TgHandshakeType::All => {
                self.auth_key_perm = None;
                self.auth_key_perm_id = 0;
                self.auth_key_temp = None;
                self.auth_key_temp_id = 0;
                self.auth_key_media_temp = None;
                self.auth_key_media_temp_id = 0;
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn datacenter_salts_prune_expired_and_select_active() {
        let mut dc = TgDatacenter::new(2);
        dc.add_server_salt(TlFutureSalt {
            valid_since: 100,
            valid_until: 200,
            salt: 111,
        });
        dc.add_server_salt(TlFutureSalt {
            valid_since: 200,
            valid_until: 400,
            salt: 222,
        });

        assert_eq!(dc.get_server_salt(150), 111);
        assert_eq!(dc.get_server_salt(250), 222);
        assert_eq!(dc.server_salts.len(), 1);
    }
}
