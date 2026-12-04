//! Rust replacement for `TMessagesProj/jni/tgnet/ConnectionSession.cpp`.

#![allow(dead_code)]

#[cfg(not(test))]
extern "C" {
    fn RAND_bytes(buf: *mut u8, num: i32) -> i32;
}

pub struct TgConnectionSession {
    pub instance_num: i32,
    session_id: i64,
    next_seq_no: u32,
    min_processed_message_id: i64,
    processed_message_ids: Vec<i64>,
    messages_ids_for_confirmation: Vec<i64>,
    processed_session_changes: Vec<i64>,
}

impl TgConnectionSession {
    pub fn new(instance_num: i32) -> Self {
        Self {
            instance_num,
            session_id: 0,
            next_seq_no: 0,
            min_processed_message_id: 0,
            processed_message_ids: Vec::new(),
            messages_ids_for_confirmation: Vec::new(),
            processed_session_changes: Vec::new(),
        }
    }

    pub fn recreate_session(&mut self) {
        self.processed_message_ids.clear();
        self.messages_ids_for_confirmation.clear();
        self.processed_session_changes.clear();
        self.next_seq_no = 0;
        self.generate_new_session_id();
    }

    pub fn generate_new_session_id(&mut self) {
        #[cfg(not(test))]
        {
            let mut bytes = [0u8; 8];
            unsafe {
                RAND_bytes(bytes.as_mut_ptr(), 8);
            }
            self.session_id = i64::from_le_bytes(bytes);
        }
        #[cfg(test)]
        {
            self.session_id = 0x1122_3344_5566_7788;
        }
    }

    pub fn set_session_id(&mut self, id: i64) {
        self.session_id = id;
    }

    pub fn get_session_id(&self) -> i64 {
        self.session_id
    }

    pub fn generate_message_seq_no(&mut self, increment: bool) -> u32 {
        let value = self.next_seq_no;
        if increment {
            self.next_seq_no += 1;
        }
        value * 2 + if increment { 1 } else { 0 }
    }

    pub fn is_message_id_processed(&self, message_id: i64) -> i32 {
        if (message_id & 1) == 0 {
            return 1;
        }
        if self.min_processed_message_id != 0 && message_id < self.min_processed_message_id {
            return 2;
        }
        if self.processed_message_ids.contains(&message_id) {
            return 1;
        }
        0
    }

    pub fn add_processed_message_id(&mut self, message_id: i64) {
        if self.processed_message_ids.len() > 300 {
            self.processed_message_ids.sort_unstable();
            self.processed_message_ids.drain(0..100);
            self.min_processed_message_id = self.processed_message_ids[0];
        }
        self.processed_message_ids.push(message_id);
    }

    pub fn has_messages_to_confirm(&self) -> bool {
        !self.messages_ids_for_confirmation.is_empty()
    }

    pub fn add_message_to_confirm(&mut self, message_id: i64) {
        if !self.messages_ids_for_confirmation.contains(&message_id) {
            self.messages_ids_for_confirmation.push(message_id);
        }
    }

    pub fn take_messages_to_confirm(&mut self) -> Vec<i64> {
        std::mem::take(&mut self.messages_ids_for_confirmation)
    }

    pub fn is_session_processed(&self, session_id: i64) -> bool {
        self.processed_session_changes.contains(&session_id)
    }

    pub fn add_processed_session(&mut self, session_id: i64) {
        self.processed_session_changes.push(session_id);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn session_seqno_and_processed_ids_behave_like_mtproto() {
        let mut s = TgConnectionSession::new(0);
        assert_eq!(s.generate_message_seq_no(false), 0);
        assert_eq!(s.generate_message_seq_no(true), 1);
        assert_eq!(s.generate_message_seq_no(false), 2);
        assert_eq!(s.generate_message_seq_no(true), 3);

        assert_eq!(s.is_message_id_processed(100), 1); // even -> client-originated / ignored
        assert_eq!(s.is_message_id_processed(101), 0);
        s.add_processed_message_id(101);
        assert_eq!(s.is_message_id_processed(101), 1);

        s.add_message_to_confirm(101);
        s.add_message_to_confirm(101);
        assert_eq!(s.take_messages_to_confirm(), vec![101]);
        assert!(!s.has_messages_to_confirm());
    }
}
