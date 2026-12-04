//! Rust replacement for `TMessagesProj/jni/tgnet/Timer.cpp`.

#![allow(dead_code)]

pub struct TgTimer {
    pub started: bool,
    pub repeatable: bool,
    pub instance_num: i32,
    pub timeout_ms: u32,
    callback: Box<dyn FnMut() + Send>,
}

impl TgTimer {
    pub fn new<F: FnMut() + Send + 'static>(instance_num: i32, callback: F) -> Self {
        Self {
            started: false,
            repeatable: false,
            instance_num,
            timeout_ms: 0,
            callback: Box::new(callback),
        }
    }

    pub fn start(&mut self) {
        if self.started {
            return;
        }
        self.started = true;
    }

    pub fn stop(&mut self) {
        if !self.started {
            return;
        }
        self.started = false;
    }

    pub fn set_timeout(&mut self, ms: u32, repeat: bool) {
        if ms == self.timeout_ms {
            return;
        }
        self.repeatable = repeat;
        self.timeout_ms = ms;
    }

    pub fn fire(&mut self) {
        if !self.repeatable {
            self.started = false;
        }
        (self.callback)();
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::atomic::{AtomicUsize, Ordering};
    use std::sync::Arc;

    #[test]
    fn timer_fires_and_stops_when_non_repeatable() {
        let hits = Arc::new(AtomicUsize::new(0));
        let hits_c = hits.clone();
        let mut timer = TgTimer::new(0, move || {
            hits_c.fetch_add(1, Ordering::SeqCst);
        });
        timer.set_timeout(250, false);
        timer.start();
        assert!(timer.started);
        timer.fire();
        assert!(!timer.started);
        assert_eq!(hits.load(Ordering::SeqCst), 1);
    }
}
