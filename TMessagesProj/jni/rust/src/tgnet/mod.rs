//! Rust rewrite of Telegram's `tgnet/` MTProto core library.

pub mod api_scheme;
pub mod buffers_storage;
pub mod byte_array;
pub mod byte_stream;
pub mod config;
pub mod connection;
pub mod connection_session;
pub mod connection_socket;
pub mod connections_manager;
pub mod datacenter;
pub mod event_object;
pub mod file_log;
pub mod handshake;
pub mod mtproto_scheme;
pub mod native_byte_buffer;
pub mod proxy_check_info;
pub mod request;
pub mod timer;
pub mod tl_object;
