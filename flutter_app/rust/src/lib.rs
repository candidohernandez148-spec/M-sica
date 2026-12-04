use std::ffi::{c_char, c_uchar};
static VERSION: &[u8] = b"0.1.0\0";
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
            if i + 4 > block.len() { return 0; }
            return u32::from_le_bytes([block[i], block[i + 1], block[i + 2], block[i + 3]]);
        }
        offset += size;
        if header & 0x80 != 0 { return 0; }
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn rejects_invalid_header() { assert_eq!(musica_flac_comment_count(b"nope".as_ptr(), 4), 0); }
    #[test] fn reads_comment_count() {
        let mut b = b"fLaC".to_vec(); b.extend_from_slice(&[0x84, 0, 0, 12]);
        b.extend_from_slice(&4u32.to_le_bytes()); b.extend_from_slice(b"rust"); b.extend_from_slice(&2u32.to_le_bytes());
        assert_eq!(musica_flac_comment_count(b.as_ptr(), b.len()), 2);
    }
}
