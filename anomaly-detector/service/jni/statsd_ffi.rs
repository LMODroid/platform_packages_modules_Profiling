/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

use crate::com_android_os_profiling_anomaly_internal_StatsdWrapper as common;
use jni::objects::{JByteArray, JClass};
use jni::sys::jint;
use jni::{EnvUnowned, Outcome};
use std::ffi::c_void;

// SAFETY: These are FFI declarations for the native APIs provided by `libstatspull`
// (AStatsManager subscription APIs). We must ensure the signatures match the C++ definitions.
unsafe extern "C" {
    /// Adds a subscription to StatsD.
    pub fn AStatsManager_addSubscription(
        subscription_config: *const u8,
        num_bytes: usize,
        callback: common::AStatsManagerSubscriptionCallback,
        cookie: *mut c_void,
    ) -> i32;

    /// Removes a subscription from StatsD.
    pub fn AStatsManager_removeSubscription(subscription_id: i32);

    /// Flushes cached data for a subscription in StatsD.
    pub fn AStatsManager_flushSubscription(subscription_id: i32);
}

/// JNI call to AStatsManager_addSubscription.
///
/// # Safety
///
/// This function is a JNI entry point. The caller (Java VM) must ensure:
/// - `env` is a valid JNI environment pointer.
/// - `subscription_config` is a valid JNI reference to a byte array.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_com_android_os_profiling_anomaly_internal_StatsdWrapper_nativeAddSubscription(
    mut env: EnvUnowned,
    _class: JClass,
    subscription_config: JByteArray,
    token: jint,
) -> jint {
    let cookie = token as isize as *mut c_void;

    let outcome = env
        .with_env(|env| -> Result<Vec<u8>, jni::errors::Error> {
            let config_bytes = env.convert_byte_array(&subscription_config)?;
            Ok(config_bytes)
        })
        .into_outcome();

    let config_bytes = match outcome {
        Outcome::Ok(bytes) => bytes,
        Outcome::Err(e) => {
            log::error!("Failed to convert byte array: {:?}", e);
            return -1;
        }
        Outcome::Panic(p) => std::panic::resume_unwind(p),
    };

    // SAFETY: We call the native `AStatsManager_addSubscription` FFI.
    // - `config_bytes.as_ptr()` and `config_bytes.len()` are valid because they come from a local `Vec<u8>`.
    // - `subscription_callback` is ABI-compatible and has its own safety documentation.
    // - `cookie` is a token cast to pointer, not dereferenced by C++ (only passed back to the callback).
    unsafe {
        AStatsManager_addSubscription(
            config_bytes.as_ptr(),
            config_bytes.len(),
            common::subscription_callback,
            cookie,
        )
    }
}

/// JNI call to AStatsManager_removeSubscription.
///
/// # Safety
///
/// This function is a JNI entry point. The caller (Java VM) must ensure:
/// - `_env` is a valid JNI environment pointer.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_com_android_os_profiling_anomaly_internal_StatsdWrapper_nativeRemoveSubscription(
    _env: EnvUnowned,
    _class: JClass,
    subscription_id: jint,
) {
    // SAFETY: We call the native `AStatsManager_removeSubscription` FFI.
    // This call is always safe to invoke as it only passes an integer ID.
    unsafe {
        AStatsManager_removeSubscription(subscription_id);
    }
}

/// JNI call to AStatsManager_flushSubscription.
///
/// # Safety
///
/// This function is a JNI entry point. The caller (Java VM) must ensure:
/// - `_env` is a valid JNI environment pointer.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_com_android_os_profiling_anomaly_internal_StatsdWrapper_nativeFlushSubscription(
    _env: EnvUnowned,
    _class: JClass,
    subscription_id: jint,
) {
    // SAFETY: We call the native `AStatsManager_flushSubscription` FFI.
    // This call is always safe to invoke as it only passes an integer ID.
    unsafe {
        AStatsManager_flushSubscription(subscription_id);
    }
}
