//! Rust replacement for `TMessagesProj/jni/tgnet/ProxyCheckInfo.cpp`.

#![allow(dead_code)]

#[derive(Debug, Clone, Default)]
pub struct TgProxyCheckInfo {
    pub connection_num: i32,
    pub request_token: i32,
    pub address: String,
    pub port: u16,
    pub username: String,
    pub password: String,
    pub secret: String,
    pub ping_id: i64,
    pub instance_num: i32,
}

impl TgProxyCheckInfo {
    pub fn new(instance_num: i32, address: String, port: u16) -> Self {
        Self {
            port: if port == 0 { 1080 } else { port },
            address,
            instance_num,
            ..Default::default()
        }
    }
}
