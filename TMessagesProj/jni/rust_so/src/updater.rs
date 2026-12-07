//! Pure-Rust GitHub Release JSON parser, semver comparator, and SHA-256 extractor
//! for `com.radolyn.ayugram.utils.NfGramGithubUpdater`.

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ParsedRelease {
    pub is_newer: bool,
    pub tag_name: String,
    pub changelog: String,
    pub apk_url: String,
    pub apk_name: String,
    pub sha_url: String,
}

fn skip_ws(b: &[u8], mut i: usize) -> usize {
    while i < b.len() && matches!(b[i], b' ' | b'\t' | b'\r' | b'\n') {
        i += 1;
    }
    i
}

fn parse_json_string(b: &[u8], start: usize) -> Option<(String, usize)> {
    if start >= b.len() || b[start] != b'"' {
        return None;
    }
    let mut i = start + 1;
    let mut out = String::new();
    while i < b.len() {
        let ch = b[i];
        if ch == b'"' {
            return Some((out, i + 1));
        }
        if ch == b'\\' {
            i += 1;
            if i >= b.len() {
                return None;
            }
            match b[i] {
                b'"' => out.push('"'),
                b'\\' => out.push('\\'),
                b'/' => out.push('/'),
                b'b' => out.push('\u{0008}'),
                b'f' => out.push('\u{000C}'),
                b'n' => out.push('\n'),
                b'r' => out.push('\r'),
                b't' => out.push('\t'),
                b'u' => {
                    if i + 4 >= b.len() {
                        return None;
                    }
                    let hex_str = std::str::from_utf8(&b[i + 1..i + 5]).ok()?;
                    let code = u16::from_str_radix(hex_str, 16).ok()?;
                    i += 4;
                    if (0xD800..=0xDBFF).contains(&code)
                        && i + 6 < b.len()
                        && b[i + 1] == b'\\'
                        && b[i + 2] == b'u'
                    {
                        if let Ok(lo_str) = std::str::from_utf8(&b[i + 3..i + 7]) {
                            if let Ok(lo) = u16::from_str_radix(lo_str, 16) {
                                if (0xDC00..=0xDFFF).contains(&lo) {
                                    let cp = 0x10000
                                        + (((code as u32 - 0xD800) << 10) | (lo as u32 - 0xDC00));
                                    if let Some(c) = char::from_u32(cp) {
                                        out.push(c);
                                        i += 6;
                                        i += 1;
                                        continue;
                                    }
                                }
                            }
                        }
                    }
                    if let Some(c) = char::from_u32(code as u32) {
                        out.push(c);
                    }
                }
                other => out.push(other as char),
            }
            i += 1;
        } else {
            let s = std::str::from_utf8(&b[i..]).ok()?;
            let c = s.chars().next()?;
            out.push(c);
            i += c.len_utf8();
        }
    }
    None
}

fn skip_json_value(b: &[u8], start: usize) -> Option<usize> {
    let i = skip_ws(b, start);
    if i >= b.len() {
        return None;
    }
    match b[i] {
        b'"' => parse_json_string(b, i).map(|(_, next)| next),
        b'{' => {
            let mut pos = skip_ws(b, i + 1);
            if pos < b.len() && b[pos] == b'}' {
                return Some(pos + 1);
            }
            loop {
                pos = skip_ws(b, pos);
                let (_, next) = parse_json_string(b, pos)?;
                pos = skip_ws(b, next);
                if pos >= b.len() || b[pos] != b':' {
                    return None;
                }
                pos = skip_json_value(b, pos + 1)?;
                pos = skip_ws(b, pos);
                if pos >= b.len() {
                    return None;
                }
                if b[pos] == b',' {
                    pos += 1;
                } else if b[pos] == b'}' {
                    return Some(pos + 1);
                } else {
                    return None;
                }
            }
        }
        b'[' => {
            let mut pos = skip_ws(b, i + 1);
            if pos < b.len() && b[pos] == b']' {
                return Some(pos + 1);
            }
            loop {
                pos = skip_json_value(b, pos)?;
                pos = skip_ws(b, pos);
                if pos >= b.len() {
                    return None;
                }
                if b[pos] == b',' {
                    pos += 1;
                } else if b[pos] == b']' {
                    return Some(pos + 1);
                } else {
                    return None;
                }
            }
        }
        _ => {
            let mut pos = i;
            while pos < b.len()
                && !matches!(b[pos], b',' | b'}' | b']' | b' ' | b'\t' | b'\r' | b'\n')
            {
                pos += 1;
            }
            Some(pos)
        }
    }
}

fn parse_asset_object(b: &[u8], start: usize) -> Option<(String, String, usize)> {
    let mut pos = skip_ws(b, start);
    if pos >= b.len() || b[pos] != b'{' {
        return None;
    }
    pos = skip_ws(b, pos + 1);
    let mut name = String::new();
    let mut url = String::new();
    if pos < b.len() && b[pos] == b'}' {
        return Some((name, url, pos + 1));
    }
    loop {
        pos = skip_ws(b, pos);
        let (key, next) = parse_json_string(b, pos)?;
        pos = skip_ws(b, next);
        if pos >= b.len() || b[pos] != b':' {
            return None;
        }
        pos = skip_ws(b, pos + 1);
        if key == "name" && pos < b.len() && b[pos] == b'"' {
            let (val, n) = parse_json_string(b, pos)?;
            name = val;
            pos = n;
        } else if key == "browser_download_url" && pos < b.len() && b[pos] == b'"' {
            let (val, n) = parse_json_string(b, pos)?;
            url = val;
            pos = n;
        } else {
            pos = skip_json_value(b, pos)?;
        }
        pos = skip_ws(b, pos);
        if pos >= b.len() {
            return None;
        }
        if b[pos] == b',' {
            pos += 1;
        } else if b[pos] == b'}' {
            return Some((name, url, pos + 1));
        } else {
            return None;
        }
    }
}

pub fn parse_release_json(
    json: &str,
    is_telegram_signed: bool,
    is_64bit: bool,
    current_version: &str,
) -> Option<ParsedRelease> {
    let b = json.as_bytes();
    let mut pos = skip_ws(b, 0);
    if pos >= b.len() || b[pos] != b'{' {
        return None;
    }
    pos = skip_ws(b, pos + 1);

    let mut tag_name = String::new();
    let mut changelog = String::new();
    let mut arm64_url = String::new();
    let mut arm64_name = String::new();
    let mut universal_url = String::new();
    let mut universal_name = String::new();
    let mut tg_url = String::new();
    let mut tg_name = String::new();
    let mut sha_url = String::new();

    if pos < b.len() && b[pos] != b'}' {
        loop {
            pos = skip_ws(b, pos);
            let (key, next) = parse_json_string(b, pos)?;
            pos = skip_ws(b, next);
            if pos >= b.len() || b[pos] != b':' {
                return None;
            }
            pos = skip_ws(b, pos + 1);
            if key == "tag_name" && pos < b.len() && b[pos] == b'"' {
                let (val, n) = parse_json_string(b, pos)?;
                tag_name = val;
                pos = n;
            } else if key == "body" && pos < b.len() && b[pos] == b'"' {
                let (val, n) = parse_json_string(b, pos)?;
                changelog = val;
                pos = n;
            } else if key == "assets" && pos < b.len() && b[pos] == b'[' {
                pos = skip_ws(b, pos + 1);
                if pos < b.len() && b[pos] != b']' {
                    loop {
                        let (name, url, n) = parse_asset_object(b, pos)?;
                        pos = n;
                        let lower = name.to_ascii_lowercase();
                        if lower.ends_with(".apk") {
                            if lower.contains("telegramkey") {
                                tg_url = url;
                                tg_name = name;
                            } else if lower.contains("arm64") {
                                arm64_url = url;
                                arm64_name = name;
                            } else {
                                universal_url = url;
                                universal_name = name;
                            }
                        } else if lower == "sha256.txt"
                            || lower == "hashes.txt"
                            || lower == "checksums.txt"
                            || lower.ends_with(".sha256")
                        {
                            sha_url = url;
                        }
                        pos = skip_ws(b, pos);
                        if pos >= b.len() {
                            return None;
                        }
                        if b[pos] == b',' {
                            pos += 1;
                        } else if b[pos] == b']' {
                            pos += 1;
                            break;
                        } else {
                            return None;
                        }
                    }
                } else if pos < b.len() && b[pos] == b']' {
                    pos += 1;
                }
            } else {
                pos = skip_json_value(b, pos)?;
            }

            pos = skip_ws(b, pos);
            if pos >= b.len() {
                return None;
            }
            if b[pos] == b',' {
                pos += 1;
            } else if b[pos] == b'}' {
                break;
            } else {
                return None;
            }
        }
    }

    let (apk_url, apk_name) = if is_telegram_signed && !tg_url.is_empty() {
        (tg_url, tg_name)
    } else if is_64bit && !arm64_url.is_empty() {
        (arm64_url, arm64_name)
    } else if !universal_url.is_empty() {
        (universal_url, universal_name)
    } else {
        (arm64_url, arm64_name)
    };

    let is_newer = is_newer_version(&tag_name, current_version);
    Some(ParsedRelease {
        is_newer,
        tag_name,
        changelog,
        apk_url,
        apk_name,
        sha_url,
    })
}

fn parse_digits(s: &str) -> i32 {
    let mut val = 0i32;
    let mut has = false;
    for b in s.bytes() {
        if b.is_ascii_digit() {
            has = true;
            val = val.saturating_mul(10).saturating_add((b - b'0') as i32);
        }
    }
    if has { val } else { 0 }
}

pub fn is_newer_version(release_tag: &str, current_version: &str) -> bool {
    if release_tag.is_empty() || current_version.is_empty() {
        return false;
    }
    fn clean(raw: &str) -> &str {
        let mut s = raw.trim();
        if s.starts_with('v') || s.starts_with('V') {
            s = s[1..].trim();
        }
        if let Some(idx) = s.find(' ') {
            s = s[..idx].trim();
        }
        if let Some(idx) = s.find('(') {
            s = s[..idx].trim();
        }
        s
    }

    let clean_tag = clean(release_tag);
    let clean_curr = clean(current_version);
    let (tag_core, tag_pre) = clean_tag.split_once('-').unwrap_or((clean_tag, ""));
    let (curr_core, curr_pre) = clean_curr.split_once('-').unwrap_or((clean_curr, ""));

    let tag_parts: Vec<&str> = tag_core.split('.').collect();
    let curr_parts: Vec<&str> = curr_core.split('.').collect();
    let len = tag_parts.len().max(curr_parts.len());

    for i in 0..len {
        let tn = tag_parts.get(i).map(|p| parse_digits(p)).unwrap_or(0);
        let cn = curr_parts.get(i).map(|p| parse_digits(p)).unwrap_or(0);
        if tn > cn {
            return true;
        }
        if tn < cn {
            return false;
        }
    }

    let tag_has_pre = !tag_pre.is_empty();
    let curr_has_pre = !curr_pre.is_empty();
    if !tag_has_pre && curr_has_pre {
        return true;
    }
    if tag_has_pre && !curr_has_pre {
        return false;
    }
    if tag_has_pre && curr_has_pre {
        return parse_digits(tag_pre) > parse_digits(curr_pre);
    }
    false
}

fn is_hex64(s: &[u8]) -> bool {
    s.len() == 64 && s.iter().all(|b| b.is_ascii_hexdigit())
}

pub fn extract_sha256_for_file(text: &str, file_name: Option<&str>) -> Option<String> {
    if text.is_empty() {
        return None;
    }
    let bytes = text.as_bytes();
    if let Some(target) = file_name.filter(|f| !f.is_empty()) {
        for line in text.lines() {
            if let Some(pos) = line.find(target) {
                let lb = line.as_bytes();
                // "<64hex> [*]filename"
                if pos >= 65 {
                    let prefix = line[..pos].trim_end_matches(|c: char| c.is_whitespace() || c == '*');
                    if prefix.len() >= 64 {
                        let cand = &prefix.as_bytes()[prefix.len() - 64..];
                        if is_hex64(cand) {
                            return Some(
                                std::str::from_utf8(cand).ok()?.to_ascii_lowercase(),
                            );
                        }
                    }
                }
                // "filename[:=] <64hex>"
                let after = line[pos + target.len()..].trim_start();
                let after = after.strip_prefix(':').or_else(|| after.strip_prefix('=')).unwrap_or("").trim_start();
                if after.len() >= 64 && is_hex64(&after.as_bytes()[..64]) {
                    return Some(after[..64].to_ascii_lowercase());
                }
                let _ = lb;
            }
        }
        return None;
    }

    let mut i = 0usize;
    while i + 64 <= bytes.len() {
        let prev_ok = i == 0 || !bytes[i - 1].is_ascii_alphanumeric();
        let next_ok = i + 64 == bytes.len() || !bytes[i + 64].is_ascii_alphanumeric();
        if prev_ok && next_ok && is_hex64(&bytes[i..i + 64]) {
            return Some(std::str::from_utf8(&bytes[i..i + 64]).ok()?.to_ascii_lowercase());
        }
        i += 1;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_github_release_json_and_picks_arm64() {
        let json = r#"{
            "tag_name": "v13.2.0",
            "body": "Release notes\nLine 2",
            "assets": [
                {"name": "NfGram-13.2.0-universal.apk", "browser_download_url": "https://example.com/uni.apk"},
                {"name": "NfGram-13.2.0-arm64.apk", "browser_download_url": "https://example.com/arm64.apk"},
                {"name": "sha256.txt", "browser_download_url": "https://example.com/sha256.txt"}
            ]
        }"#;
        let parsed = parse_release_json(json, false, true, "13.1.1").unwrap();
        assert!(parsed.is_newer);
        assert_eq!(parsed.tag_name, "v13.2.0");
        assert_eq!(parsed.apk_name, "NfGram-13.2.0-arm64.apk");
        assert_eq!(parsed.apk_url, "https://example.com/arm64.apk");
        assert_eq!(parsed.sha_url, "https://example.com/sha256.txt");
    }

    #[test]
    fn semver_comparison_handles_prerelease_and_equal() {
        assert!(is_newer_version("v13.2.0", "13.1.1"));
        assert!(!is_newer_version("13.1.1", "13.1.1"));
        assert!(is_newer_version("13.1.1", "13.1.1-beta1"));
        assert!(is_newer_version("13.1.1-beta2", "13.1.1-beta1"));
    }

    #[test]
    fn extracts_sha256_for_specific_file() {
        let text = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa  NfGram-13.1.1-universal.apk\n\
                    bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb  NfGram-13.1.1-arm64.apk\n";
        assert_eq!(
            extract_sha256_for_file(text, Some("NfGram-13.1.1-arm64.apk")).as_deref(),
            Some("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb")
        );
    }
}
