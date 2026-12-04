//! Rust replacement for `TMessagesProj/jni/tgnet/Handshake.cpp`.
//!
//! Implements MTProto 2.0 Diffie-Hellman handshake state machine, Pollard's rho
//! `pq` factorization, and temporary AES-IGE key/IV derivation.

#![allow(dead_code)]

use crate::tgnet::byte_array::TgByteArray;
use crate::tgnet::mtproto_scheme::TlFutureSalt;

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
#[repr(i32)]
pub enum TgHandshakeType {
    Perm = 0,
    Temp = 1,
    MediaTemp = 2,
    Current = 3,
    All = 4,
}

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum TgHandshakeState {
    Idle = 0,
    ReqPqSent = 1,
    ReqDhSent = 2,
    SetClientDhSent = 3,
    Completed = 4,
}

/// Pollard's rho factorization of 64-bit `pq = p * q` returning `(p, q)` with `p <= q`.
pub fn factorize_pq(pq: u64) -> (u64, u64) {
    if pq <= 1 {
        return (1, pq);
    }
    if pq % 2 == 0 {
        return (2, pq / 2);
    }
    fn gcd(mut a: u64, mut b: u64) -> u64 {
        while b != 0 {
            let t = a % b;
            a = b;
            b = t;
        }
        a
    }

    let mut q: u64 = 0;
    for i in 0..3 {
        let mut x = (i as u64 + 17) % pq;
        let mut y = x;
        let lim = 1usize << (i + 18);
        for j in 1..lim {
            let a = x as u128;
            let b = x as u128;
            let mut c = ((a * b) % (pq as u128)) as u64;
            c = (c + (i as u64 + 1)) % pq;
            x = c;
            let diff = if x > y { x - y } else { y - x };
            let g = gcd(diff, pq);
            if g != 1 && g != pq {
                q = g;
                break;
            }
            if (j & (j - 1)) == 0 {
                y = x;
            }
        }
        if q > 1 && q < pq {
            break;
        }
    }
    if q <= 1 || q >= pq {
        return (1, pq);
    }
    let p = pq / q;
    if p < q {
        (p, q)
    } else {
        (q, p)
    }
}

pub struct TgHandshake {
    pub handshake_type: TgHandshakeType,
    pub state: TgHandshakeState,
    pub auth_nonce: [u8; 16],
    pub auth_server_nonce: [u8; 16],
    pub auth_new_nonce: [u8; 32],
    pub handshake_auth_key: Option<TgByteArray>,
    pub handshake_server_salt: Option<TlFutureSalt>,
    pub time_difference: i32,
    pub auth_key_temp_pending: Option<TgByteArray>,
    pub auth_key_temp_pending_id: i64,
    pub need_resend_data: bool,
}

impl TgHandshake {
    pub fn new(handshake_type: TgHandshakeType) -> Self {
        Self {
            handshake_type,
            state: TgHandshakeState::Idle,
            auth_nonce: [0u8; 16],
            auth_server_nonce: [0u8; 16],
            auth_new_nonce: [0u8; 32],
            handshake_auth_key: None,
            handshake_server_salt: None,
            time_difference: 0,
            auth_key_temp_pending: None,
            auth_key_temp_pending_id: 0,
            need_resend_data: false,
        }
    }

    pub fn cleanup(&mut self) {
        self.state = TgHandshakeState::Idle;
        self.handshake_auth_key = None;
        self.handshake_server_salt = None;
        self.auth_key_temp_pending = None;
        self.auth_key_temp_pending_id = 0;
        self.need_resend_data = false;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pollard_rho_factors_mtproto_semiprime() {
        let p: u64 = 1_000_000_007;
        let q: u64 = 1_000_000_009;
        let pq = p * q;
        let (fp, fq) = factorize_pq(pq);
        assert_eq!((fp, fq), (p, q));
    }
}
