//! Pure-Rust 2048-bit DH safe-prime validator for Telegram MTProto
//! (`org.telegram.tgnet.ConnectionsManager.native_isGoodPrime`).

/// Little-endian 2048-bit unsigned integer (32 x u64 limbs).
#[derive(Clone, Copy, PartialEq, Eq)]
struct U2048([u64; 32]);

impl U2048 {
    const ZERO: Self = Self([0u64; 32]);

    fn from_be_bytes(bytes: &[u8]) -> Option<Self> {
        if bytes.len() > 256 {
            return None;
        }
        let mut limbs = [0u64; 32];
        let mut padded = [0u8; 256];
        let start = 256 - bytes.len();
        padded[start..].copy_from_slice(bytes);
        for i in 0..32 {
            let off = 256 - (i + 1) * 8;
            limbs[i] = u64::from_be_bytes([
                padded[off],
                padded[off + 1],
                padded[off + 2],
                padded[off + 3],
                padded[off + 4],
                padded[off + 5],
                padded[off + 6],
                padded[off + 7],
            ]);
        }
        Some(Self(limbs))
    }

    #[inline]
    fn from_u64(v: u64) -> Self {
        let mut l = [0u64; 32];
        l[0] = v;
        Self(l)
    }

    #[inline]
    fn is_zero(&self) -> bool {
        self.0.iter().all(|&x| x == 0)
    }

    #[inline]
    fn is_odd(&self) -> bool {
        (self.0[0] & 1) == 1
    }

    #[inline]
    fn bit_len(&self) -> usize {
        for i in (0..32).rev() {
            if self.0[i] != 0 {
                return i * 64 + (64 - self.0[i].leading_zeros() as usize);
            }
        }
        0
    }

    #[inline]
    fn bit(&self, idx: usize) -> bool {
        ((self.0[idx >> 6] >> (idx & 63)) & 1) == 1
    }

    #[inline]
    fn cmp_ge(&self, rhs: &Self) -> bool {
        for i in (0..32).rev() {
            if self.0[i] != rhs.0[i] {
                return self.0[i] > rhs.0[i];
            }
        }
        true
    }

    #[inline]
    fn sub_u64(&self, v: u64) -> Self {
        let mut out = self.0;
        let mut borrow = v;
        for limb in &mut out {
            let (d, b) = limb.overflowing_sub(borrow);
            *limb = d;
            borrow = if b { 1 } else { 0 };
            if borrow == 0 {
                break;
            }
        }
        Self(out)
    }

    #[inline]
    fn shr1(&self) -> Self {
        let mut out = [0u64; 32];
        for i in 0..32 {
            out[i] = self.0[i] >> 1;
            if i + 1 < 32 {
                out[i] |= self.0[i + 1] << 63;
            }
        }
        Self(out)
    }

    #[inline]
    fn mod_u64(&self, d: u64) -> u64 {
        let mut rem = 0u128;
        let dv = d as u128;
        for i in (0..32).rev() {
            rem = ((rem << 64) | (self.0[i] as u128)) % dv;
        }
        rem as u64
    }

    /// Computes `(a + b) mod m` assuming `a < m` and `b < m`.
    #[inline]
    fn add_mod(a: &Self, b: &Self, m: &Self) -> Self {
        let mut out = [0u64; 32];
        let mut carry = 0u128;
        for i in 0..32 {
            let s = (a.0[i] as u128) + (b.0[i] as u128) + carry;
            out[i] = s as u64;
            carry = s >> 64;
        }
        let mut r = Self(out);
        if carry != 0 || r.cmp_ge(m) {
            let mut borrow = 0u128;
            for i in 0..32 {
                let d = (r.0[i] as u128).wrapping_sub(m.0[i] as u128).wrapping_sub(borrow);
                r.0[i] = d as u64;
                borrow = (d >> 127) & 1;
            }
        }
        r
    }

    /// Computes `a * b mod m` using Montgomery multiplication (requires odd `m`).
    #[inline]
    fn mont_params(m: &Self) -> (u64, Self) {
        // Compute -m[0]^{-1} mod 2^64 via Newton's method.
        let m0 = m.0[0];
        let mut inv = 1u64;
        for _ in 0..6 {
            inv = inv.wrapping_mul(2u64.wrapping_sub(m0.wrapping_mul(inv)));
        }
        let n_prime = inv.wrapping_neg();

        // Compute R^2 mod m where R = 2^2048.
        let mut r = Self::ZERO;
        // R mod m = 2^2048 - m (since m has bit 2047 set for 2048-bit primes; works for any m >= 2^2047)
        // General way: start at 1, double 4096 times mod m.
        r.0[0] = 1;
        for _ in 0..4096 {
            r = Self::add_mod(&r, &r, m);
        }
        (n_prime, r)
    }

    /// CIOS Montgomery multiplication: returns `a * b * R^-1 mod m`.
    #[inline]
    fn mont_mul(a: &Self, b: &Self, m: &Self, n_prime: u64) -> Self {
        let mut t = [0u64; 34];
        for i in 0..32 {
            let mut c = 0u128;
            let ai = a.0[i] as u128;
            for j in 0..32 {
                let s = (t[j] as u128) + ai * (b.0[j] as u128) + c;
                t[j] = s as u64;
                c = s >> 64;
            }
            let s = (t[32] as u128) + c;
            t[32] = s as u64;
            t[33] = (s >> 64) as u64;

            let q = t[0].wrapping_mul(n_prime) as u128;
            let mut c2 = ((t[0] as u128) + q * (m.0[0] as u128)) >> 64;
            for j in 1..32 {
                let s = (t[j] as u128) + q * (m.0[j] as u128) + c2;
                t[j - 1] = s as u64;
                c2 = s >> 64;
            }
            let s = (t[32] as u128) + c2;
            t[31] = s as u64;
            t[32] = t[33].wrapping_add((s >> 64) as u64);
            t[33] = 0;
        }

        let mut out = [0u64; 32];
        out.copy_from_slice(&t[..32]);
        let mut res = Self(out);
        if t[32] != 0 || res.cmp_ge(m) {
            let mut borrow = 0u128;
            for i in 0..32 {
                let d = (res.0[i] as u128).wrapping_sub(m.0[i] as u128).wrapping_sub(borrow);
                res.0[i] = d as u64;
                borrow = (d >> 127) & 1;
            }
        }
        res
    }

    fn mod_pow(base: &Self, exp: &Self, m: &Self, n_prime: u64, r2: &Self) -> Self {
        let one = Self::from_u64(1);
        let mut cur = Self::mont_mul(&one, r2, m, n_prime); // R mod m
        let base_m = Self::mont_mul(base, r2, m, n_prime);
        let bits = exp.bit_len();
        for i in (0..bits).rev() {
            cur = Self::mont_mul(&cur, &cur, m, n_prime);
            if exp.bit(i) {
                cur = Self::mont_mul(&cur, &base_m, m, n_prime);
            }
        }
        Self::mont_mul(&cur, &one, m, n_prime)
    }
}

const SMALL_PRIMES: [u64; 54] = [
    3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37, 41, 43, 47, 53, 59, 61, 67, 71, 73, 79, 83, 89, 97,
    101, 103, 107, 109, 113, 127, 131, 137, 139, 149, 151, 157, 163, 167, 173, 179, 181, 191, 193,
    197, 199, 211, 223, 227, 229, 233, 239, 241, 251, 257,
];

const MR_BASES: [u64; 16] = [
    2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37, 41, 43, 47, 53,
];

fn is_probable_prime(n: &U2048) -> bool {
    if !n.is_odd() || n.bit_len() < 16 {
        return false;
    }
    for &p in &SMALL_PRIMES {
        if n.mod_u64(p) == 0 {
            return false;
        }
    }
    let n_minus_1 = n.sub_u64(1);
    let mut d = n_minus_1;
    let mut s = 0usize;
    while !d.is_odd() {
        d = d.shr1();
        s += 1;
    }
    let one = U2048::from_u64(1);
    let (n_prime, r2) = U2048::mont_params(n);
    let one_m = U2048::mont_mul(&one, &r2, n, n_prime);
    let n1_m = U2048::mont_mul(&n_minus_1, &r2, n, n_prime);

    for &base in &MR_BASES {
        let a = U2048::from_u64(base);
        let a_m = U2048::mont_mul(&a, &r2, n, n_prime);
        let mut x = U2048::from_u64(1);
        x = U2048::mont_mul(&x, &r2, n, n_prime);
        let bits = d.bit_len();
        for i in (0..bits).rev() {
            x = U2048::mont_mul(&x, &x, n, n_prime);
            if d.bit(i) {
                x = U2048::mont_mul(&x, &a_m, n, n_prime);
            }
        }
        if x == one_m || x == n1_m {
            continue;
        }
        let mut composite = true;
        for _ in 1..s {
            x = U2048::mont_mul(&x, &x, n, n_prime);
            if x == n1_m {
                composite = false;
                break;
            }
        }
        if composite {
            return false;
        }
    }
    true
}

/// Pure-Rust MTProto `isGoodPrime(byte[] prime, int g)` validator.
pub fn is_good_prime(prime_be: &[u8], g: i32) -> bool {
    if prime_be.len() != 256 {
        return false;
    }
    // Telegram requires 2^2047 < p < 2^2048.
    if (prime_be[0] & 0x80) == 0 {
        return false;
    }
    let Some(p) = U2048::from_be_bytes(prime_be) else {
        return false;
    };
    if !p.is_odd() {
        return false;
    }
    let g_ok = match g {
        2 => p.mod_u64(8) == 7,
        3 => p.mod_u64(3) == 2,
        4 => true,
        5 => matches!(p.mod_u64(5), 1 | 4),
        6 => matches!(p.mod_u64(24), 19 | 23),
        7 => matches!(p.mod_u64(7), 3 | 5 | 6),
        _ => false,
    };
    if !g_ok {
        return false;
    }
    let q = p.sub_u64(1).shr1();
    if !q.is_odd() {
        return false;
    }
    // Check q first (if p is safe prime, checking q and p together rejects non-safe primes fast).
    if !is_probable_prime(&p) {
        return false;
    }
    is_probable_prime(&q)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn hex_to_bytes_test(s: &str) -> Vec<u8> {
        let filtered: Vec<u8> = s.bytes().filter(|b| b.is_ascii_hexdigit()).collect();
        (0..filtered.len() / 2)
            .map(|i| {
                let hi = (filtered[i * 2] as char).to_digit(16).unwrap() as u8;
                let lo = (filtered[i * 2 + 1] as char).to_digit(16).unwrap() as u8;
                (hi << 4) | lo
            })
            .collect()
    }

    #[test]
    fn validates_rfc3526_group14_safe_prime() {
        // RFC 3526 2048-bit MODP Group 14 safe prime (g=2, p mod 8 == 7)
        let p = hex_to_bytes_test(
            "FFFFFFFF FFFFFFFF C90FDAA2 2168C234 C4C6628B 80DC1CD1 \
             29024E08 8A67CC74 020BBEA6 3B139B22 514A0879 8E3404DD \
             EF9519B3 CD3A431B 302B0A6D F25F1437 4FE1356D 6D51C245 \
             E485B576 625E7EC6 F44C42E9 A637ED6B 0BFF5CB6 F406B7ED \
             EE386BFB 5A899FA5 AE9F2411 7C4B1FE6 49286651 ECE45B3D \
             C2007CB8 A163BF05 98DA4836 1C55D39A 69163FA8 FD24CF5F \
             83655D23 DCA3AD96 1C62F356 208552BB 9ED52907 7096966D \
             670C354E 4ABC9804 F1746C08 CA18217C 32905E46 2E36CE3B \
             E39E772C 180E8603 9B2783A2 EC07A28F B5C55DF0 6F4C52C9 \
             DE2BCBF6 95581718 3995497C EA956AE5 15D22618 98FA0510 \
             15728E5A 8AACAA68 FFFFFFFF FFFFFFFF",
        );
        assert_eq!(p.len(), 256);
        assert!(is_good_prime(&p, 2));
        assert!(is_good_prime(&p, 4));
        assert!(!is_good_prime(&p, 1));
        assert!(!is_good_prime(&p, 8));

        // Flip LSB -> even / composite
        let mut bad = p.clone();
        bad[255] ^= 1;
        assert!(!is_good_prime(&bad, 2));

        // Clear MSB -> < 2^2047
        let mut small = p.clone();
        small[0] &= 0x7F;
        assert!(!is_good_prime(&small, 2));

        // Wrong length
        assert!(!is_good_prime(&p[..128], 2));
    }

    #[test]
    fn rejects_non_safe_prime() {
        // RFC 3526 Group 14 prime + 2 is odd and not a valid safe prime
        let mut p = hex_to_bytes_test(
            "FFFFFFFF FFFFFFFF C90FDAA2 2168C234 C4C6628B 80DC1CD1 \
             29024E08 8A67CC74 020BBEA6 3B139B22 514A0879 8E3404DD \
             EF9519B3 CD3A431B 302B0A6D F25F1437 4FE1356D 6D51C245 \
             E485B576 625E7EC6 F44C42E9 A637ED6B 0BFF5CB6 F406B7ED \
             EE386BFB 5A899FA5 AE9F2411 7C4B1FE6 49286651 ECE45B3D \
             C2007CB8 A163BF05 98DA4836 1C55D39A 69163FA8 FD24CF5F \
             83655D23 DCA3AD96 1C62F356 208552BB 9ED52907 7096966D \
             670C354E 4ABC9804 F1746C08 CA18217C 32905E46 2E36CE3B \
             E39E772C 180E8603 9B2783A2 EC07A28F B5C55DF0 6F4C52C9 \
             DE2BCBF6 95581718 3995497C EA956AE5 15D22618 98FA0510 \
             15728E5A 8AACAA68 FFFFFFFF FFFFFFFF",
        );
        p[255] = 0xFB;
        assert!(!is_good_prime(&p, 4));
    }
}
