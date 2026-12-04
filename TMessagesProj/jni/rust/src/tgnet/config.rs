//! Rust replacement for `TMessagesProj/jni/tgnet/Config.cpp`.
//!
//! Atomic config persistence with `.bak` recovery, `fsync` (`sync_all`), and
//! length-prefixed binary framing.

#![allow(dead_code)]

use crate::tgnet::buffers_storage::TgBuffersStorage;
use crate::tgnet::native_byte_buffer::TgNativeByteBuffer;
use std::fs::{self, File};
use std::io::{Read, Write};
use std::path::Path;

pub struct TgConfig {
    pub instance_num: i32,
    pub config_path: String,
    pub backup_path: String,
}

impl TgConfig {
    pub fn new(instance_num: i32, config_dir: &str, file_name: &str) -> Self {
        let config_path = format!("{config_dir}{file_name}");
        let backup_path = format!("{config_path}.bak");
        if Path::new(&backup_path).exists() {
            let _ = fs::remove_file(&config_path);
            let _ = fs::rename(&backup_path, &config_path);
        }
        Self {
            instance_num,
            config_path,
            backup_path,
        }
    }

    pub fn read_config(&self) -> Option<TgNativeByteBuffer> {
        let mut file = File::open(&self.config_path).ok()?;
        let file_size = file.metadata().ok()?.len();
        let mut size_buf = [0u8; 4];
        file.read_exact(&mut size_buf).ok()?;
        let size = u32::from_le_bytes(size_buf) as usize;
        if size == 0 || (size as u64) >= file_size {
            return None;
        }
        let mut buffer = TgBuffersStorage::get_instance().get_free_buffer(size);
        if file.read_exact(&mut buffer.bytes_mut()[..size]).is_err() {
            TgBuffersStorage::get_instance().reuse_free_buffer(buffer);
            return None;
        }
        Some(buffer)
    }

    pub fn write_config(&self, buffer: &TgNativeByteBuffer) {
        let mut has_backup = false;
        if Path::new(&self.config_path).exists() {
            if !Path::new(&self.backup_path).exists() {
                if fs::rename(&self.config_path, &self.backup_path).is_err() {
                    return;
                }
                has_backup = true;
            } else {
                let _ = fs::remove_file(&self.config_path);
            }
        }

        let size = buffer.position() as u32;
        let write_result: std::io::Result<()> = (|| {
            let mut file = File::create(&self.config_path)?;
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = fs::set_permissions(&self.config_path, fs::Permissions::from_mode(0o660));
            }
            file.write_all(&size.to_le_bytes())?;
            file.write_all(&buffer.bytes()[..size as usize])?;
            file.flush()?;
            file.sync_all()?;
            Ok(())
        })();

        if write_result.is_err() {
            let _ = fs::remove_file(&self.config_path);
            if has_backup {
                let _ = fs::rename(&self.backup_path, &self.config_path);
            }
        } else if has_backup {
            let _ = fs::remove_file(&self.backup_path);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn config_roundtrip_write_and_read() {
        let dir = std::env::temp_dir().join("nfgram_tgnet_config_test");
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let dir_str = format!("{}/", dir.to_str().unwrap());

        let cfg = TgConfig::new(0, &dir_str, "tgnet.dat");
        let mut buf = TgNativeByteBuffer::with_size(16);
        buf.write_int32(0x1234_5678).unwrap();
        buf.write_string("dc2").unwrap();
        cfg.write_config(&buf);

        let mut loaded = cfg.read_config().expect("expected config bytes");
        assert_eq!(loaded.read_int32().unwrap(), 0x1234_5678);
        assert_eq!(loaded.read_string().unwrap(), "dc2");

        let _ = fs::remove_dir_all(&dir);
    }
}
