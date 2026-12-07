//! Pure-Rust Ogg/Opus header validator replacing `MediaController.isOpusFile`.

use std::fs::File;
use std::io::Read;

pub fn is_ogg_opus_bytes(buf: &[u8]) -> bool {
    if buf.len() < 28 {
        return false;
    }
    if &buf[0..4] != b"OggS" || buf[4] != 0 || (buf[5] & 0x02) == 0 {
        return false;
    }
    let num_segments = buf[26] as usize;
    let payload_off = 27 + num_segments;
    if buf.len() < payload_off + 19 {
        return false;
    }
    let packet = &buf[payload_off..];
    &packet[0..8] == b"OpusHead" && packet[8] == 1 && packet[9] > 0
}

pub fn is_opus_file(path: &str) -> bool {
    let Ok(mut f) = File::open(path) else {
        return false;
    };
    let mut buf = [0u8; 512];
    let Ok(n) = f.read(&mut buf) else {
        return false;
    };
    is_ogg_opus_bytes(&buf[..n])
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn detects_valid_ogg_opus_header() {
        let mut hdr = vec![0u8; 64];
        hdr[0..4].copy_from_slice(b"OggS");
        hdr[4] = 0;
        hdr[5] = 0x02; // BOS
        hdr[26] = 1; // 1 segment
        hdr[27] = 19; // segment size
        hdr[28..36].copy_from_slice(b"OpusHead");
        hdr[36] = 1; // Opus version 1
        hdr[37] = 1; // 1 channel
        assert!(is_ogg_opus_bytes(&hdr));
    }

    #[test]
    fn rejects_non_opus_or_invalid_ogg() {
        let mut hdr = vec![0u8; 64];
        hdr[0..4].copy_from_slice(b"OggS");
        hdr[5] = 0x02;
        hdr[26] = 1;
        hdr[27] = 19;
        hdr[28..35].copy_from_slice(b"\x01vorbis");
        assert!(!is_ogg_opus_bytes(&hdr));
        assert!(!is_ogg_opus_bytes(b"not an ogg file"));
    }
}
