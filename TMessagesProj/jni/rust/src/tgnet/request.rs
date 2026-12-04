//! Rust replacement for `TMessagesProj/jni/tgnet/Request.cpp`.

#![allow(dead_code)]

pub const REQUEST_FLAG_ENABLE_UNAUTHORIZED: u32 = 1;
pub const REQUEST_FLAG_FAIL_ON_SERVER_ERRORS: u32 = 2;
pub const REQUEST_FLAG_CAN_COMPRESS: u32 = 4;
pub const REQUEST_FLAG_WITHOUT_LOGIN: u32 = 8;
pub const REQUEST_FLAG_TRY_DIFFERENT_DC: u32 = 16;
pub const REQUEST_FLAG_FORCE_DOWNLOAD: u32 = 32;
pub const REQUEST_FLAG_INVOKE_AFTER: u32 = 64;
pub const REQUEST_FLAG_NEED_QUICK_ACK: u32 = 128;

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
#[repr(i32)]
pub enum TgConnectionType {
    Generic = 1,
    Download = 2,
    Upload = 4,
    Push = 8,
    GenericMedia = 16,
}

#[derive(Debug, Clone)]
pub struct TgRequest {
    pub message_id: i64,
    pub message_seq_no: i32,
    pub datacenter_id: u32,
    pub connection_token: u32,
    pub request_token: i32,
    pub retry_count: u32,
    pub failed_by_salt: bool,
    pub failed_by_flood_wait: i32,
    pub awaiting_integrity_check: bool,
    pub premium_flood_wait: bool,
    pub connection_type: TgConnectionType,
    pub request_flags: u32,
    pub completed_sent: bool,
    pub completed: bool,
    pub cancelled: bool,
    pub is_init_request: bool,
    pub is_init_media_request: bool,
    pub data_type: u8,
    pub serialized_length: i32,
    pub start_time: i32,
    pub start_time_millis: i64,
    pub min_start_time: i32,
    pub last_resend_time: i32,
    pub is_resending: bool,
    pub instance_num: i32,
    pub server_failure_count: u32,
    pub disable_clear_callback: bool,
    pub do_not_clear_on_drop: bool,
    pub clear_after: i32,
    responds_to_message_ids: Vec<i64>,
}

impl TgRequest {
    pub fn new(
        instance_num: i32,
        request_token: i32,
        connection_type: TgConnectionType,
        request_flags: u32,
        datacenter_id: u32,
    ) -> Self {
        Self {
            message_id: 0,
            message_seq_no: 0,
            datacenter_id,
            connection_token: 0,
            request_token,
            retry_count: 0,
            failed_by_salt: false,
            failed_by_flood_wait: 0,
            awaiting_integrity_check: false,
            premium_flood_wait: false,
            connection_type,
            request_flags,
            completed_sent: false,
            completed: false,
            cancelled: false,
            is_init_request: false,
            is_init_media_request: false,
            data_type: 0,
            serialized_length: 0,
            start_time: 0,
            start_time_millis: 0,
            min_start_time: 0,
            last_resend_time: 0,
            is_resending: false,
            instance_num,
            server_failure_count: 0,
            disable_clear_callback: false,
            do_not_clear_on_drop: false,
            clear_after: 0,
            responds_to_message_ids: Vec::new(),
        }
    }

    pub fn add_respond_message_id(&mut self, id: i64) {
        self.responds_to_message_ids.push(id);
    }

    pub fn responds_to_message_id(&self, id: i64) -> bool {
        self.message_id == id || self.responds_to_message_ids.contains(&id)
    }

    pub fn is_media_request(&self) -> bool {
        matches!(
            self.connection_type,
            TgConnectionType::Download
                | TgConnectionType::Upload
                | TgConnectionType::GenericMedia
        )
    }

    pub fn has_init_flag(&self) -> bool {
        self.is_init_request || self.is_init_media_request
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn request_tracks_message_ids_and_media_type() {
        let mut req = TgRequest::new(0, 7, TgConnectionType::Download, 0, 2);
        req.message_id = 1001;
        req.add_respond_message_id(1002);
        assert!(req.responds_to_message_id(1001));
        assert!(req.responds_to_message_id(1002));
        assert!(!req.responds_to_message_id(1003));
        assert!(req.is_media_request());
    }
}
