use std::ffi::{c_char, c_uchar};
use std::collections::VecDeque;
use std::sync::{Mutex, OnceLock};

const LYRICS_CACHE_MAX_ENTRIES: usize = 64;
const LYRICS_CACHE_MAX_BYTES: usize = 512 * 1024;
const LYRICS_CACHE_MAX_ENTRY_BYTES: usize = 64 * 1024;

// Keep the exact metadata bytes as the cache key. A hash-only key can collide
// and return another track's lyrics when two inputs share a hash and length.
type LyricsCacheEntry = (Vec<u8>, Vec<u8>);
static LYRICS_CACHE: OnceLock<Mutex<VecDeque<LyricsCacheEntry>>> = OnceLock::new();

fn lyrics_cache() -> &'static Mutex<VecDeque<LyricsCacheEntry>> {
    LYRICS_CACHE.get_or_init(|| Mutex::new(VecDeque::new()))
}

fn lyrics_cache_index(cache: &VecDeque<LyricsCacheEntry>, metadata: &[u8]) -> Option<usize> {
    cache.iter().position(|(cached_metadata, _)| cached_metadata.as_slice() == metadata)
}
static VERSION: &[u8] = b"0.5.0\0";
#[no_mangle]
pub extern "C" fn musica_engine_version() -> *const c_char { VERSION.as_ptr() as *const c_char }

/// Counts Vorbis comments in a FLAC metadata stream without decoding audio.
#[no_mangle]
pub extern "C" fn musica_flac_comment_count(data: *const c_uchar, len: usize) -> u32 {
    if data.is_null() || len < 4 { return 0; }
    let bytes = unsafe { std::slice::from_raw_parts(data, len) };
    if &bytes[0..4] != b"fLaC" { return 0; }
    let mut offset = 4usize;
    loop {
        if offset + 4 > bytes.len() { return 0; }
        let header = bytes[offset]; let kind = header & 0x7f;
        let size = ((bytes[offset + 1] as usize) << 16) | ((bytes[offset + 2] as usize) << 8) | bytes[offset + 3] as usize;
        offset += 4;
        if offset.checked_add(size).map_or(true, |end| end > bytes.len()) { return 0; }
        if kind == 4 && size >= 8 {
            let block = &bytes[offset..offset + size];
            let vendor = u32::from_le_bytes([block[0], block[1], block[2], block[3]]) as usize;
            let i = 4usize.saturating_add(vendor);
            if i.checked_add(4).map_or(true, |end| end > block.len()) { return 0; }
            return u32::from_le_bytes([block[i], block[i + 1], block[i + 2], block[i + 3]]);
        }
        offset += size;
        if header & 0x80 != 0 { return 0; }
    }
}

/// Copies the UTF-8 value of a Vorbis comment into caller-provided memory.
/// Returns the required byte count, or zero when the key is absent/invalid.
#[no_mangle]
pub extern "C" fn musica_flac_find_comment(
    data: *const c_uchar,
    len: usize,
    key: *const c_char,
    output: *mut c_uchar,
    output_capacity: usize,
) -> usize {
    if data.is_null() || key.is_null() || len < 8 { return 0; }
    let key_bytes = unsafe { std::ffi::CStr::from_ptr(key) }.to_bytes();
    let bytes = unsafe { std::slice::from_raw_parts(data, len) };
    if &bytes[0..4] != b"fLaC" { return 0; }
    let mut offset = 4usize;
    loop {
        if offset + 4 > bytes.len() { return 0; }
        let header = bytes[offset];
        let kind = header & 0x7f;
        let size = ((bytes[offset + 1] as usize) << 16)
            | ((bytes[offset + 2] as usize) << 8)
            | bytes[offset + 3] as usize;
        offset += 4;
        let Some(end) = offset.checked_add(size) else { return 0; };
        if end > bytes.len() { return 0; }
        if kind == 4 && size >= 8 {
            let block = &bytes[offset..end];
            let vendor_len = u32::from_le_bytes([block[0], block[1], block[2], block[3]]) as usize;
            let Some(mut cursor) = 4usize.checked_add(vendor_len) else { return 0; };
            if cursor.checked_add(4).map_or(true, |end| end > block.len()) { return 0; }
            let count = u32::from_le_bytes([block[cursor], block[cursor + 1], block[cursor + 2], block[cursor + 3]]);
            cursor += 4;
            for _ in 0..count {
                if cursor.checked_add(4).map_or(true, |end| end > block.len()) { return 0; }
                let value_len = u32::from_le_bytes([block[cursor], block[cursor + 1], block[cursor + 2], block[cursor + 3]]) as usize;
                cursor += 4;
                let Some(value_end) = cursor.checked_add(value_len) else { return 0; };
                if value_end > block.len() { return 0; }
                let entry = &block[cursor..value_end];
                if let Some(separator) = entry.iter().position(|byte| *byte == b'=') {
                    let field = &entry[..separator];
                    let matches_key = field.eq_ignore_ascii_case(key_bytes)
                        || (field.len() > key_bytes.len()
                            && field[..key_bytes.len()].eq_ignore_ascii_case(key_bytes)
                            && matches!(field[key_bytes.len()], b'-' | b'['));
                    if matches_key {
                        let value = &entry[separator + 1..];
                        // Ignore empty duplicate fields and continue looking for a usable value.
                        if !value.is_empty() {
                            if !output.is_null() && output_capacity >= value.len() {
                                unsafe { std::ptr::copy_nonoverlapping(value.as_ptr(), output, value.len()); }
                            }
                            return value.len();
                        }
                    }
                }
                cursor = value_end;
            }
            return 0;
        }
        offset = end;
        if header & 0x80 != 0 { return 0; }
    }
}

/// Extracts the best embedded lyrics field in one pass over a FLAC Vorbis
/// Comment block. Preferred fields are SYNCEDLYRICS, SYNCED LYRICS,
/// LYRICS, UNSYNCEDLYRICS and UNSYNCED LYRICS, in that order.
/// Language-suffixed variants such as LYRICS[eng] are accepted.
/// Returns the required output size; copies only when the buffer is large enough.
#[no_mangle]
pub extern "C" fn musica_flac_find_lyrics(
    data: *const c_uchar,
    len: usize,
    output: *mut c_uchar,
    output_capacity: usize,
) -> usize {
    if data.is_null() || len < 8 { return 0; }
    let bytes = unsafe { std::slice::from_raw_parts(data, len) };
    if &bytes[0..4] != b"fLaC" { return 0; }
    if let Ok(mut cache) = lyrics_cache().lock() {
        if let Some(index) = lyrics_cache_index(&cache, bytes) {
            if let Some(entry) = cache.remove(index) {
                let required = entry.1.len();
                if !output.is_null() && output_capacity >= required && required > 0 {
                    unsafe { std::ptr::copy_nonoverlapping(entry.1.as_ptr(), output, required); }
                }
                cache.push_front(entry);
                return required;
            }
        }
    }
    let mut offset = 4usize;
    loop {
        if offset.checked_add(4).map_or(true, |end| end > bytes.len()) { return 0; }
        let header = bytes[offset];
        let kind = header & 0x7f;
        let size = ((bytes[offset + 1] as usize) << 16)
            | ((bytes[offset + 2] as usize) << 8)
            | bytes[offset + 3] as usize;
        offset += 4;
        let Some(end) = offset.checked_add(size) else { return 0; };
        if end > bytes.len() { return 0; }
        if kind == 4 {
            if size < 8 { return 0; }
            let block = &bytes[offset..end];
            let vendor_len = u32::from_le_bytes([block[0], block[1], block[2], block[3]]) as usize;
            let Some(mut cursor) = 4usize.checked_add(vendor_len) else { return 0; };
            if cursor.checked_add(4).map_or(true, |value| value > block.len()) { return 0; }
            let count = u32::from_le_bytes([block[cursor], block[cursor + 1], block[cursor + 2], block[cursor + 3]]);
            cursor += 4;
            let mut best: Option<(u8, &[u8])> = None;
            for _ in 0..count {
                if cursor.checked_add(4).map_or(true, |value| value > block.len()) { return 0; }
                let value_len = u32::from_le_bytes([block[cursor], block[cursor + 1], block[cursor + 2], block[cursor + 3]]) as usize;
                cursor += 4;
                let Some(value_end) = cursor.checked_add(value_len) else { return 0; };
                if value_end > block.len() { return 0; }
                let entry = &block[cursor..value_end];
                if let Some(separator) = entry.iter().position(|byte| *byte == b'=') {
                    let field = &entry[..separator];
                    let names: [&[u8]; 5] = [
                        b"SYNCEDLYRICS", b"SYNCED LYRICS", b"LYRICS",
                        b"UNSYNCEDLYRICS", b"UNSYNCED LYRICS"
                    ];
                    for (rank, name) in names.iter().enumerate() {
                        let matches = field.eq_ignore_ascii_case(name)
                            || (field.len() > name.len()
                                && field[..name.len()].eq_ignore_ascii_case(name)
                                && matches!(field[name.len()], b'-' | b'['));
                        if matches {
                            let value = &entry[separator + 1..];
                            if !value.is_empty() && best.as_ref().map_or(true, |(current, _)| rank < *current as usize) {
                                best = Some((rank as u8, value));
                            }
                            break;
                        }
                    }
                }
                cursor = value_end;
            }
            if let Some((_, value)) = best {
                let required = value.len();
                if !output.is_null() && output_capacity >= required {
                    unsafe { std::ptr::copy_nonoverlapping(value.as_ptr(), output, required); }
                }
                if required > 0
                    && required <= LYRICS_CACHE_MAX_ENTRY_BYTES
                    && bytes.len() <= LYRICS_CACHE_MAX_ENTRY_BYTES
                {
                    if let Ok(mut cache) = lyrics_cache().lock() {
                        if let Some(index) = lyrics_cache_index(&cache, bytes) {
                            cache.remove(index);
                        }
                        cache.push_front((bytes.to_vec(), value.to_vec()));
                        let mut cached_bytes: usize = cache
                            .iter()
                            .map(|(metadata, lyrics)| metadata.len() + lyrics.len())
                            .sum();
                        while cache.len() > LYRICS_CACHE_MAX_ENTRIES
                            || cached_bytes > LYRICS_CACHE_MAX_BYTES
                        {
                            if let Some((metadata, lyrics)) = cache.pop_back() {
                                cached_bytes = cached_bytes
                                    .saturating_sub(metadata.len() + lyrics.len());
                            } else {
                                break;
                            }
                        }
                    }
                }
                return required;
            }
            return 0;
        }
        offset = end;
        if header & 0x80 != 0 { return 0; }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lyrics_cache_matches_exact_metadata_bytes() {
        let mut cache = VecDeque::new();
        cache.push_back((b"metadata A".to_vec(), b"lyrics A".to_vec()));
        assert_eq!(lyrics_cache_index(&cache, b"metadata A"), Some(0));
        assert_eq!(lyrics_cache_index(&cache, b"metadata B"), None);
    }

    #[test] fn extracts_embedded_lyrics_comment() {
        let value = b"line one\\nline two";
        let mut entry = b"LYRICS=".to_vec();
        entry.extend_from_slice(value);
        let mut block = Vec::new();
        block.extend_from_slice(&4u32.to_le_bytes());
        block.extend_from_slice(b"rust");
        block.extend_from_slice(&1u32.to_le_bytes());
        block.extend_from_slice(&(entry.len() as u32).to_le_bytes());
        block.extend_from_slice(&entry);
        let mut flac = b"fLaC".to_vec();
        flac.extend_from_slice(&[0x84, 0, 0, block.len() as u8]);
        flac.extend_from_slice(&block);
        let mut output = vec![0u8; 128];
        let key = std::ffi::CString::new("lyrics").unwrap();
        let length = musica_flac_find_comment(flac.as_ptr(), flac.len(), key.as_ptr(), output.as_mut_ptr(), output.len());
        assert_eq!(&output[..length], value);
    }
    #[test] fn extracts_language_variant_and_skips_empty_lyrics_value() {
        let entries: [&[u8]; 2] = [b"LYRICS=", b"LYRICS[eng]=first line\\nsecond line"];
        let mut block = Vec::new();
        block.extend_from_slice(&4u32.to_le_bytes());
        block.extend_from_slice(b"rust");
        block.extend_from_slice(&(entries.len() as u32).to_le_bytes());
        for entry in entries {
            block.extend_from_slice(&(entry.len() as u32).to_le_bytes());
            block.extend_from_slice(entry);
        }
        let mut flac = b"fLaC".to_vec();
        flac.extend_from_slice(&[0x84, 0, 0, block.len() as u8]);
        flac.extend_from_slice(&block);
        let mut output = vec![0u8; 128];
        let key = std::ffi::CString::new("LYRICS").unwrap();
        let length = musica_flac_find_comment(
            flac.as_ptr(), flac.len(), key.as_ptr(), output.as_mut_ptr(), output.len()
        );
        assert_eq!(&output[..length], b"first line\\nsecond line");
    }
    #[test]
    fn rejects_truncated_vorbis_comment_without_reading_past_buffer() {
        let mut flac = b"fLaC".to_vec();
        flac.extend_from_slice(&[0x84, 0, 0, 12]);
        flac.extend_from_slice(&[4, 0, 0, 0, 0, 0, 0, 0]);
        assert_eq!(musica_flac_comment_count(flac.as_ptr(), flac.len()), 0);
        let key = std::ffi::CString::new("LYRICS").unwrap();
        let mut output = [0u8; 16];
        assert_eq!(
            musica_flac_find_comment(
                flac.as_ptr(), flac.len(), key.as_ptr(), output.as_mut_ptr(), output.len()
            ),
            0
        );
    }

    #[test]
    fn reports_required_comment_size_when_output_buffer_is_too_small() {
        let value = b"long embedded lyric";
        let mut entry = b"LYRICS=".to_vec();
        entry.extend_from_slice(value);
        let mut block = Vec::new();
        block.extend_from_slice(&4u32.to_le_bytes());
        block.extend_from_slice(b"rust");
        block.extend_from_slice(&1u32.to_le_bytes());
        block.extend_from_slice(&(entry.len() as u32).to_le_bytes());
        block.extend_from_slice(&entry);
        let mut flac = b"fLaC".to_vec();
        flac.extend_from_slice(&[0x84, 0, 0, block.len() as u8]);
        flac.extend_from_slice(&block);
        let key = std::ffi::CString::new("LYRICS").unwrap();
        let mut output = [0xAAu8; 4];
        let required = musica_flac_find_comment(
            flac.as_ptr(), flac.len(), key.as_ptr(), output.as_mut_ptr(), output.len()
        );
        assert_eq!(required, value.len());
        assert_eq!(output, [0xAA; 4]);
    }

    #[test]
    fn extracts_preferred_lyrics_field_in_one_pass() {
        let entries: [&[u8]; 3] = [
            b"UNSYNCEDLYRICS=plain text",
            b"LYRICS[eng]=preferred lyrics",
            b"SYNCEDLYRICS=[00:01.00]synced lyrics",
        ];
        let mut block = Vec::new();
        block.extend_from_slice(&4u32.to_le_bytes());
        block.extend_from_slice(b"rust");
        block.extend_from_slice(&(entries.len() as u32).to_le_bytes());
        for entry in entries {
            block.extend_from_slice(&(entry.len() as u32).to_le_bytes());
            block.extend_from_slice(entry);
        }
        let mut flac = b"fLaC".to_vec();
        flac.extend_from_slice(&[0x84, 0, 0, block.len() as u8]);
        flac.extend_from_slice(&block);
        let mut output = vec![0u8; 128];
        let length = musica_flac_find_lyrics(
            flac.as_ptr(), flac.len(), output.as_mut_ptr(), output.len()
        );
        assert_eq!(&output[..length], b"[00:01.00]synced lyrics");
    }

    #[test]
    fn lyrics_extraction_reports_required_size_without_partial_copy() {
        let value = b"lyrics longer than buffer";
        let mut entry = b"LYRICS=".to_vec();
        entry.extend_from_slice(value);
        let mut block = Vec::new();
        block.extend_from_slice(&4u32.to_le_bytes());
        block.extend_from_slice(b"rust");
        block.extend_from_slice(&1u32.to_le_bytes());
        block.extend_from_slice(&(entry.len() as u32).to_le_bytes());
        block.extend_from_slice(&entry);
        let mut flac = b"fLaC".to_vec();
        flac.extend_from_slice(&[0x84, 0, 0, block.len() as u8]);
        flac.extend_from_slice(&block);
        let mut output = [0xAAu8; 4];
        let required = musica_flac_find_lyrics(
            flac.as_ptr(), flac.len(), output.as_mut_ptr(), output.len()
        );
        assert_eq!(required, value.len());
        assert_eq!(output, [0xAA; 4]);
    }

    #[test] fn rejects_invalid_header() { assert_eq!(musica_flac_comment_count(b"nope".as_ptr(), 4), 0); }
    #[test] fn reads_comment_count() {
        let mut b = b"fLaC".to_vec(); b.extend_from_slice(&[0x84, 0, 0, 12]);
        b.extend_from_slice(&4u32.to_le_bytes()); b.extend_from_slice(b"rust"); b.extend_from_slice(&2u32.to_le_bytes());
        assert_eq!(musica_flac_comment_count(b.as_ptr(), b.len()), 2);
    }
}
