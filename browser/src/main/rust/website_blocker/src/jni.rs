// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Zero-dependency JNI bindings verified against Android NDK 28 jni.h (JNINativeInterface).

#![allow(non_snake_case)]

use std::ffi::{c_char, c_void, CStr, CString};
use std::path::Path;
use std::ptr;

use crate::{Builder, Database};

type Jobject = *mut c_void;
type Jstring = *mut c_void;
type Jlong = i64;
type Jboolean = u8;

const JNI_FALSE: Jboolean = 0;
const JNI_TRUE: Jboolean = 1;

// Verified indices in Android NDK 28 sysroot/usr/include/jni.h struct JNINativeInterface:
// 167: NewStringUTF, 169: GetStringUTFChars, 170: ReleaseStringUTFChars
const FN_NEW_STRING_UTF: usize = 167;
const FN_GET_STRING_UTF_CHARS: usize = 169;
const FN_RELEASE_STRING_UTF_CHARS: usize = 170;

type JNIEnv = *const *const *const c_void;
type NewStringUtfFn = unsafe extern "C" fn(JNIEnv, *const c_char) -> Jstring;
type GetStringUtfCharsFn = unsafe extern "C" fn(JNIEnv, Jstring, *mut Jboolean) -> *const c_char;
type ReleaseStringUtfCharsFn = unsafe extern "C" fn(JNIEnv, Jstring, *const c_char);

unsafe fn jstring_to_string(env: JNIEnv, value: Jstring) -> Option<String> {
    if env.is_null() || value.is_null() {
        return None;
    }
    let table = *env;
    let get_fn: GetStringUtfCharsFn = std::mem::transmute(*table.add(FN_GET_STRING_UTF_CHARS));
    let rel_fn: ReleaseStringUtfCharsFn =
        std::mem::transmute(*table.add(FN_RELEASE_STRING_UTF_CHARS));
    let chars = get_fn(env, value, ptr::null_mut());
    if chars.is_null() {
        return None;
    }
    let out = CStr::from_ptr(chars).to_string_lossy().into_owned();
    rel_fn(env, value, chars);
    Some(out)
}

unsafe fn str_to_jstring(env: JNIEnv, value: &str) -> Jstring {
    if env.is_null() {
        return ptr::null_mut();
    }
    let Ok(cstr) = CString::new(value) else {
        return ptr::null_mut();
    };
    let table = *env;
    let new_fn: NewStringUtfFn = std::mem::transmute(*table.add(FN_NEW_STRING_UTF));
    new_fn(env, cstr.as_ptr())
}

#[no_mangle]
pub extern "C" fn Java_com_etched_browser_browser_blocker_WebsiteBlockerNative_nativeCreateBuilder(
    _env: JNIEnv,
    _thiz: Jobject,
) -> Jlong {
    Box::into_raw(Box::new(Builder::new())) as Jlong
}

#[no_mangle]
pub extern "C" fn Java_com_etched_browser_browser_blocker_WebsiteBlockerNative_nativeAddText(
    env: JNIEnv,
    _thiz: Jobject,
    builder_ptr: Jlong,
    text: Jstring,
) -> Jstring {
    if builder_ptr == 0 {
        return unsafe { str_to_jstring(env, r#"{"added":0,"skipped":0}"#) };
    }
    let Some(content) = (unsafe { jstring_to_string(env, text) }) else {
        return unsafe { str_to_jstring(env, r#"{"added":0,"skipped":0}"#) };
    };
    let builder = unsafe { &mut *(builder_ptr as *mut Builder) };
    let stats = builder.add_text(&content);
    let json = format!(r#"{{"added":{},"skipped":{}}}"#, stats.added, stats.skipped);
    unsafe { str_to_jstring(env, &json) }
}

#[no_mangle]
pub extern "C" fn Java_com_etched_browser_browser_blocker_WebsiteBlockerNative_nativeFinalizeBuilder(
    env: JNIEnv,
    _thiz: Jobject,
    builder_ptr: Jlong,
    output_path: Jstring,
) -> Jstring {
    if builder_ptr == 0 {
        return unsafe {
            str_to_jstring(env, r#"{"success":false,"domainCount":0,"sizeBytes":0}"#)
        };
    }
    let Some(path) = (unsafe { jstring_to_string(env, output_path) }) else {
        return unsafe {
            str_to_jstring(env, r#"{"success":false,"domainCount":0,"sizeBytes":0}"#)
        };
    };
    let builder = unsafe { &mut *(builder_ptr as *mut Builder) };
    let json = match builder.finalize(Path::new(&path)) {
        Ok((count, size)) => format!(
            r#"{{"success":true,"domainCount":{count},"sizeBytes":{size}}}"#
        ),
        Err(_) => r#"{"success":false,"domainCount":0,"sizeBytes":0}"#.to_string(),
    };
    unsafe { str_to_jstring(env, &json) }
}

#[no_mangle]
pub extern "C" fn Java_com_etched_browser_browser_blocker_WebsiteBlockerNative_nativeDestroyBuilder(
    _env: JNIEnv,
    _thiz: Jobject,
    builder_ptr: Jlong,
) {
    if builder_ptr != 0 {
        unsafe {
            drop(Box::from_raw(builder_ptr as *mut Builder));
        }
    }
}

#[no_mangle]
pub extern "C" fn Java_com_etched_browser_browser_blocker_WebsiteBlockerNative_nativeLoadDatabase(
    env: JNIEnv,
    _thiz: Jobject,
    path: Jstring,
) -> Jlong {
    let Some(path_str) = (unsafe { jstring_to_string(env, path) }) else {
        return 0;
    };
    match Database::load(Path::new(&path_str)) {
        Some(db) => Box::into_raw(Box::new(db)) as Jlong,
        None => 0,
    }
}

#[no_mangle]
pub extern "C" fn Java_com_etched_browser_browser_blocker_WebsiteBlockerNative_nativeIsBlocked(
    env: JNIEnv,
    _thiz: Jobject,
    handle: Jlong,
    host: Jstring,
) -> Jboolean {
    if handle == 0 {
        return JNI_FALSE;
    }
    let Some(host_str) = (unsafe { jstring_to_string(env, host) }) else {
        return JNI_FALSE;
    };
    let db = unsafe { &*(handle as *const Database) };
    if db.is_blocked(&host_str) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "C" fn Java_com_etched_browser_browser_blocker_WebsiteBlockerNative_nativeDomainCount(
    _env: JNIEnv,
    _thiz: Jobject,
    handle: Jlong,
) -> Jlong {
    if handle == 0 {
        return 0;
    }
    let db = unsafe { &*(handle as *const Database) };
    db.domain_count() as Jlong
}

#[no_mangle]
pub extern "C" fn Java_com_etched_browser_browser_blocker_WebsiteBlockerNative_nativeUnloadDatabase(
    _env: JNIEnv,
    _thiz: Jobject,
    handle: Jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut Database));
        }
    }
}
