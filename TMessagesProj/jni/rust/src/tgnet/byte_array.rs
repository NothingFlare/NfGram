//! Rust replacement for `TMessagesProj/jni/tgnet/ByteArray.cpp`.

#[derive(Clone, Debug, PartialEq, Eq, Default)]
pub struct TgByteArray {
    pub bytes: Vec<u8>,
}

impl TgByteArray {
    pub fn new() -> Self {
        Self { bytes: Vec::new() }
    }

    pub fn with_len(len: usize) -> Self {
        Self {
            bytes: vec![0u8; len],
        }
    }

    pub fn from_slice(data: &[u8]) -> Self {
        Self {
            bytes: data.to_vec(),
        }
    }

    pub fn alloc(&mut self, len: usize) {
        self.bytes.clear();
        self.bytes.resize(len, 0);
    }

    pub fn len(&self) -> usize {
        self.bytes.len()
    }

    pub fn is_empty(&self) -> bool {
        self.bytes.is_empty()
    }

    pub fn is_equal_to(&self, other: &Self) -> bool {
        self.bytes == other.bytes
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn byte_array_equality_and_alloc() {
        let a = TgByteArray::from_slice(b"mtproto");
        let mut b = TgByteArray::with_len(7);
        b.bytes.copy_from_slice(b"mtproto");
        assert!(a.is_equal_to(&b));
        b.alloc(3);
        assert_eq!(b.len(), 3);
        assert!(!a.is_equal_to(&b));
    }
}
