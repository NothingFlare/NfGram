//! Pure-Rust RFC 1951 (DEFLATE) + RFC 1952 (GZIP) decompressor with CRC32 verification
//! and output size cap (decompression bomb protection).

const CRC32_TABLE: [u32; 256] = {
    let mut table = [0u32; 256];
    let mut i = 0;
    while i < 256 {
        let mut c = i as u32;
        let mut j = 0;
        while j < 8 {
            if (c & 1) != 0 {
                c = 0xEDB88320 ^ (c >> 1);
            } else {
                c >>= 1;
            }
            j += 1;
        }
        table[i] = c;
        i += 1;
    }
    table
};

pub fn crc32(data: &[u8]) -> u32 {
    let mut crc = 0xFFFF_FFFFu32;
    for &b in data {
        crc = CRC32_TABLE[((crc ^ b as u32) & 0xFF) as usize] ^ (crc >> 8);
    }
    !crc
}

struct BitReader<'a> {
    data: &'a [u8],
    pos: usize,
    bit_buf: u64,
    bit_count: u32,
}

impl<'a> BitReader<'a> {
    fn new(data: &'a [u8], start: usize) -> Self {
        Self {
            data,
            pos: start,
            bit_buf: 0,
            bit_count: 0,
        }
    }

    #[inline]
    fn ensure(&mut self, n: u32) -> bool {
        while self.bit_count < n {
            if self.pos >= self.data.len() {
                return false;
            }
            self.bit_buf |= (self.data[self.pos] as u64) << self.bit_count;
            self.pos += 1;
            self.bit_count += 8;
        }
        true
    }

    #[inline]
    fn read_bits(&mut self, n: u32) -> Option<u32> {
        if n == 0 {
            return Some(0);
        }
        if !self.ensure(n) {
            return None;
        }
        let mask = (1u64 << n) - 1;
        let val = (self.bit_buf & mask) as u32;
        self.bit_buf >>= n;
        self.bit_count -= n;
        Some(val)
    }

    #[inline]
    fn align_byte(&mut self) {
        let drop = self.bit_count & 7;
        self.bit_buf >>= drop;
        self.bit_count -= drop;
    }

    fn read_exact_bytes(&mut self, out: &mut [u8]) -> bool {
        let mut i = 0;
        while i < out.len() && self.bit_count >= 8 {
            out[i] = (self.bit_buf & 0xFF) as u8;
            self.bit_buf >>= 8;
            self.bit_count -= 8;
            i += 1;
        }
        let rem = out.len() - i;
        if rem > 0 {
            if self.pos + rem > self.data.len() {
                return false;
            }
            out[i..].copy_from_slice(&self.data[self.pos..self.pos + rem]);
            self.pos += rem;
        }
        true
    }

    fn byte_pos(&self) -> usize {
        self.pos - ((self.bit_count as usize) / 8)
    }
}

const MAX_BITS: usize = 15;

struct HuffmanTable {
    counts: [u16; MAX_BITS + 1],
    symbols: Vec<u16>,
}

impl HuffmanTable {
    fn from_lengths(lengths: &[u8]) -> Option<Self> {
        let mut counts = [0u16; MAX_BITS + 1];
        for &l in lengths {
            let li = l as usize;
            if li > MAX_BITS {
                return None;
            }
            if li > 0 {
                counts[li] = counts[li].checked_add(1)?;
            }
        }
        // Check over-subscribed / valid Kraft sum (allow single-symbol incomplete trees)
        let mut left = 1i32;
        for bits in 1..=MAX_BITS {
            left <<= 1;
            left -= counts[bits] as i32;
            if left < 0 {
                return None;
            }
        }
        let mut offsets = [0usize; MAX_BITS + 1];
        for bits in 1..MAX_BITS {
            offsets[bits + 1] = offsets[bits] + counts[bits] as usize;
        }
        let total = offsets[MAX_BITS] + counts[MAX_BITS] as usize;
        let mut symbols = vec![0u16; total];
        for (sym, &l) in lengths.iter().enumerate() {
            if l > 0 {
                let idx = offsets[l as usize];
                symbols[idx] = sym as u16;
                offsets[l as usize] += 1;
            }
        }
        Some(Self { counts, symbols })
    }

    #[inline]
    fn decode(&self, br: &mut BitReader<'_>) -> Option<u16> {
        let mut code = 0u32;
        let mut first = 0u32;
        let mut index = 0usize;
        for len in 1..=MAX_BITS {
            let bit = br.read_bits(1)?;
            code |= bit;
            let count = self.counts[len] as u32;
            if code < first + count {
                return self.symbols.get(index + (code - first) as usize).copied();
            }
            index += count as usize;
            first = (first + count) << 1;
            code <<= 1;
        }
        None
    }
}

const LEN_BASE: [usize; 29] = [
    3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131,
    163, 195, 227, 258,
];
const LEN_EXTRA: [u32; 29] = [
    0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0,
];
const DIST_BASE: [usize; 30] = [
    1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537,
    2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
];
const DIST_EXTRA: [u32; 30] = [
    0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13,
    13,
];
const CODE_LEN_ORDER: [usize; 19] = [
    16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15,
];

fn decode_huffman_block(
    br: &mut BitReader<'_>,
    lit_len: &HuffmanTable,
    dist: &HuffmanTable,
    out: &mut Vec<u8>,
    max_out: usize,
) -> bool {
    loop {
        let Some(sym) = lit_len.decode(br) else {
            return false;
        };
        if sym < 256 {
            if out.len() >= max_out {
                return false;
            }
            out.push(sym as u8);
        } else if sym == 256 {
            return true;
        } else {
            let l_idx = (sym - 257) as usize;
            if l_idx >= LEN_BASE.len() {
                return false;
            }
            let Some(lex) = br.read_bits(LEN_EXTRA[l_idx]) else {
                return false;
            };
            let length = LEN_BASE[l_idx] + lex as usize;
            let Some(d_sym) = dist.decode(br) else {
                return false;
            };
            let d_idx = d_sym as usize;
            if d_idx >= DIST_BASE.len() {
                return false;
            }
            let Some(dex) = br.read_bits(DIST_EXTRA[d_idx]) else {
                return false;
            };
            let distance = DIST_BASE[d_idx] + dex as usize;
            if distance == 0 || distance > out.len() || out.len().saturating_add(length) > max_out {
                return false;
            }
            for _ in 0..length {
                let b = out[out.len() - distance];
                out.push(b);
            }
        }
    }
}

fn inflate_raw(data: &[u8], start: usize, max_out: usize) -> Option<(Vec<u8>, usize)> {
    let mut br = BitReader::new(data, start);
    let mut out = Vec::new();
    loop {
        let bfinal = br.read_bits(1)?;
        let btype = br.read_bits(2)?;
        match btype {
            0 => {
                br.align_byte();
                let mut hdr = [0u8; 4];
                if !br.read_exact_bytes(&mut hdr) {
                    return None;
                }
                let len = u16::from_le_bytes([hdr[0], hdr[1]]) as usize;
                let nlen = u16::from_le_bytes([hdr[2], hdr[3]]);
                if (len as u16) != !nlen || out.len().saturating_add(len) > max_out {
                    return None;
                }
                let old_len = out.len();
                out.resize(old_len + len, 0);
                if !br.read_exact_bytes(&mut out[old_len..]) {
                    return None;
                }
            }
            1 => {
                let mut ll_lens = [0u8; 288];
                ll_lens[0..144].fill(8);
                ll_lens[144..256].fill(9);
                ll_lens[256..280].fill(7);
                ll_lens[280..288].fill(8);
                let dist_lens = [5u8; 32];
                let ll = HuffmanTable::from_lengths(&ll_lens)?;
                let dist = HuffmanTable::from_lengths(&dist_lens)?;
                if !decode_huffman_block(&mut br, &ll, &dist, &mut out, max_out) {
                    return None;
                }
            }
            2 => {
                let hlit = br.read_bits(5)? as usize + 257;
                let hdist = br.read_bits(5)? as usize + 1;
                let hclen = br.read_bits(4)? as usize + 4;
                if hlit > 286 || hdist > 30 {
                    return None;
                }
                let mut cl_lens = [0u8; 19];
                for i in 0..hclen {
                    cl_lens[CODE_LEN_ORDER[i]] = br.read_bits(3)? as u8;
                }
                let cl_table = HuffmanTable::from_lengths(&cl_lens)?;
                let total = hlit + hdist;
                let mut lens = vec![0u8; total];
                let mut i = 0;
                while i < total {
                    let sym = cl_table.decode(&mut br)?;
                    match sym {
                        0..=15 => {
                            lens[i] = sym as u8;
                            i += 1;
                        }
                        16 => {
                            if i == 0 {
                                return None;
                            }
                            let rep = br.read_bits(2)? as usize + 3;
                            let prev = lens[i - 1];
                            if i + rep > total {
                                return None;
                            }
                            lens[i..i + rep].fill(prev);
                            i += rep;
                        }
                        17 => {
                            let rep = br.read_bits(3)? as usize + 3;
                            if i + rep > total {
                                return None;
                            }
                            lens[i..i + rep].fill(0);
                            i += rep;
                        }
                        18 => {
                            let rep = br.read_bits(7)? as usize + 11;
                            if i + rep > total {
                                return None;
                            }
                            lens[i..i + rep].fill(0);
                            i += rep;
                        }
                        _ => return None,
                    }
                }
                let ll = HuffmanTable::from_lengths(&lens[..hlit])?;
                let dist = HuffmanTable::from_lengths(&lens[hlit..])?;
                if !decode_huffman_block(&mut br, &ll, &dist, &mut out, max_out) {
                    return None;
                }
            }
            _ => return None,
        }
        if bfinal == 1 {
            br.align_byte();
            return Some((out, br.byte_pos()));
        }
    }
}

/// Decompresses a GZIP (RFC 1952) buffer, verifying CRC32 and ISIZE.
pub fn decompress_gzip(input: &[u8], max_out: usize) -> Option<Vec<u8>> {
    if input.len() < 18 || input[0] != 0x1F || input[1] != 0x8B || input[2] != 8 {
        return None;
    }
    let flg = input[3];
    if (flg & 0xE0) != 0 {
        return None;
    }
    let mut pos = 10usize;
    if (flg & 0x04) != 0 {
        if pos + 2 > input.len() {
            return None;
        }
        let xlen = u16::from_le_bytes([input[pos], input[pos + 1]]) as usize;
        pos = pos.checked_add(2 + xlen)?;
    }
    if (flg & 0x08) != 0 {
        while pos < input.len() && input[pos] != 0 {
            pos += 1;
        }
        pos += 1;
    }
    if (flg & 0x10) != 0 {
        while pos < input.len() && input[pos] != 0 {
            pos += 1;
        }
        pos += 1;
    }
    if (flg & 0x02) != 0 {
        pos = pos.checked_add(2)?;
    }
    if pos + 8 > input.len() {
        return None;
    }
    let (out, end_pos) = inflate_raw(input, pos, max_out)?;
    if end_pos + 8 > input.len() {
        return None;
    }
    let expected_crc = u32::from_le_bytes([
        input[end_pos],
        input[end_pos + 1],
        input[end_pos + 2],
        input[end_pos + 3],
    ]);
    let expected_isize = u32::from_le_bytes([
        input[end_pos + 4],
        input[end_pos + 5],
        input[end_pos + 6],
        input[end_pos + 7],
    ]);
    if crc32(&out) != expected_crc || (out.len() as u32) != expected_isize {
        return None;
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn crc32_matches_ieee_vector() {
        assert_eq!(crc32(b"123456789"), 0xCBF43926);
    }

    #[test]
    fn decompresses_stored_gzip_stream() {
        // Build minimal RFC 1952 gzip with stored RFC 1951 block for b"Hello NfGram!"
        let payload = b"Hello NfGram!";
        let mut gz = vec![0x1F, 0x8B, 0x08, 0x00, 0, 0, 0, 0, 0, 0xFF];
        gz.push(0x01); // BFINAL=1, BTYPE=00 (stored)
        let len = payload.len() as u16;
        gz.extend_from_slice(&len.to_le_bytes());
        gz.extend_from_slice(&(!len).to_le_bytes());
        gz.extend_from_slice(payload);
        gz.extend_from_slice(&crc32(payload).to_le_bytes());
        gz.extend_from_slice(&(payload.len() as u32).to_le_bytes());

        assert_eq!(decompress_gzip(&gz, 1024).as_deref(), Some(payload.as_slice()));
        // Corrupt CRC must fail
        let crc_idx = gz.len() - 5;
        gz[crc_idx] ^= 0xFF;
        assert!(decompress_gzip(&gz, 1024).is_none());
    }

    #[test]
    fn decompresses_fixed_and_dynamic_huffman_gzip_streams() {
        let p1 = b"NfGram Rust GZIP test ".repeat(20);
        let h1 = "1f8b08000000000002fff34b732f4acc55082a2d2e51708ff20c50284905b2fc464507b9280036cd3d33b8010000";
        let g1: Vec<u8> = (0..h1.len() / 2)
            .map(|i| u8::from_str_radix(&h1[i * 2..i * 2 + 2], 16).unwrap())
            .collect();
        assert_eq!(decompress_gzip(&g1, 4096).as_deref(), Some(p1.as_slice()));

        // Enforce decompression bomb cap
        assert!(decompress_gzip(&g1, 100).is_none());

        let mut p2: Vec<u8> = (0..512).map(|i| ((i * 37 + (i >> 2)) & 0xFF) as u8).collect();
        p2.extend_from_slice(&b"ABCDEFGH".repeat(30));
        let h2 = "1f8b08000000000000ff6350f5ca9fbaeb3e8b967fc9ccfd4f38f5422ae71d7ec9671c51b7f8c45b618bd8a615673f89db26b5afb9f45dc631bd67e3b53f8a6ed913b7dd6650f32e98bafb01ab5640e9acfd4fb9f443aae61f79c96f1259b7e4e43b61cbb8e615e73e4bd82677acbdf443d629bd77d3f53f4aee3913b7df6154f3299cb6fb219b7640d9ec034fb90d42ab161c7dc56f1a55bfe4d47b11cbf89695e7be48da2577aebbfc43ce39a377f38dbf4a1eb993b6df6552f7299abee721bb4e60d99c83cfb80dc3aa171c7b2d601addb0f4d40751abf8d655e7bf48d9a774aebff253ce25b36ff3cd7fca1e799377dc65d6f02d9ab1f711bb6e50f99c43cf790cc36b161e7b236816ddb8ecf40731eb84d6d517be4a39a476adbffa4bde25ab7fcbcdff2a9e795376de63d6f42b9eb1ef31876e70c5dc432f788dc26b171d7f23641ed3b8fccc47319bc4b6d517bf493ba4756fb8fa5bc1356bc2d65bff55bdf2a7ecbacfa2e95f3273df134ebde0ca79875ff01947d42e3ef156c822b669f9d94fe23649ed6b2e7e97714cebd978edb7a25bf6846db71954bd0ba6ee7ac0aae55f3a6bff132efd90caf9475ef29944d62d3ef94ed822ae79c5d9cf12b6491d6b2f7d97754aefd974fd8fa27bcec46d7718d5bc0ba7ed7ec0a61d503afbc0532e83d0aaf9475ff19b44d52f39f95ec432ae65e5b9cf9276c91deb2eff9075cee8dd74e3af927beea4ed7798d47d0aa7ef79c8a6135836fbe0336e83b0ea05475f0b9846393a39bbb8bab97b8c141a001cd84fddf0020000";
        let g2: Vec<u8> = (0..h2.len() / 2)
            .map(|i| u8::from_str_radix(&h2[i * 2..i * 2 + 2], 16).unwrap())
            .collect();
        assert_eq!(decompress_gzip(&g2, 4096).as_deref(), Some(p2.as_slice()));
    }
}
