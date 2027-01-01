// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Algorithm adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, fb31510), GPL-3.0

//! Zero-dependency sorted FNV-1a 64-bit domain matcher for per-profile website blocking.

mod jni;

use std::fs::{self, File};
use std::io::{self, Write};
use std::path::Path;

pub const MAGIC: u32 = 0x5742_4C4B; // "WBLK"
pub const VERSION: u32 = 1;
const HEADER_BYTES: usize = 24;
const FNV_OFFSET_BASIS: u64 = 14_695_981_039_346_656_037;
const FNV_PRIME: u64 = 1_099_511_628_211;

const BOILERPLATE_HOSTS: &[&str] = &[
    "0.0.0.0",
    "localhost",
    "localhost.localdomain",
    "local",
    "broadcasthost",
    "ip6-localhost",
    "ip6-loopback",
    "ip6-allnodes",
    "ip6-allrouters",
    "ip6-localnet",
    "ip6-mcastprefix",
];

#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct BuildStats {
    pub added: u64,
    pub skipped: u64,
}

#[inline]
pub fn fnv1a64(bytes: &[u8]) -> u64 {
    let mut hash = FNV_OFFSET_BASIS;
    for &b in bytes {
        hash ^= b as u64;
        hash = hash.wrapping_mul(FNV_PRIME);
    }
    hash
}

fn fnv1a64_hashes(hashes: &[u64]) -> u64 {
    let mut hash = FNV_OFFSET_BASIS;
    for &val in hashes {
        for b in val.to_le_bytes() {
            hash ^= b as u64;
            hash = hash.wrapping_mul(FNV_PRIME);
        }
    }
    hash
}

#[inline]
fn is_valid_domain_byte(b: u8) -> bool {
    b.is_ascii_alphanumeric() || b == b'.' || b == b'-'
}

fn looks_like_ip(token: &str) -> bool {
    if token.is_empty() {
        return false;
    }
    let valid = token
        .bytes()
        .all(|b| b.is_ascii_hexdigit() || b == b'.' || b == b':');
    valid && (token.contains('.') || token.contains(':'))
}

pub fn normalize_domain(raw: &str) -> Option<String> {
    let mut s = raw.trim();
    if let Some(stripped) = s.strip_prefix("*.") {
        s = stripped;
    }
    s = s.trim_end_matches('.');
    if s.is_empty() || !s.bytes().all(is_valid_domain_byte) {
        return None;
    }
    if s.starts_with('.') || s.starts_with('-') || s.ends_with('-') || s.contains("..") {
        return None;
    }
    Some(s.to_ascii_lowercase())
}

pub fn is_boilerplate_host(domain: &str) -> bool {
    BOILERPLATE_HOSTS.contains(&domain)
}

#[derive(Default)]
pub struct Builder {
    hashes: Vec<u64>,
}

impl Builder {
    pub fn new() -> Self {
        Self { hashes: Vec::new() }
    }

    pub fn add_text(&mut self, text: &str) -> BuildStats {
        let mut stats = BuildStats::default();
        for raw_line in text.lines() {
            let line = raw_line.trim();
            if line.is_empty() {
                continue;
            }
            let first = line.as_bytes()[0];
            if first == b'#' || first == b';' || first == b'!' {
                continue;
            }
            // Strip inline comments after whitespace.
            let body = line
                .split('#')
                .next()
                .unwrap_or("")
                .trim();
            if body.is_empty() {
                continue;
            }
            let mut parts = body.split_whitespace();
            let Some(first_tok) = parts.next() else {
                continue;
            };
            let domain_tok = match parts.next() {
                Some(second_tok) if looks_like_ip(first_tok) => second_tok,
                _ => first_tok,
            };
            let Some(domain) = normalize_domain(domain_tok) else {
                stats.skipped += 1;
                continue;
            };
            if !domain.contains('.') || is_boilerplate_host(&domain) {
                stats.skipped += 1;
                continue;
            }
            self.hashes.push(fnv1a64(domain.as_bytes()));
            stats.added += 1;
        }
        stats
    }

    pub fn finalize(&mut self, output_path: &Path) -> io::Result<(u64, u64)> {
        self.hashes.sort_unstable();
        self.hashes.dedup();

        let domain_count = self.hashes.len() as u64;
        let data_bytes = domain_count * 8;
        let checksum = fnv1a64_hashes(&self.hashes);

        if let Some(parent) = output_path.parent() {
            if !parent.as_os_str().is_empty() {
                fs::create_dir_all(parent)?;
            }
        }
        let tmp_path = output_path.with_extension("wb.tmp");
        {
            let mut file = File::create(&tmp_path)?;
            file.write_all(&MAGIC.to_le_bytes())?;
            file.write_all(&VERSION.to_le_bytes())?;
            file.write_all(&domain_count.to_le_bytes())?;
            file.write_all(&checksum.to_le_bytes())?;
            for &h in &self.hashes {
                file.write_all(&h.to_le_bytes())?;
            }
            file.flush()?;
        }
        fs::rename(&tmp_path, output_path)?;
        Ok((domain_count, HEADER_BYTES as u64 + data_bytes))
    }
}

pub struct Database {
    hashes: Vec<u64>,
}

impl Database {
    pub fn load(path: &Path) -> Option<Self> {
        let bytes = fs::read(path).ok()?;
        Self::from_bytes(&bytes)
    }

    pub fn from_bytes(bytes: &[u8]) -> Option<Self> {
        if bytes.len() < HEADER_BYTES {
            return None;
        }
        let magic = u32::from_le_bytes(bytes[0..4].try_into().ok()?);
        let version = u32::from_le_bytes(bytes[4..8].try_into().ok()?);
        let domain_count = u64::from_le_bytes(bytes[8..16].try_into().ok()?);
        let expected_checksum = u64::from_le_bytes(bytes[16..24].try_into().ok()?);
        if magic != MAGIC || version != VERSION {
            return None;
        }
        let expected_data_bytes = usize::try_from(domain_count.checked_mul(8)?).ok()?;
        if HEADER_BYTES.checked_add(expected_data_bytes)? != bytes.len() {
            return None;
        }
        let count = usize::try_from(domain_count).ok()?;
        let mut hashes = Vec::with_capacity(count);
        for chunk in bytes[HEADER_BYTES..].chunks_exact(8) {
            hashes.push(u64::from_le_bytes(chunk.try_into().ok()?));
        }
        if fnv1a64_hashes(&hashes) != expected_checksum {
            return None;
        }
        Some(Self { hashes })
    }

    pub fn domain_count(&self) -> u64 {
        self.hashes.len() as u64
    }

    pub fn is_blocked(&self, host: &str) -> bool {
        let Some(normalized) = normalize_domain(host) else {
            return false;
        };
        if self.contains_hash(fnv1a64(normalized.as_bytes())) {
            return true;
        }
        let mut rest = normalized.as_str();
        while let Some(dot) = rest.find('.') {
            let suffix = &rest[dot + 1..];
            if !suffix.contains('.') {
                break;
            }
            if self.contains_hash(fnv1a64(suffix.as_bytes())) {
                return true;
            }
            rest = suffix;
        }
        false
    }

    #[inline]
    fn contains_hash(&self, hash: u64) -> bool {
        self.hashes.binary_search(&hash).is_ok()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn temp_db_path(label: &str) -> std::path::PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        std::env::temp_dir().join(format!("etched_wb_{label}_{nanos}.wb"))
    }

    #[test]
    fn normalizes_and_filters_boilerplate_and_hosts_entries() {
        let mut b = Builder::new();
        let stats = b.add_text(
            "\
            # comment line
            ! adblock comment
            ; semicolon comment
            0.0.0.0 localhost
            0.0.0.0 bad-ads.example.com # inline
            127.0.0.1 TRACK.EXAMPLE.ORG.
            *.wild.example.net
            bad-ads.example.com
            notadomain
            invalid host!.com
            ",
        );
        assert_eq!(stats.added, 4);
        assert_eq!(stats.skipped, 3);

        let path = temp_db_path("basic");
        let (count, size) = b.finalize(&path).expect("finalize should succeed");
        assert_eq!(count, 3);
        assert_eq!(size, (HEADER_BYTES as u64) + 3 * 8);

        let db = Database::load(&path).expect("database should load");
        assert_eq!(db.domain_count(), 3);
        assert!(db.is_blocked("bad-ads.example.com"));
        assert!(db.is_blocked("sub.bad-ads.example.com"));
        assert!(db.is_blocked("track.example.org"));
        assert!(db.is_blocked("a.b.wild.example.net"));
        assert!(!db.is_blocked("example.com"));
        assert!(!db.is_blocked("com"));
        assert!(!db.is_blocked("good.example.com"));
        assert!(!db.is_blocked("localhost"));
        let _ = fs::remove_file(&path);
    }

    #[test]
    fn rejects_corrupted_checksum_and_bad_magic() {
        let mut b = Builder::new();
        b.add_text("casino.example");
        let path = temp_db_path("corrupt");
        b.finalize(&path).unwrap();
        let mut bytes = fs::read(&path).unwrap();
        let last = bytes.len() - 1;
        bytes[last] ^= 0xFF;
        assert!(Database::from_bytes(&bytes).is_none());

        bytes[0] = 0;
        assert!(Database::from_bytes(&bytes).is_none());
        let _ = fs::remove_file(&path);
    }
}
