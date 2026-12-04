//! Rust replacement for `TMessagesProj/jni/tgnet/EventObject.cpp`.

#[repr(i32)]
#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum TgEventObjectType {
    Connection = 0,
    Timer = 1,
    Pipe = 2,
    Event = 3,
}

#[derive(Debug)]
pub struct TgEventObject {
    pub time: i64,
    pub event_object_id: usize,
    pub event_type: TgEventObjectType,
}

impl TgEventObject {
    pub fn new(event_object_id: usize, event_type: TgEventObjectType) -> Self {
        Self {
            time: 0,
            event_object_id,
            event_type,
        }
    }
}
