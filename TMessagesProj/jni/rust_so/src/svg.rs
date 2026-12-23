//! Zero-allocation Rust ports of `SvgHelper.decompress` and `SvgHelper.doPath` parser.

const SVG_DICT: &[u8; 64] = b"AACAAAAHAAALMAAAQASTAVAAAZaacaaaahaaalmaaaqastava.az0123456789-,";

/// Exact port of `org.telegram.messenger.SvgHelper.decompress(byte[])`.
pub fn decompress(encoded: &[u8]) -> String {
    let mut out = Vec::with_capacity(encoded.len() * 2 + 2);
    out.push(b'M');
    for &raw in encoded {
        let num = raw as usize;
        if num >= 192 {
            let idx = num - 192;
            if idx < SVG_DICT.len() {
                out.push(SVG_DICT[idx]);
            }
        } else {
            if num >= 128 {
                out.push(b',');
            } else if num >= 64 {
                out.push(b'-');
            }
            let val = (num & 63) as u8;
            if val >= 10 {
                out.push(b'0' + val / 10);
                out.push(b'0' + val % 10);
            } else {
                out.push(b'0' + val);
            }
        }
    }
    out.push(b'z');
    // SAFETY: only ASCII bytes from SVG_DICT, 'M', 'z', ',', '-', and '0'..='9' are pushed.
    unsafe { String::from_utf8_unchecked(out) }
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum PathCmd {
    MoveTo(f32, f32),
    RMoveTo(f32, f32),
    LineTo(f32, f32),
    RLineTo(f32, f32),
    CubicTo(f32, f32, f32, f32, f32, f32),
    Close,
}

const POW10: [f64; 128] = {
    let mut arr = [0.0f64; 128];
    let mut i = 0;
    let mut val = 1.0f64;
    while i < 128 {
        arr[i] = val;
        val *= 10.0;
        i += 1;
    }
    arr
};

struct ParserHelper<'a> {
    bytes: &'a [u8],
    pos: usize,
    current: u8,
}

impl<'a> ParserHelper<'a> {
    fn new(s: &'a str) -> Self {
        let bytes = s.as_bytes();
        let current = if bytes.is_empty() { 0 } else { bytes[0] };
        Self {
            bytes,
            pos: 0,
            current,
        }
    }

    #[inline]
    fn read(&mut self) -> u8 {
        if self.pos < self.bytes.len() {
            self.pos += 1;
        }
        if self.pos < self.bytes.len() {
            self.bytes[self.pos]
        } else {
            0
        }
    }

    #[inline]
    fn advance(&mut self) {
        self.current = self.read();
    }

    #[inline]
    fn skip_whitespace(&mut self) {
        while self.pos < self.bytes.len() {
            if matches!(self.current, b' ' | b'\r' | b'\n' | b'\t') {
                self.advance();
            } else {
                break;
            }
        }
    }

    #[inline]
    fn skip_number_separator(&mut self) {
        while self.pos < self.bytes.len() {
            if matches!(self.current, b' ' | b',' | b'\n' | b'\t' | b'\r') {
                self.advance();
            } else {
                break;
            }
        }
    }

    #[inline]
    fn build_float(mant: i32, exp: i32) -> f32 {
        if exp < -125 || mant == 0 {
            return 0.0;
        }
        if exp >= 128 {
            return if mant > 0 {
                f32::INFINITY
            } else {
                f32::NEG_INFINITY
            };
        }
        if exp == 0 {
            return mant as f32;
        }
        let mut m = mant;
        if m >= (1 << 26) {
            m += 1;
        }
        let res = if exp > 0 {
            (m as f64) * POW10[exp as usize]
        } else {
            (m as f64) / POW10[(-exp) as usize]
        };
        res as f32
    }

    fn parse_float(&mut self) -> Option<f32> {
        let mut mant: i32 = 0;
        let mut mant_dig: i32 = 0;
        let mut mant_pos = true;
        let mut mant_read = false;

        let mut exp: i32 = 0;
        let mut exp_dig: i32 = 0;
        let mut exp_adj: i32 = 0;
        let mut exp_pos = true;

        match self.current {
            b'-' => {
                mant_pos = false;
                self.current = self.read();
            }
            b'+' => {
                self.current = self.read();
            }
            _ => {}
        }

        let mut skip_m1_rest = false;
        match self.current {
            b'.' => {}
            b'0' => {
                mant_read = true;
                loop {
                    self.current = self.read();
                    match self.current {
                        b'0' => {}
                        b'1'..=b'9' => break,
                        b'.' | b'e' | b'E' => {
                            skip_m1_rest = true;
                            break;
                        }
                        _ => return Some(0.0),
                    }
                }
            }
            b'1'..=b'9' => {
                mant_read = true;
            }
            _ => return Some(f32::NAN),
        }

        if !skip_m1_rest && self.current.is_ascii_digit() {
            loop {
                if mant_dig < 9 {
                    mant_dig += 1;
                    mant = mant * 10 + (self.current - b'0') as i32;
                } else {
                    exp_adj += 1;
                }
                self.current = self.read();
                if !self.current.is_ascii_digit() {
                    break;
                }
            }
        }

        if self.current == b'.' {
            self.current = self.read();
            let mut parse_frac = false;
            match self.current {
                b'0' => {
                    if mant_dig == 0 {
                        loop {
                            self.current = self.read();
                            exp_adj -= 1;
                            match self.current {
                                b'0' => {}
                                b'1'..=b'9' => {
                                    parse_frac = true;
                                    break;
                                }
                                _ => {
                                    if !mant_read {
                                        return Some(0.0);
                                    }
                                    break;
                                }
                            }
                        }
                    } else {
                        parse_frac = true;
                    }
                }
                b'1'..=b'9' => {
                    parse_frac = true;
                }
                _ => {
                    if !mant_read {
                        return None;
                    }
                }
            }
            if parse_frac {
                loop {
                    if mant_dig < 9 {
                        mant_dig += 1;
                        mant = mant * 10 + (self.current - b'0') as i32;
                        exp_adj -= 1;
                    }
                    self.current = self.read();
                    if !self.current.is_ascii_digit() {
                        break;
                    }
                }
            }
        }

        if matches!(self.current, b'e' | b'E') {
            self.current = self.read();
            match self.current {
                b'-' => {
                    exp_pos = false;
                    self.current = self.read();
                }
                b'+' => {
                    self.current = self.read();
                }
                b'0'..=b'9' => {}
                _ => return None,
            }
            if !self.current.is_ascii_digit() {
                return None;
            }
            if self.current == b'0' {
                loop {
                    self.current = self.read();
                    match self.current {
                        b'0' => {}
                        b'1'..=b'9' => break,
                        _ => break,
                    }
                }
            }
            while self.current.is_ascii_digit() {
                if exp_dig < 3 {
                    exp_dig += 1;
                    exp = exp * 10 + (self.current - b'0') as i32;
                }
                self.current = self.read();
            }
        }

        if !exp_pos {
            exp = -exp;
        }
        exp += exp_adj;
        if !mant_pos {
            mant = -mant;
        }
        Some(Self::build_float(mant, exp))
    }

    #[inline]
    fn next_float(&mut self) -> f32 {
        self.skip_whitespace();
        let f = self.parse_float().unwrap_or(0.0);
        self.skip_number_separator();
        f
    }
}

/// Parses an SVG path string into `PathCmd` instructions matching `SvgHelper.doPath`.
pub fn parse_path_cmds(s: &str, out: &mut Vec<PathCmd>) {
    out.clear();
    let n = s.len();
    if n == 0 {
        return;
    }
    let mut ph = ParserHelper::new(s);
    ph.skip_whitespace();
    let mut last_x = 0.0f32;
    let mut last_y = 0.0f32;
    let mut last_x1 = 0.0f32;
    let mut last_y1 = 0.0f32;
    let mut sub_start_x = 0.0f32;
    let mut sub_start_y = 0.0f32;
    let mut prev_cmd = 0u8;

    while ph.pos < n {
        let mut cmd = ph.bytes[ph.pos];
        let implicit = match cmd {
            b'-' | b'+' | b'0'..=b'9' => match prev_cmd {
                b'm' | b'M' => Some(prev_cmd - 1), // m->l, M->L
                b'c' | b'C' | b'l' | b'L' | b's' | b'S' | b'h' | b'H' | b'v' | b'V' => {
                    Some(prev_cmd)
                }
                _ => None,
            },
            _ => None,
        };
        if let Some(c) = implicit {
            cmd = c;
        } else {
            ph.advance();
            prev_cmd = cmd;
        }

        let mut was_curve = false;
        match cmd {
            b'M' | b'm' => {
                let x = ph.next_float();
                let y = ph.next_float();
                if cmd == b'm' {
                    sub_start_x += x;
                    sub_start_y += y;
                    out.push(PathCmd::RMoveTo(x, y));
                    last_x += x;
                    last_y += y;
                } else {
                    sub_start_x = x;
                    sub_start_y = y;
                    out.push(PathCmd::MoveTo(x, y));
                    last_x = x;
                    last_y = y;
                }
            }
            b'Z' | b'z' => {
                out.push(PathCmd::Close);
                out.push(PathCmd::MoveTo(sub_start_x, sub_start_y));
                last_x = sub_start_x;
                last_y = sub_start_y;
                last_x1 = sub_start_x;
                last_y1 = sub_start_y;
                was_curve = true;
            }
            b'L' | b'l' => {
                let x = ph.next_float();
                let y = ph.next_float();
                if cmd == b'l' {
                    out.push(PathCmd::RLineTo(x, y));
                    last_x += x;
                    last_y += y;
                } else {
                    out.push(PathCmd::LineTo(x, y));
                    last_x = x;
                    last_y = y;
                }
            }
            b'H' | b'h' => {
                let x = ph.next_float();
                if cmd == b'h' {
                    out.push(PathCmd::RLineTo(x, 0.0));
                    last_x += x;
                } else {
                    out.push(PathCmd::LineTo(x, last_y));
                    last_x = x;
                }
            }
            b'V' | b'v' => {
                let y = ph.next_float();
                if cmd == b'v' {
                    out.push(PathCmd::RLineTo(0.0, y));
                    last_y += y;
                } else {
                    out.push(PathCmd::LineTo(last_x, y));
                    last_y = y;
                }
            }
            b'C' | b'c' => {
                was_curve = true;
                let mut x1 = ph.next_float();
                let mut y1 = ph.next_float();
                let mut x2 = ph.next_float();
                let mut y2 = ph.next_float();
                let mut x = ph.next_float();
                let mut y = ph.next_float();
                if cmd == b'c' {
                    x1 += last_x;
                    x2 += last_x;
                    x += last_x;
                    y1 += last_y;
                    y2 += last_y;
                    y += last_y;
                }
                out.push(PathCmd::CubicTo(x1, y1, x2, y2, x, y));
                last_x1 = x2;
                last_y1 = y2;
                last_x = x;
                last_y = y;
            }
            b'S' | b's' => {
                was_curve = true;
                let mut x2 = ph.next_float();
                let mut y2 = ph.next_float();
                let mut x = ph.next_float();
                let mut y = ph.next_float();
                if cmd == b's' {
                    x2 += last_x;
                    x += last_x;
                    y2 += last_y;
                    y += last_y;
                }
                let x1 = 2.0 * last_x - last_x1;
                let y1 = 2.0 * last_y - last_y1;
                out.push(PathCmd::CubicTo(x1, y1, x2, y2, x, y));
                last_x1 = x2;
                last_y1 = y2;
                last_x = x;
                last_y = y;
            }
            b'A' | b'a' => {
                let _rx = ph.next_float();
                let _ry = ph.next_float();
                let _theta = ph.next_float();
                let _large = ph.next_float();
                let _sweep = ph.next_float();
                let x = ph.next_float();
                let y = ph.next_float();
                last_x = x;
                last_y = y;
            }
            _ => {}
        }

        if !was_curve {
            last_x1 = last_x;
            last_y1 = last_y;
        }
        ph.skip_whitespace();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decompress_matches_svg_helper_semantics() {
        // 192+0='A', 10='10', 128+5=',5', 64+3='-3', 192+63=','
        let out = decompress(&[192, 10, 128 + 5, 64 + 3, 192 + 63]);
        assert_eq!(out, "MA10,5-3,z");
    }

    #[test]
    fn parse_path_handles_basic_and_implicit_commands() {
        let mut cmds = Vec::new();
        parse_path_cmds("M10,20 30 40 H50 v-5 c1,2,3,4,5,6 s2,2,4,4 z", &mut cmds);
        assert_eq!(
            cmds,
            vec![
                PathCmd::MoveTo(10.0, 20.0),
                PathCmd::LineTo(30.0, 40.0),
                PathCmd::LineTo(50.0, 40.0),
                PathCmd::RLineTo(0.0, -5.0),
                PathCmd::CubicTo(51.0, 37.0, 53.0, 39.0, 55.0, 41.0),
                PathCmd::CubicTo(57.0, 43.0, 57.0, 43.0, 59.0, 45.0),
                PathCmd::Close,
                PathCmd::MoveTo(10.0, 20.0),
            ]
        );
    }

    #[test]
    fn parse_path_handles_scientific_notation_and_negative_decimals() {
        let mut cmds = Vec::new();
        parse_path_cmds("M-1.5e2 .25l-.5 -.75Z", &mut cmds);
        assert_eq!(
            cmds,
            vec![
                PathCmd::MoveTo(-150.0, 0.25),
                PathCmd::RLineTo(-0.5, -0.75),
                PathCmd::Close,
                PathCmd::MoveTo(-150.0, 0.25),
            ]
        );
    }
}
