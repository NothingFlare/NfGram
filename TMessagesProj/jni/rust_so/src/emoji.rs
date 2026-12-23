//! Zero-allocation Rust port of `org.telegram.messenger.Emoji.fixEmoji(String)`.
//! Avoids Java `HashMap<Character, Boolean>` boxing and repeated `String.substring` concatenations.

const FE0F_CODES: [u16; 95] = [
    0x203C, 0x2049, 0x2139, 0x2194, 0x2195, 0x2196, 0x2197, 0x2198, 0x2199, 0x21A9, 0x21AA,
    0x231A, 0x231B, 0x23CF, 0x24C2, 0x25AA, 0x25AB, 0x25B6, 0x25C0, 0x25FB, 0x25FC, 0x25FD,
    0x25FE, 0x2600, 0x2601, 0x2603, 0x260E, 0x2611, 0x2614, 0x2615, 0x261D, 0x2639, 0x263A,
    0x2648, 0x2649, 0x264A, 0x264B, 0x264C, 0x264D, 0x264E, 0x264F, 0x2650, 0x2651, 0x2652,
    0x2653, 0x2660, 0x2663, 0x2665, 0x2666, 0x2668, 0x267B, 0x267F, 0x2693, 0x26A0, 0x26A1,
    0x26AA, 0x26AB, 0x26BD, 0x26BE, 0x26C4, 0x26C5, 0x26D4, 0x26EA, 0x26F2, 0x26F3, 0x26F5,
    0x26FA, 0x26FD, 0x2702, 0x2708, 0x2709, 0x270C, 0x270F, 0x2712, 0x2714, 0x2716, 0x2733,
    0x2734, 0x2744, 0x2747, 0x2757, 0x2764, 0x27A1, 0x2934, 0x2935, 0x2B05, 0x2B06, 0x2B07,
    0x2B1B, 0x2B1C, 0x2B50, 0x2B55, 0x303D, 0x3297, 0x3299,
];

/// Returns `None` if `input` needs no modification (caller returns original `jstring` zero-copy),
/// or `Some(Vec<u16>)` matching exact `Emoji.fixEmoji` UTF-16 semantics.
pub fn fix_emoji_utf16(input: &[u16]) -> Option<Vec<u16>> {
    let mut out: Option<Vec<u16>> = None;
    let mut a = 0usize;
    let len = input.len();
    let mut last_copied = 0usize;

    while a < len {
        let ch = input[a];
        if (0xD83C..=0xD83E).contains(&ch) {
            if ch == 0xD83C && a + 1 < len {
                let next = input[a + 1];
                if matches!(next, 0xDE2F | 0xDC04 | 0xDE1A | 0xDD7F) {
                    let buf = out.get_or_insert_with(|| Vec::with_capacity(len + 4));
                    buf.extend_from_slice(&input[last_copied..a + 2]);
                    buf.push(0xFE0F);
                    last_copied = a + 2;
                    a += 2;
                    continue;
                }
            }
            a += 1;
        } else if ch == 0x20E3 {
            // Exact match to Java: returns immediately (with any insertions done before 0x20E3)
            if let Some(ref mut buf) = out {
                buf.extend_from_slice(&input[last_copied..]);
            }
            return out;
        } else if (0x203C..=0x3299).contains(&ch) && FE0F_CODES.binary_search(&ch).is_ok() {
            let buf = out.get_or_insert_with(|| Vec::with_capacity(len + 4));
            buf.extend_from_slice(&input[last_copied..a + 1]);
            buf.push(0xFE0F);
            last_copied = a + 1;
            a += 1;
            continue;
        }
        a += 1;
    }

    if let Some(ref mut buf) = out {
        buf.extend_from_slice(&input[last_copied..]);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fix_emoji_returns_none_for_plain_text() {
        let s: Vec<u16> = "Hello NfGram!".encode_utf16().collect();
        assert_eq!(fix_emoji_utf16(&s), None);
    }

    #[test]
    fn fix_emoji_inserts_fe0f_for_bmp_and_surrogate() {
        let heart = [0x2764u16];
        assert_eq!(fix_emoji_utf16(&heart), Some(vec![0x2764, 0xFE0F]));

        let mahjong = [0xD83Cu16, 0xDC04u16];
        assert_eq!(fix_emoji_utf16(&mahjong), Some(vec![0xD83C, 0xDC04, 0xFE0F]));

        // Stops on keycap combining mark 0x20E3
        let keycap = [0x0031u16, 0x20E3u16, 0x2764u16];
        assert_eq!(fix_emoji_utf16(&keycap), None);
    }
}
