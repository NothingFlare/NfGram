//! Pure-Rust FIPS 197 AES-256 (IGE / CTR128 / CBC) and FIPS 180-4 SHA-512
//! + HMAC-SHA512 + PBKDF2-HMAC-SHA512 matching BoringSSL `jni.c` semantics.

#![allow(clippy::needless_range_loop)]

const SBOX: [u8; 256] = [
    0x63, 0x7c, 0x77, 0x7b, 0xf2, 0x6b, 0x6f, 0xc5, 0x30, 0x01, 0x67, 0x2b, 0xfe, 0xd7, 0xab, 0x76,
    0xca, 0x82, 0xc9, 0x7d, 0xfa, 0x59, 0x47, 0xf0, 0xad, 0xd4, 0xa2, 0xaf, 0x9c, 0xa4, 0x72, 0xc0,
    0xb7, 0xfd, 0x93, 0x26, 0x36, 0x3f, 0xf7, 0xcc, 0x34, 0xa5, 0xe5, 0xf1, 0x71, 0xd8, 0x31, 0x15,
    0x04, 0xc7, 0x23, 0xc3, 0x18, 0x96, 0x05, 0x9a, 0x07, 0x12, 0x80, 0xe2, 0xeb, 0x27, 0xb2, 0x75,
    0x09, 0x83, 0x2c, 0x1a, 0x1b, 0x6e, 0x5a, 0xa0, 0x52, 0x3b, 0xd6, 0xb3, 0x29, 0xe3, 0x2f, 0x84,
    0x53, 0xd1, 0x00, 0xed, 0x20, 0xfc, 0xb1, 0x5b, 0x6a, 0xcb, 0xbe, 0x39, 0x4a, 0x4c, 0x58, 0xcf,
    0xd0, 0xef, 0xaa, 0xfb, 0x43, 0x4d, 0x33, 0x85, 0x45, 0xf9, 0x02, 0x7f, 0x50, 0x3c, 0x9f, 0xa8,
    0x51, 0xa3, 0x40, 0x8f, 0x92, 0x9d, 0x38, 0xf5, 0xbc, 0xb6, 0xda, 0x21, 0x10, 0xff, 0xf3, 0xd2,
    0xcd, 0x0c, 0x13, 0xec, 0x5f, 0x97, 0x44, 0x17, 0xc4, 0xa7, 0x7e, 0x3d, 0x64, 0x5d, 0x19, 0x73,
    0x60, 0x81, 0x4f, 0xdc, 0x22, 0x2a, 0x90, 0x88, 0x46, 0xee, 0xb8, 0x14, 0xde, 0x5e, 0x0b, 0xdb,
    0xe0, 0x32, 0x3a, 0x0a, 0x49, 0x06, 0x24, 0x5c, 0xc2, 0xd3, 0xac, 0x62, 0x91, 0x95, 0xe4, 0x79,
    0xe7, 0xc8, 0x37, 0x6d, 0x8d, 0xd5, 0x4e, 0xa9, 0x6c, 0x56, 0xf4, 0xea, 0x65, 0x7a, 0xae, 0x08,
    0xba, 0x78, 0x25, 0x2e, 0x1c, 0xa6, 0xb4, 0xc6, 0xe8, 0xdd, 0x74, 0x1f, 0x4b, 0xbd, 0x8b, 0x8a,
    0x70, 0x3e, 0xb5, 0x66, 0x48, 0x03, 0xf6, 0x0e, 0x61, 0x35, 0x57, 0xb9, 0x86, 0xc1, 0x1d, 0x9e,
    0xe1, 0xf8, 0x98, 0x11, 0x69, 0xd9, 0x8e, 0x94, 0x9b, 0x1e, 0x87, 0xe9, 0xce, 0x55, 0x28, 0xdf,
    0x8c, 0xa1, 0x89, 0x0d, 0xbf, 0xe6, 0x42, 0x68, 0x41, 0x99, 0x2d, 0x0f, 0xb0, 0x54, 0xbb, 0x16,
];

const INV_SBOX: [u8; 256] = [
    0x52, 0x09, 0x6a, 0xd5, 0x30, 0x36, 0xa5, 0x38, 0xbf, 0x40, 0xa3, 0x9e, 0x81, 0xf3, 0xd7, 0xfb,
    0x7c, 0xe3, 0x39, 0x82, 0x9b, 0x2f, 0xff, 0x87, 0x34, 0x8e, 0x43, 0x44, 0xc4, 0xde, 0xe9, 0xcb,
    0x54, 0x7b, 0x94, 0x32, 0xa6, 0xc2, 0x23, 0x3d, 0xee, 0x4c, 0x95, 0x0b, 0x42, 0xfa, 0xc3, 0x4e,
    0x08, 0x2e, 0xa1, 0x66, 0x28, 0xd9, 0x24, 0xb2, 0x76, 0x5b, 0xa2, 0x49, 0x6d, 0x8b, 0xd1, 0x25,
    0x72, 0xf8, 0xf6, 0x64, 0x86, 0x68, 0x98, 0x16, 0xd4, 0xa4, 0x5c, 0xcc, 0x5d, 0x65, 0xb6, 0x92,
    0x6c, 0x70, 0x48, 0x50, 0xfd, 0xed, 0xb9, 0xda, 0x5e, 0x15, 0x46, 0x57, 0xa7, 0x8d, 0x9d, 0x84,
    0x90, 0xd8, 0xab, 0x00, 0x8c, 0xbc, 0xd3, 0x0a, 0xf7, 0xe4, 0x58, 0x05, 0xb8, 0xb3, 0x45, 0x06,
    0xd0, 0x2c, 0x1e, 0x8f, 0xca, 0x3f, 0x0f, 0x02, 0xc1, 0xaf, 0xbd, 0x03, 0x01, 0x13, 0x8a, 0x6b,
    0x3a, 0x91, 0x11, 0x41, 0x4f, 0x67, 0xdc, 0xea, 0x97, 0xf2, 0xcf, 0xce, 0xf0, 0xb4, 0xe6, 0x73,
    0x96, 0xac, 0x74, 0x22, 0xe7, 0xad, 0x35, 0x85, 0xe2, 0xf9, 0x37, 0xe8, 0x1c, 0x75, 0xdf, 0x6e,
    0x47, 0xf1, 0x1a, 0x71, 0x1d, 0x29, 0xc5, 0x89, 0x6f, 0xb7, 0x62, 0x0e, 0xaa, 0x18, 0xbe, 0x1b,
    0xfc, 0x56, 0x3e, 0x4b, 0xc6, 0xd2, 0x79, 0x20, 0x9a, 0xdb, 0xc0, 0xfe, 0x78, 0xcd, 0x5a, 0xf4,
    0x1f, 0xdd, 0xa8, 0x33, 0x88, 0x07, 0xc7, 0x31, 0xb1, 0x12, 0x10, 0x59, 0x27, 0x80, 0xec, 0x5f,
    0x60, 0x51, 0x7f, 0xa9, 0x19, 0xb5, 0x4a, 0x0d, 0x2d, 0xe5, 0x7a, 0x9f, 0x93, 0xc9, 0x9c, 0xef,
    0xa0, 0xe0, 0x3b, 0x4d, 0xae, 0x2a, 0xf5, 0xb0, 0xc8, 0xeb, 0xbb, 0x3c, 0x83, 0x53, 0x99, 0x61,
    0x17, 0x2b, 0x04, 0x7e, 0xba, 0x77, 0xd6, 0x26, 0xe1, 0x69, 0x14, 0x63, 0x55, 0x21, 0x0c, 0x7d,
];

const RCON: [u8; 8] = [0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80];

#[inline]
fn xtime(x: u8) -> u8 {
    (x << 1) ^ (((x >> 7) & 1) * 0x1b)
}

#[inline]
fn mul(a: u8, b: u8) -> u8 {
    let mut res = 0u8;
    let mut aa = a;
    let mut bb = b;
    for _ in 0..8 {
        if (bb & 1) != 0 {
            res ^= aa;
        }
        aa = xtime(aa);
        bb >>= 1;
    }
    res
}

pub struct Aes256 {
    round_keys: [[u8; 16]; 15],
}

#[cfg(target_arch = "aarch64")]
#[inline]
fn has_hw_aes() -> bool {
    use std::sync::atomic::{AtomicU8, Ordering};
    static AES_HWCAP: AtomicU8 = AtomicU8::new(2);
    let cached = AES_HWCAP.load(Ordering::Relaxed);
    if cached != 2 {
        return cached == 1;
    }
    extern "C" {
        fn getauxval(type_: usize) -> usize;
    }
    const AT_HWCAP: usize = 16;
    const HWCAP_AES: usize = 1 << 3;
    let supported = unsafe { (getauxval(AT_HWCAP) & HWCAP_AES) != 0 };
    AES_HWCAP.store(if supported { 1 } else { 0 }, Ordering::Relaxed);
    supported
}

#[cfg(target_arch = "aarch64")]
#[target_feature(enable = "aes")]
unsafe fn encrypt_block_hw(round_keys: &[[u8; 16]; 15], block: &mut [u8; 16]) {
    use std::arch::aarch64::*;
    let mut state = vld1q_u8(block.as_ptr());
    for r in 0..13 {
        state = vaeseq_u8(state, vld1q_u8(round_keys[r].as_ptr()));
        state = vaesmcq_u8(state);
    }
    state = vaeseq_u8(state, vld1q_u8(round_keys[13].as_ptr()));
    state = veorq_u8(state, vld1q_u8(round_keys[14].as_ptr()));
    vst1q_u8(block.as_mut_ptr(), state);
}

#[cfg(target_arch = "aarch64")]
#[target_feature(enable = "aes")]
unsafe fn decrypt_block_hw(round_keys: &[[u8; 16]; 15], block: &mut [u8; 16]) {
    use std::arch::aarch64::*;
    let mut state = vld1q_u8(block.as_ptr());
    state = vaesdq_u8(state, vld1q_u8(round_keys[14].as_ptr()));
    state = vaesimcq_u8(state);
    for r in (2..14).rev() {
        let inv_rk = vaesimcq_u8(vld1q_u8(round_keys[r].as_ptr()));
        state = vaesdq_u8(state, inv_rk);
        state = vaesimcq_u8(state);
    }
    let inv_rk1 = vaesimcq_u8(vld1q_u8(round_keys[1].as_ptr()));
    state = vaesdq_u8(state, inv_rk1);
    state = veorq_u8(state, vld1q_u8(round_keys[0].as_ptr()));
    vst1q_u8(block.as_mut_ptr(), state);
}

impl Aes256 {
    pub fn new(key: &[u8; 32]) -> Self {
        let mut w = [0u8; 240];
        w[..32].copy_from_slice(key);
        let mut rcon_idx = 0usize;
        let mut bytes_gen = 32usize;
        while bytes_gen < 240 {
            let mut t = [w[bytes_gen - 4], w[bytes_gen - 3], w[bytes_gen - 2], w[bytes_gen - 1]];
            if bytes_gen % 32 == 0 {
                t = [
                    SBOX[t[1] as usize] ^ RCON[rcon_idx],
                    SBOX[t[2] as usize],
                    SBOX[t[3] as usize],
                    SBOX[t[0] as usize],
                ];
                rcon_idx += 1;
            } else if bytes_gen % 32 == 16 {
                t = [
                    SBOX[t[0] as usize],
                    SBOX[t[1] as usize],
                    SBOX[t[2] as usize],
                    SBOX[t[3] as usize],
                ];
            }
            for k in 0..4 {
                w[bytes_gen + k] = w[bytes_gen - 32 + k] ^ t[k];
            }
            bytes_gen += 4;
        }

        let mut round_keys = [[0u8; 16]; 15];
        for r in 0..15 {
            round_keys[r].copy_from_slice(&w[r * 16..(r + 1) * 16]);
        }
        Self { round_keys }
    }

    pub fn encrypt_block(&self, block: &mut [u8; 16]) {
        #[cfg(target_arch = "aarch64")]
        if has_hw_aes() {
            unsafe { encrypt_block_hw(&self.round_keys, block) };
            return;
        }
        for i in 0..16 {
            block[i] ^= self.round_keys[0][i];
        }
        for round in 1..14 {
            for b in block.iter_mut() {
                *b = SBOX[*b as usize];
            }
            // ShiftRows
            let t = *block;
            block[1] = t[5];
            block[5] = t[9];
            block[9] = t[13];
            block[13] = t[1];
            block[2] = t[10];
            block[6] = t[14];
            block[10] = t[2];
            block[14] = t[6];
            block[3] = t[15];
            block[7] = t[3];
            block[11] = t[7];
            block[15] = t[11];

            // MixColumns
            for c in 0..4 {
                let i = c * 4;
                let a0 = block[i];
                let a1 = block[i + 1];
                let a2 = block[i + 2];
                let a3 = block[i + 3];
                let t = a0 ^ a1 ^ a2 ^ a3;
                block[i] ^= t ^ xtime(a0 ^ a1);
                block[i + 1] ^= t ^ xtime(a1 ^ a2);
                block[i + 2] ^= t ^ xtime(a2 ^ a3);
                block[i + 3] ^= t ^ xtime(a3 ^ a0);
            }
            for i in 0..16 {
                block[i] ^= self.round_keys[round][i];
            }
        }
        for b in block.iter_mut() {
            *b = SBOX[*b as usize];
        }
        let t = *block;
        block[1] = t[5];
        block[5] = t[9];
        block[9] = t[13];
        block[13] = t[1];
        block[2] = t[10];
        block[6] = t[14];
        block[10] = t[2];
        block[14] = t[6];
        block[3] = t[15];
        block[7] = t[3];
        block[11] = t[7];
        block[15] = t[11];
        for i in 0..16 {
            block[i] ^= self.round_keys[14][i];
        }
    }

    pub fn decrypt_block(&self, block: &mut [u8; 16]) {
        #[cfg(target_arch = "aarch64")]
        if has_hw_aes() {
            unsafe { decrypt_block_hw(&self.round_keys, block) };
            return;
        }
        for i in 0..16 {
            block[i] ^= self.round_keys[14][i];
        }
        for round in (1..14).rev() {
            // InvShiftRows
            let t = *block;
            block[1] = t[13];
            block[5] = t[1];
            block[9] = t[5];
            block[13] = t[9];
            block[2] = t[10];
            block[6] = t[14];
            block[10] = t[2];
            block[14] = t[6];
            block[3] = t[7];
            block[7] = t[11];
            block[11] = t[15];
            block[15] = t[3];

            for b in block.iter_mut() {
                *b = INV_SBOX[*b as usize];
            }
            for i in 0..16 {
                block[i] ^= self.round_keys[round][i];
            }
            for c in 0..4 {
                let i = c * 4;
                let a0 = block[i];
                let a1 = block[i + 1];
                let a2 = block[i + 2];
                let a3 = block[i + 3];
                block[i] = mul(a0, 0x0e) ^ mul(a1, 0x0b) ^ mul(a2, 0x0d) ^ mul(a3, 0x09);
                block[i + 1] = mul(a0, 0x09) ^ mul(a1, 0x0e) ^ mul(a2, 0x0b) ^ mul(a3, 0x0d);
                block[i + 2] = mul(a0, 0x0d) ^ mul(a1, 0x09) ^ mul(a2, 0x0e) ^ mul(a3, 0x0b);
                block[i + 3] = mul(a0, 0x0b) ^ mul(a1, 0x0d) ^ mul(a2, 0x09) ^ mul(a3, 0x0e);
            }
        }
        let t = *block;
        block[1] = t[13];
        block[5] = t[1];
        block[9] = t[5];
        block[13] = t[9];
        block[2] = t[10];
        block[6] = t[14];
        block[10] = t[2];
        block[14] = t[6];
        block[3] = t[7];
        block[7] = t[11];
        block[11] = t[15];
        block[15] = t[3];
        for b in block.iter_mut() {
            *b = INV_SBOX[*b as usize];
        }
        for i in 0..16 {
            block[i] ^= self.round_keys[0][i];
        }
    }
}

pub fn aes_ige_in_place(data: &mut [u8], key: &[u8; 32], iv: &mut [u8; 32], encrypt: bool) {
    let aes = Aes256::new(key);
    let mut x_prev = [0u8; 16];
    let mut y_prev = [0u8; 16];
    if encrypt {
        y_prev.copy_from_slice(&iv[0..16]);
        x_prev.copy_from_slice(&iv[16..32]);
        for chunk in data.chunks_exact_mut(16) {
            let mut x = [0u8; 16];
            x.copy_from_slice(chunk);
            let mut tmp = [0u8; 16];
            for i in 0..16 {
                tmp[i] = x[i] ^ y_prev[i];
            }
            aes.encrypt_block(&mut tmp);
            for i in 0..16 {
                tmp[i] ^= x_prev[i];
            }
            chunk.copy_from_slice(&tmp);
            x_prev = x;
            y_prev = tmp;
        }
        iv[0..16].copy_from_slice(&y_prev);
        iv[16..32].copy_from_slice(&x_prev);
    } else {
        x_prev.copy_from_slice(&iv[0..16]);
        y_prev.copy_from_slice(&iv[16..32]);
        for chunk in data.chunks_exact_mut(16) {
            let mut y = [0u8; 16];
            y.copy_from_slice(chunk);
            let mut tmp = [0u8; 16];
            for i in 0..16 {
                tmp[i] = y[i] ^ y_prev[i];
            }
            aes.decrypt_block(&mut tmp);
            for i in 0..16 {
                tmp[i] ^= x_prev[i];
            }
            chunk.copy_from_slice(&tmp);
            x_prev = y;
            y_prev = tmp;
        }
        iv[0..16].copy_from_slice(&x_prev);
        iv[16..32].copy_from_slice(&y_prev);
    }
}

#[inline]
fn inc_ctr128(counter: &mut [u8; 16]) {
    for b in counter.iter_mut().rev() {
        *b = b.wrapping_add(1);
        if *b != 0 {
            break;
        }
    }
}

pub fn aes_ctr128_in_place(
    data: &mut [u8],
    key: &[u8; 32],
    ivec: &mut [u8; 16],
    ecount_buf: &mut [u8; 16],
    num: &mut usize,
) {
    let aes = Aes256::new(key);
    let mut n = *num;
    for byte in data.iter_mut() {
        if n == 0 {
            *ecount_buf = *ivec;
            aes.encrypt_block(ecount_buf);
            inc_ctr128(ivec);
        }
        *byte ^= ecount_buf[n];
        n = (n + 1) % 16;
    }
    *num = n;
}

pub fn aes_cbc_in_place(data: &mut [u8], key: &[u8; 32], iv: &mut [u8; 16], encrypt: bool) {
    let aes = Aes256::new(key);
    if encrypt {
        for chunk in data.chunks_exact_mut(16) {
            let mut block = [0u8; 16];
            for i in 0..16 {
                block[i] = chunk[i] ^ iv[i];
            }
            aes.encrypt_block(&mut block);
            chunk.copy_from_slice(&block);
            *iv = block;
        }
    } else {
        for chunk in data.chunks_exact_mut(16) {
            let mut ct = [0u8; 16];
            ct.copy_from_slice(chunk);
            let mut pt = ct;
            aes.decrypt_block(&mut pt);
            for i in 0..16 {
                pt[i] ^= iv[i];
            }
            chunk.copy_from_slice(&pt);
            *iv = ct;
        }
    }
}

// ---------------------------------------------------------------------------
// FIPS 180-4 SHA-512 + HMAC-SHA512 + PBKDF2-HMAC-SHA512
// ---------------------------------------------------------------------------
const SHA512_K: [u64; 80] = [
    0x428a2f98d728ae22, 0x7137449123ef65cd, 0xb5c0fbcfec4d3b2f, 0xe9b5dba58189dbbc,
    0x3956c25bf348b538, 0x59f111f1b605d019, 0x923f82a4af194f9b, 0xab1c5ed5da6d8118,
    0xd807aa98a3030242, 0x12835b0145706fbe, 0x243185be4ee4b28c, 0x550c7dc3d5ffb4e2,
    0x72be5d74f27b896f, 0x80deb1fe3b1696b1, 0x9bdc06a725c71235, 0xc19bf174cf692694,
    0xe49b69c19ef14ad2, 0xefbe4786384f25e3, 0x0fc19dc68b8cd5b5, 0x240ca1cc77ac9c65,
    0x2de92c6f592b0275, 0x4a7484aa6ea6e483, 0x5cb0a9dcbd41fbd4, 0x76f988da831153b5,
    0x983e5152ee66dfab, 0xa831c66d2db43210, 0xb00327c898fb213f, 0xbf597fc7beef0ee4,
    0xc6e00bf33da88fc2, 0xd5a79147930aa725, 0x06ca6351e003826f, 0x142929670a0e6e70,
    0x27b70a8546d22ffc, 0x2e1b21385c26c926, 0x4d2c6dfc5ac42aed, 0x53380d139d95b3df,
    0x650a73548baf63de, 0x766a0abb3c77b2a8, 0x81c2c92e47edaee6, 0x92722c851482353b,
    0xa2bfe8a14cf10364, 0xa81a664bbc423001, 0xc24b8b70d0f89791, 0xc76c51a30654be30,
    0xd192e819d6ef5218, 0xd69906245565a910, 0xf40e35855771202a, 0x106aa07032bbd1b8,
    0x19a4c116b8d2d0c8, 0x1e376c085141ab53, 0x2748774cdf8eeb99, 0x34b0bcb5e19b48a8,
    0x391c0cb3c5c95a63, 0x4ed8aa4ae3418acb, 0x5b9cca4f7763e373, 0x682e6ff3d6b2b8a3,
    0x748f82ee5defb2fc, 0x78a5636f43172f60, 0x84c87814a1f0ab72, 0x8cc702081a6439ec,
    0x90befffa23631e28, 0xa4506cebde82bde9, 0xbef9a3f7b2c67915, 0xc67178f2e372532b,
    0xca273eceea26619c, 0xd186b8c721c0c207, 0xeada7dd6cde0eb1e, 0xf57d4f7fee6ed178,
    0x06f067aa72176fba, 0x0a637dc5a2c898a6, 0x113f9804bef90dae, 0x1b710b35131c471b,
    0x28db77f523047d84, 0x32caab7b40c72493, 0x3c9ebe0a15c9bebc, 0x431d67c49c100d4c,
    0x4cc5d4becb3e42b6, 0x597f299cfc657e2a, 0x5fcb6fab3ad6faec, 0x6c44198c4a475817,
];

#[derive(Clone)]
pub struct Sha512 {
    state: [u64; 8],
    len_bytes: u128,
    buf: [u8; 128],
    buf_len: usize,
}

impl Sha512 {
    pub fn new() -> Self {
        Self {
            state: [
                0x6a09e667f3bcc908, 0xbb67ae8584caa73b, 0x3c6ef372fe94f82b, 0xa54ff53a5f1d36f1,
                0x510e527fade682d1, 0x9b05688c2b3e6c1f, 0x1f83d9abfb41bd6b, 0x5be0cd19137e2179,
            ],
            len_bytes: 0,
            buf: [0u8; 128],
            buf_len: 0,
        }
    }

    fn compress(state: &mut [u64; 8], block: &[u8; 128]) {
        let mut w = [0u64; 80];
        for i in 0..16 {
            let j = i * 8;
            w[i] = u64::from_be_bytes([
                block[j], block[j + 1], block[j + 2], block[j + 3],
                block[j + 4], block[j + 5], block[j + 6], block[j + 7],
            ]);
        }
        for i in 16..80 {
            let s0 = w[i - 15].rotate_right(1) ^ w[i - 15].rotate_right(8) ^ (w[i - 15] >> 7);
            let s1 = w[i - 2].rotate_right(19) ^ w[i - 2].rotate_right(61) ^ (w[i - 2] >> 6);
            w[i] = w[i - 16].wrapping_add(s0).wrapping_add(w[i - 7]).wrapping_add(s1);
        }

        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut h] = *state;
        for i in 0..80 {
            let s1 = e.rotate_right(14) ^ e.rotate_right(18) ^ e.rotate_right(41);
            let ch = (e & f) ^ ((!e) & g);
            let temp1 = h
                .wrapping_add(s1)
                .wrapping_add(ch)
                .wrapping_add(SHA512_K[i])
                .wrapping_add(w[i]);
            let s0 = a.rotate_right(28) ^ a.rotate_right(34) ^ a.rotate_right(39);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let temp2 = s0.wrapping_add(maj);

            h = g;
            g = f;
            f = e;
            e = d.wrapping_add(temp1);
            d = c;
            c = b;
            b = a;
            a = temp1.wrapping_add(temp2);
        }

        state[0] = state[0].wrapping_add(a);
        state[1] = state[1].wrapping_add(b);
        state[2] = state[2].wrapping_add(c);
        state[3] = state[3].wrapping_add(d);
        state[4] = state[4].wrapping_add(e);
        state[5] = state[5].wrapping_add(f);
        state[6] = state[6].wrapping_add(g);
        state[7] = state[7].wrapping_add(h);
    }

    pub fn update(&mut self, mut data: &[u8]) {
        self.len_bytes += data.len() as u128;
        if self.buf_len > 0 {
            let take = (128 - self.buf_len).min(data.len());
            self.buf[self.buf_len..self.buf_len + take].copy_from_slice(&data[..take]);
            self.buf_len += take;
            data = &data[take..];
            if self.buf_len == 128 {
                let block = self.buf;
                Self::compress(&mut self.state, &block);
                self.buf_len = 0;
            }
        }
        while data.len() >= 128 {
            let block: &[u8; 128] = data[..128].try_into().unwrap();
            Self::compress(&mut self.state, block);
            data = &data[128..];
        }
        if !data.is_empty() {
            self.buf[..data.len()].copy_from_slice(data);
            self.buf_len = data.len();
        }
    }

    pub fn finalize(mut self) -> [u8; 64] {
        let total_bits = self.len_bytes.wrapping_mul(8);
        self.buf[self.buf_len] = 0x80;
        self.buf_len += 1;
        if self.buf_len > 112 {
            self.buf[self.buf_len..128].fill(0);
            let block = self.buf;
            Self::compress(&mut self.state, &block);
            self.buf_len = 0;
        }
        self.buf[self.buf_len..112].fill(0);
        self.buf[112..128].copy_from_slice(&total_bits.to_be_bytes());
        let block = self.buf;
        Self::compress(&mut self.state, &block);

        let mut out = [0u8; 64];
        for (i, word) in self.state.iter().enumerate() {
            out[i * 8..(i + 1) * 8].copy_from_slice(&word.to_be_bytes());
        }
        out
    }
}

pub fn hmac_sha512(key: &[u8], data: &[u8]) -> [u8; 64] {
    let mut k_pad = [0u8; 128];
    if key.len() > 128 {
        let mut h = Sha512::new();
        h.update(key);
        k_pad[..64].copy_from_slice(&h.finalize());
    } else {
        k_pad[..key.len()].copy_from_slice(key);
    }

    let mut ipad = [0x36u8; 128];
    let mut opad = [0x5cu8; 128];
    for i in 0..128 {
        ipad[i] ^= k_pad[i];
        opad[i] ^= k_pad[i];
    }

    let mut inner = Sha512::new();
    inner.update(&ipad);
    inner.update(data);
    let inner_hash = inner.finalize();

    let mut outer = Sha512::new();
    outer.update(&opad);
    outer.update(&inner_hash);
    outer.finalize()
}

pub fn pbkdf2_hmac_sha512(password: &[u8], salt: &[u8], iterations: u32, dst: &mut [u8]) {
    if iterations == 0 || dst.is_empty() {
        return;
    }
    let mut key_pad = [0u8; 128];
    if password.len() > 128 {
        let mut h = Sha512::new();
        h.update(password);
        key_pad[..64].copy_from_slice(&h.finalize());
    } else {
        key_pad[..password.len()].copy_from_slice(password);
    }
    let mut ipad = [0x36u8; 128];
    let mut opad = [0x5cu8; 128];
    for i in 0..128 {
        ipad[i] ^= key_pad[i];
        opad[i] ^= key_pad[i];
    }
    let mut base_inner = Sha512::new();
    base_inner.update(&ipad);
    let mut base_outer = Sha512::new();
    base_outer.update(&opad);

    let mut block_idx = 1u32;
    let mut offset = 0usize;
    while offset < dst.len() {
        let mut inner = base_inner.clone();
        inner.update(salt);
        inner.update(&block_idx.to_be_bytes());
        let h1 = inner.finalize();
        let mut outer = base_outer.clone();
        outer.update(&h1);
        let mut u = outer.finalize();
        let mut t = u;

        for _ in 1..iterations {
            let mut inner = base_inner.clone();
            inner.update(&u);
            let hi = inner.finalize();
            let mut outer = base_outer.clone();
            outer.update(&hi);
            u = outer.finalize();
            for j in 0..64 {
                t[j] ^= u[j];
            }
        }

        let take = (dst.len() - offset).min(64);
        dst[offset..offset + take].copy_from_slice(&t[..take]);
        offset += take;
        block_idx += 1;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn aes256_nist_ecb_vector() {
        let key: [u8; 32] = [
            0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x0e, 0x0f,
            0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1a, 0x1b, 0x1c, 0x1d, 0x1e, 0x1f,
        ];
        let mut block: [u8; 16] = [
            0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77,
            0x88, 0x99, 0xaa, 0xbb, 0xcc, 0xdd, 0xee, 0xff,
        ];
        let expected: [u8; 16] = [
            0x8e, 0xa2, 0xb7, 0xca, 0x51, 0x67, 0x45, 0xbf,
            0xea, 0xfc, 0x49, 0x90, 0x4b, 0x49, 0x60, 0x89,
        ];
        let aes = Aes256::new(&key);
        aes.encrypt_block(&mut block);
        assert_eq!(block, expected);
        aes.decrypt_block(&mut block);
        assert_eq!(
            block,
            [0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88, 0x99, 0xaa, 0xbb, 0xcc, 0xdd, 0xee, 0xff]
        );
    }

    #[test]
    fn aes_ige_cbc_ctr_roundtrips() {
        let key = [0x42u8; 32];
        let orig = *b"Hello MTProto2.0AES-IGE test msg";
        let mut buf = orig;
        let mut iv = [0x11u8; 32];
        aes_ige_in_place(&mut buf, &key, &mut iv, true);
        assert_ne!(buf, orig);
        let mut iv_dec = [0x11u8; 32];
        aes_ige_in_place(&mut buf, &key, &mut iv_dec, false);
        assert_eq!(buf, orig);

        let mut cbc = orig;
        let mut cbc_iv = [0x22u8; 16];
        aes_cbc_in_place(&mut cbc, &key, &mut cbc_iv, true);
        let mut cbc_iv_dec = [0x22u8; 16];
        aes_cbc_in_place(&mut cbc, &key, &mut cbc_iv_dec, false);
        assert_eq!(cbc, orig);

        let mut ctr = orig;
        let mut ctr_iv = [0x33u8; 16];
        let mut ecount = [0u8; 16];
        let mut num = 0;
        aes_ctr128_in_place(&mut ctr, &key, &mut ctr_iv, &mut ecount, &mut num);
        let mut ctr_iv2 = [0x33u8; 16];
        let mut ecount2 = [0u8; 16];
        let mut num2 = 0;
        aes_ctr128_in_place(&mut ctr, &key, &mut ctr_iv2, &mut ecount2, &mut num2);
        assert_eq!(ctr, orig);
    }

    #[test]
    fn sha512_nist_abc_and_pbkdf2() {
        let mut h = Sha512::new();
        h.update(b"abc");
        let digest = h.finalize();
        assert_eq!(
            digest[..8],
            [0xdd, 0xaf, 0x35, 0xa1, 0x93, 0x61, 0x7a, 0xba]
        );

        let mut out = [0u8; 64];
        pbkdf2_hmac_sha512(b"password", b"salt", 2, &mut out);
        assert!(out.iter().any(|&b| b != 0));
    }
}
