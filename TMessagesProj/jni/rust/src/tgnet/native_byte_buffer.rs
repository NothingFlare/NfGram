//! Rust replacement for `TMessagesProj/jni/tgnet/NativeByteBuffer.cpp`.
//!
//! Implements Telegram TL binary serialization/deserialization, size-calculation
//! mode, buffer slicing/compacting/flipping, and `boolTrue`/`boolFalse` +
//! 4-byte-aligned TL byte-array/string framing.

#![allow(dead_code)]

use crate::tgnet::byte_array::TgByteArray;

const TL_BOOL_TRUE: u32 = 0x9972_75b5;
const TL_BOOL_FALSE: u32 = 0xbc79_9737;

#[derive(Debug, Clone)]
pub struct TgNativeByteBuffer {
    buffer: Vec<u8>,
    calculate_size_only: bool,
    position: usize,
    limit: usize,
    capacity: usize,
}

impl TgNativeByteBuffer {
    pub fn with_size(size: usize) -> Self {
        Self {
            buffer: vec![0u8; size],
            calculate_size_only: false,
            position: 0,
            limit: size,
            capacity: size,
        }
    }

    pub fn for_size_calculation() -> Self {
        Self {
            buffer: Vec::new(),
            calculate_size_only: true,
            position: 0,
            limit: 0,
            capacity: 0,
        }
    }

    pub fn from_bytes(data: Vec<u8>) -> Self {
        let len = data.len();
        Self {
            buffer: data,
            calculate_size_only: false,
            position: 0,
            limit: len,
            capacity: len,
        }
    }

    #[inline]
    pub fn position(&self) -> usize {
        self.position
    }

    #[inline]
    pub fn set_position(&mut self, pos: usize) {
        self.position = pos.min(self.limit);
    }

    #[inline]
    pub fn limit(&self) -> usize {
        self.limit
    }

    #[inline]
    pub fn set_limit(&mut self, lim: usize) {
        self.limit = lim.min(self.capacity);
        if self.position > self.limit {
            self.position = self.limit;
        }
    }

    #[inline]
    pub fn capacity(&self) -> usize {
        self.capacity
    }

    #[inline]
    pub fn remaining(&self) -> usize {
        self.limit.saturating_sub(self.position)
    }

    #[inline]
    pub fn has_remaining(&self) -> bool {
        self.position < self.limit
    }

    #[inline]
    pub fn rewind(&mut self) {
        self.position = 0;
    }

    #[inline]
    pub fn flip(&mut self) {
        self.limit = self.position;
        self.position = 0;
    }

    #[inline]
    pub fn clear(&mut self) {
        self.position = 0;
        self.limit = self.capacity;
    }

    #[inline]
    pub fn skip(&mut self, len: usize) -> Result<(), ()> {
        if self.calculate_size_only {
            self.capacity += len;
            return Ok(());
        }
        if self.position + len > self.limit {
            return Err(());
        }
        self.position += len;
        Ok(())
    }

    pub fn compact(&mut self) {
        if self.position == self.limit {
            self.position = 0;
            self.limit = self.capacity;
            return;
        }
        let rem = self.remaining();
        self.buffer.copy_within(self.position..self.limit, 0);
        self.position = rem;
        self.limit = self.capacity;
    }

    #[inline]
    pub fn bytes(&self) -> &[u8] {
        &self.buffer
    }

    #[inline]
    pub fn bytes_mut(&mut self) -> &mut [u8] {
        &mut self.buffer
    }

    pub fn write_byte(&mut self, b: u8) -> Result<(), ()> {
        if self.calculate_size_only {
            self.capacity += 1;
            return Ok(());
        }
        if self.position + 1 > self.limit {
            return Err(());
        }
        self.buffer[self.position] = b;
        self.position += 1;
        Ok(())
    }

    pub fn write_bytes(&mut self, data: &[u8]) -> Result<(), ()> {
        if self.calculate_size_only {
            self.capacity += data.len();
            return Ok(());
        }
        if self.position + data.len() > self.limit {
            return Err(());
        }
        self.buffer[self.position..self.position + data.len()].copy_from_slice(data);
        self.position += data.len();
        Ok(())
    }

    pub fn write_int32(&mut self, x: i32) -> Result<(), ()> {
        self.write_bytes(&x.to_le_bytes())
    }

    pub fn write_uint32(&mut self, x: u32) -> Result<(), ()> {
        self.write_bytes(&x.to_le_bytes())
    }

    pub fn write_int64(&mut self, x: i64) -> Result<(), ()> {
        self.write_bytes(&x.to_le_bytes())
    }

    pub fn write_double(&mut self, d: f64) -> Result<(), ()> {
        self.write_bytes(&d.to_le_bytes())
    }

    pub fn write_bool(&mut self, value: bool) -> Result<(), ()> {
        self.write_uint32(if value { TL_BOOL_TRUE } else { TL_BOOL_FALSE })
    }

    pub fn write_byte_array(&mut self, b: &[u8]) -> Result<(), ()> {
        let len = b.len();
        if len <= 253 {
            if self.calculate_size_only {
                self.capacity += 1;
            } else {
                self.write_byte(len as u8)?;
            }
        } else if self.calculate_size_only {
            self.capacity += 4;
        } else {
            self.write_byte(254)?;
            self.write_byte((len & 0xFF) as u8)?;
            self.write_byte(((len >> 8) & 0xFF) as u8)?;
            self.write_byte(((len >> 16) & 0xFF) as u8)?;
        }

        self.write_bytes(b)?;

        let mut i = if len <= 253 { 1 } else { 4 };
        while (len + i) % 4 != 0 {
            self.write_byte(0)?;
            i += 1;
        }
        Ok(())
    }

    pub fn write_string(&mut self, s: &str) -> Result<(), ()> {
        self.write_byte_array(s.as_bytes())
    }

    pub fn read_byte(&mut self) -> Result<u8, ()> {
        if self.position + 1 > self.limit {
            return Err(());
        }
        let b = self.buffer[self.position];
        self.position += 1;
        Ok(b)
    }

    pub fn read_uint32(&mut self) -> Result<u32, ()> {
        if self.position + 4 > self.limit {
            return Err(());
        }
        let val = u32::from_le_bytes([
            self.buffer[self.position],
            self.buffer[self.position + 1],
            self.buffer[self.position + 2],
            self.buffer[self.position + 3],
        ]);
        self.position += 4;
        Ok(val)
    }

    pub fn read_int32(&mut self) -> Result<i32, ()> {
        Ok(self.read_uint32()? as i32)
    }

    pub fn read_big_int32(&mut self) -> Result<i32, ()> {
        if self.position + 4 > self.limit {
            return Err(());
        }
        let val = i32::from_be_bytes([
            self.buffer[self.position],
            self.buffer[self.position + 1],
            self.buffer[self.position + 2],
            self.buffer[self.position + 3],
        ]);
        self.position += 4;
        Ok(val)
    }

    pub fn read_uint64(&mut self) -> Result<u64, ()> {
        if self.position + 8 > self.limit {
            return Err(());
        }
        let mut bytes = [0u8; 8];
        bytes.copy_from_slice(&self.buffer[self.position..self.position + 8]);
        self.position += 8;
        Ok(u64::from_le_bytes(bytes))
    }

    pub fn read_int64(&mut self) -> Result<i64, ()> {
        Ok(self.read_uint64()? as i64)
    }

    pub fn read_double(&mut self) -> Result<f64, ()> {
        Ok(f64::from_bits(self.read_uint64()?))
    }

    pub fn read_bool(&mut self) -> Result<bool, ()> {
        let cons = self.read_uint32()?;
        match cons {
            TL_BOOL_TRUE => Ok(true),
            TL_BOOL_FALSE => Ok(false),
            _ => Err(()),
        }
    }

    pub fn read_bytes(&mut self, len: usize) -> Result<TgByteArray, ()> {
        if self.position + len > self.limit {
            return Err(());
        }
        let out = TgByteArray::from_slice(&self.buffer[self.position..self.position + len]);
        self.position += len;
        Ok(out)
    }

    pub fn read_byte_array(&mut self) -> Result<TgByteArray, ()> {
        let mut sl = 1usize;
        let first = self.read_byte()? as usize;
        let l = if first >= 254 {
            let b1 = self.read_byte()? as usize;
            let b2 = self.read_byte()? as usize;
            let b3 = self.read_byte()? as usize;
            sl = 4;
            b1 | (b2 << 8) | (b3 << 16)
        } else {
            first
        };

        let result = self.read_bytes(l)?;
        let mut i = sl;
        while (l + i) % 4 != 0 {
            let _ = self.read_byte()?;
            i += 1;
        }
        Ok(result)
    }

    pub fn read_string(&mut self) -> Result<String, ()> {
        let arr = self.read_byte_array()?;
        match String::from_utf8(arr.bytes) {
            Ok(s) => Ok(s),
            Err(e) => Ok(String::from_utf8_lossy(e.as_bytes()).into_owned()),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tl_roundtrip_primitives_and_strings() {
        let mut calc = TgNativeByteBuffer::for_size_calculation();
        calc.write_int32(-42).unwrap();
        calc.write_int64(1_234_567_890_123).unwrap();
        calc.write_bool(true).unwrap();
        calc.write_double(3.14159).unwrap();
        calc.write_string("NfGram").unwrap();
        let long_bytes = vec![0xABu8; 300];
        calc.write_byte_array(&long_bytes).unwrap();

        let mut buf = TgNativeByteBuffer::with_size(calc.capacity());
        buf.write_int32(-42).unwrap();
        buf.write_int64(1_234_567_890_123).unwrap();
        buf.write_bool(true).unwrap();
        buf.write_double(3.14159).unwrap();
        buf.write_string("NfGram").unwrap();
        buf.write_byte_array(&long_bytes).unwrap();
        buf.flip();

        assert_eq!(buf.read_int32().unwrap(), -42);
        assert_eq!(buf.read_int64().unwrap(), 1_234_567_890_123);
        assert!(buf.read_bool().unwrap());
        assert!((buf.read_double().unwrap() - 3.14159).abs() < 1e-12);
        assert_eq!(buf.read_string().unwrap(), "NfGram");
        assert_eq!(buf.read_byte_array().unwrap().bytes, long_bytes);
        assert!(!buf.has_remaining());
    }
}
