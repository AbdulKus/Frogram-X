use core::ffi::{CStr, c_char};
use core::slice;
use core::sync::atomic::{AtomicBool, Ordering};

pub struct LidHandle {
    model: tinylid::Model,
}

pub struct AsrHandle {
    models: tinyasr::Models,
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn frogram_lid_load(data: *const u8, len: usize) -> *mut LidHandle {
    if data.is_null() || len == 0 {
        return core::ptr::null_mut();
    }
    let bytes = unsafe { slice::from_raw_parts(data, len) };
    match tinylid::Model::from_bytes(bytes) {
        Ok(model) => Box::into_raw(Box::new(LidHandle { model })),
        Err(_) => core::ptr::null_mut(),
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn frogram_lid_free(handle: *mut LidHandle) {
    if !handle.is_null() {
        drop(unsafe { Box::from_raw(handle) });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn frogram_lid_detect(
    handle: *const LidHandle,
    pcm: *const f32,
    n: usize,
    supported_csv: *const c_char,
    out_lang: *mut c_char,
    out_cap: usize,
) -> f32 {
    let Some(h) = (unsafe { handle.as_ref() }) else {
        return -1.0;
    };
    if pcm.is_null() || n == 0 || out_lang.is_null() || out_cap < 2 {
        return -1.0;
    }
    let samples = unsafe { slice::from_raw_parts(pcm, n) };
    let allowed_owned: Vec<String> = if supported_csv.is_null() {
        Vec::new()
    } else {
        match unsafe { CStr::from_ptr(supported_csv) }.to_str() {
            Ok(s) => s
                .split(',')
                .map(str::trim)
                .filter(|v| !v.is_empty())
                .map(str::to_string)
                .collect(),
            Err(_) => Vec::new(),
        }
    };
    let allowed_refs: Vec<&str> = allowed_owned.iter().map(String::as_str).collect();

    // Skip leading silence so the fast 6s language window contains actual speech.
    let active_start = samples
        .iter()
        .position(|&s| s.abs() > 0.015)
        .map(|pos| pos.saturating_sub(3200))
        .unwrap_or(0);
    let speech = &samples[active_start..];
    let fast_n = speech.len().min(16_000 * 6);
    let mut probs = h.model.predict(&speech[..fast_n], tinylid::Mode::Fast);
    if !allowed_refs.is_empty() {
        probs = h.model.restrict(&probs, &allowed_refs);
    }

    let pick = |p: &[f32]| -> (&str, f32) {
        let top = h.model.top(p, 2);
        for &(code, score) in &top {
            if code != "other" && code != "nospeech" {
                return (code, score);
            }
        }
        top.first().copied().unwrap_or(("", 0.0))
    };

    let (mut best_code, mut best_score) = pick(&probs);
    // Retry with up to 15s of speech if the short window was uncertain.
    if (best_score < 0.45 || best_code.is_empty() || best_code == "other" || best_code == "nospeech")
        && speech.len() > fast_n
    {
        let retry_n = speech.len().min(16_000 * 15);
        let mut retry_probs = h.model.predict(&speech[..retry_n], tinylid::Mode::Fast);
        if !allowed_refs.is_empty() {
            retry_probs = h.model.restrict(&retry_probs, &allowed_refs);
        }
        let (rc, rs) = pick(&retry_probs);
        if !rc.is_empty() && rc != "other" && rc != "nospeech" && rs >= best_score {
            best_code = rc;
            best_score = rs;
        }
    }

    let bytes = best_code.as_bytes();
    if bytes.is_empty() || bytes.len() + 1 > out_cap {
        return -1.0;
    }
    unsafe {
        core::ptr::copy_nonoverlapping(bytes.as_ptr(), out_lang as *mut u8, bytes.len());
        *out_lang.add(bytes.len()) = 0;
    }
    best_score
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn frogram_asr_load(
    asr: *const u8,
    asr_len: usize,
    vad: *const u8,
    vad_len: usize,
    para: *const u8,
    para_len: usize,
    threads: u32,
) -> *mut AsrHandle {
    if asr.is_null() || asr_len == 0 || vad.is_null() || vad_len == 0 {
        return core::ptr::null_mut();
    }
    let asr_bytes = unsafe { slice::from_raw_parts(asr, asr_len) };
    let vad_bytes = unsafe { slice::from_raw_parts(vad, vad_len) };
    let Ok(mut models) = tinyasr::Models::load(tinyasr::Files {
        asr: asr_bytes,
        vad: vad_bytes,
    }) else {
        return core::ptr::null_mut();
    };
    if !para.is_null() && para_len > 0 {
        let para_bytes = unsafe { slice::from_raw_parts(para, para_len) };
        let _ = models.set_para(Some(para_bytes));
    }
    models.set_threads(threads.max(1) as usize);
    Box::into_raw(Box::new(AsrHandle { models }))
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn frogram_asr_free(handle: *mut AsrHandle) {
    if !handle.is_null() {
        drop(unsafe { Box::from_raw(handle) });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn frogram_asr_transcribe(
    handle: *const AsrHandle,
    pcm: *const f32,
    n: usize,
    lang: *const c_char,
    beam: u32,
    cancelled: *const AtomicBool,
    out_ptr: *mut *mut u8,
    out_len: *mut usize,
) -> i32 {
    let Some(h) = (unsafe { handle.as_ref() }) else {
        return -1;
    };
    if pcm.is_null() || n == 0 || out_ptr.is_null() || out_len.is_null() {
        return -1;
    }
    let samples = unsafe { slice::from_raw_parts(pcm, n) };
    let cancel_flag = if cancelled.is_null() {
        None
    } else {
        Some(unsafe { &*cancelled })
    };
    if cancel_flag.is_some_and(|c| c.load(Ordering::Relaxed)) {
        return -2;
    }

    let hint = if lang.is_null() {
        ""
    } else {
        unsafe { CStr::from_ptr(lang) }.to_str().unwrap_or("")
    };
    let model_langs = h.models.langs();
    let mut picked: Vec<&str> = Vec::new();
    if !hint.is_empty() {
        for &code in &model_langs {
            if code.eq_ignore_ascii_case(hint) {
                picked.push(code);
                break;
            }
        }
        if picked.is_empty() {
            let prefix = format!("{}_", hint.to_ascii_lowercase());
            for &code in &model_langs {
                if code.to_ascii_lowercase().starts_with(&prefix) {
                    picked.push(code);
                }
            }
        }
    }

    let beam_width = if beam > 0 {
        beam as usize
    } else {
        tinyasr::DEFAULT_BEAM
    };
    let mut text = String::new();
    let tr = tinyasr::Transcription::new(&h.models, samples, &picked, beam_width);
    for words in tr {
        if cancel_flag.is_some_and(|c| c.load(Ordering::Relaxed)) {
            return -2;
        }
        for w in words {
            if !w.join && !text.is_empty() && !text.ends_with('\n') {
                text.push(' ');
            }
            text.push_str(&w.text);
        }
    }
    if cancel_flag.is_some_and(|c| c.load(Ordering::Relaxed)) {
        return -2;
    }

    let bytes = text.into_bytes();
    let len = bytes.len();
    let mut boxed = bytes.into_boxed_slice();
    let ptr = boxed.as_mut_ptr();
    core::mem::forget(boxed);
    unsafe {
        *out_ptr = ptr;
        *out_len = len;
    }
    0
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn frogram_speech_free_buf(ptr: *mut u8, len: usize) {
    if !ptr.is_null() {
        drop(unsafe { Box::from_raw(slice::from_raw_parts_mut(ptr, len)) });
    }
}
