//! Rust replacement for `TMessagesProj/jni/tgnet/FileLog.cpp`.

use std::fs::{File, OpenOptions};
use std::io::Write;
use std::sync::{Mutex, OnceLock};

pub struct TgFileLog {
    file: Mutex<Option<File>>,
}

static INSTANCE: OnceLock<TgFileLog> = OnceLock::new();

impl TgFileLog {
    pub fn get_instance() -> &'static TgFileLog {
        INSTANCE.get_or_init(|| TgFileLog {
            file: Mutex::new(None),
        })
    }

    pub fn init(&self, path: &str) {
        if let Ok(mut guard) = self.file.lock() {
            if guard.is_some() {
                return;
            }
            if let Ok(f) = OpenOptions::new().create(true).append(true).open(path) {
                *guard = Some(f);
            }
        }
    }

    pub fn write_line(&self, level: &str, msg: &str) {
        if let Ok(mut guard) = self.file.lock() {
            if let Some(ref mut f) = *guard {
                let _ = writeln!(f, "[{level}] {msg}");
                let _ = f.flush();
            }
        }
    }

    pub fn d(&self, msg: &str) {
        self.write_line("D", msg);
    }

    pub fn w(&self, msg: &str) {
        self.write_line("W", msg);
    }

    pub fn e(&self, msg: &str) {
        self.write_line("E", msg);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn file_log_writes_lines_to_disk() {
        let path = std::env::temp_dir().join("nfgram_tgnet_filelog_test.log");
        let _ = std::fs::remove_file(&path);
        let log = TgFileLog {
            file: Mutex::new(None),
        };
        log.init(path.to_str().unwrap());
        log.d("connected");
        let content = std::fs::read_to_string(&path).unwrap();
        assert!(content.contains("[D] connected"));
        drop(log);
        let _ = std::fs::remove_file(&path);
    }
}
