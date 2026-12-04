//! Rust replacement for `TMessagesProj/jni/tgnet/ConnectionsManager.cpp`.
//!
//! Manages per-account `TgConnectionsManager` instances, monotonic MTProto
//! message ID generation, datacenter registry, active request queues, and
//! network/push/proxy configuration.

#![allow(dead_code)]

use crate::tgnet::datacenter::TgDatacenter;
use crate::tgnet::request::TgRequest;
use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};
use std::time::{SystemTime, UNIX_EPOCH};

pub const MAX_ACCOUNT_COUNT: usize = 4;

pub struct TgConnectionsManager {
    pub instance_num: i32,
    pub current_user_id: i64,
    pub current_datacenter_id: u32,
    pub time_difference: i32,
    pub network_available: bool,
    pub push_connection_enabled: bool,
    pub current_config_path: String,
    pub current_lang_code: String,
    pub current_system_lang_code: String,
    last_outgoing_message_id: i64,
    datacenters: HashMap<u32, TgDatacenter>,
    requests_queue: Vec<TgRequest>,
    running_requests: Vec<TgRequest>,
}

static INSTANCES: OnceLock<[Mutex<TgConnectionsManager>; MAX_ACCOUNT_COUNT]> = OnceLock::new();

impl TgConnectionsManager {
    pub fn get_instance(instance_num: usize) -> &'static Mutex<TgConnectionsManager> {
        let arr = INSTANCES.get_or_init(|| {
            [
                Mutex::new(TgConnectionsManager::new(0)),
                Mutex::new(TgConnectionsManager::new(1)),
                Mutex::new(TgConnectionsManager::new(2)),
                Mutex::new(TgConnectionsManager::new(3)),
            ]
        });
        &arr[instance_num.min(MAX_ACCOUNT_COUNT - 1)]
    }

    pub fn new(instance_num: i32) -> Self {
        Self {
            instance_num,
            current_user_id: 0,
            current_datacenter_id: 2,
            time_difference: 0,
            network_available: true,
            push_connection_enabled: true,
            current_config_path: String::new(),
            current_lang_code: String::new(),
            current_system_lang_code: String::new(),
            last_outgoing_message_id: 0,
            datacenters: HashMap::new(),
            requests_queue: Vec::new(),
            running_requests: Vec::new(),
        }
    }

    /// Generates a strictly monotonic client MTProto message ID (`msg_id % 4 == 0`).
    pub fn generate_message_id(&mut self) -> i64 {
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis() as i64)
            .unwrap_or(0);
        let secs = now_ms / 1000 + (self.time_difference as i64);
        let frac = ((now_ms % 1000) << 32) / 1000;
        let mut message_id = (secs << 32) | (frac & !3);
        if message_id <= self.last_outgoing_message_id {
            message_id = self.last_outgoing_message_id + 4;
        }
        while (message_id % 4) != 0 {
            message_id += 1;
        }
        self.last_outgoing_message_id = message_id;
        message_id
    }

    pub fn get_or_create_datacenter(&mut self, dc_id: u32) -> &mut TgDatacenter {
        self.datacenters
            .entry(dc_id)
            .or_insert_with(|| TgDatacenter::new(dc_id))
    }

    pub fn enqueue_request(&mut self, req: TgRequest) {
        self.requests_queue.push(req);
    }

    pub fn cancel_requests_for_guid(&mut self, _guid: i32) {
        self.requests_queue.retain(|r| !r.cancelled);
    }

    pub fn pending_request_count(&self) -> usize {
        self.requests_queue.len()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn message_ids_are_strictly_increasing_and_divisible_by_4() {
        let mut mgr = TgConnectionsManager::new(0);
        let mut prev = 0i64;
        for _ in 0..10 {
            let id = mgr.generate_message_id();
            assert_eq!(id % 4, 0);
            assert!(id > prev);
            prev = id;
        }
    }
}
