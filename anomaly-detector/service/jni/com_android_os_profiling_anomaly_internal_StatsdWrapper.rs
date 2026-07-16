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

use jni::objects::{GlobalRef, JByteArray, JClass, JValue};
use jni::sys::jint;
use jni::{Env, EnvUnowned, JavaVM, Outcome, jni_sig, jni_str};
use std::ffi::c_void;
use std::sync::RwLock;

#[allow(dead_code)]
/// Callback type for StatsD subscriptions.
pub(crate) type AStatsManagerSubscriptionCallback = unsafe extern "C" fn(
    subscription_id: i32,
    reason: i32,
    payload: *const u8,
    num_bytes: usize,
    cookie: *mut c_void,
);

struct SubscriptionContext {
    vm: JavaVM,
    class_ref: GlobalRef<JClass<'static>>,
}

static CONTEXT: RwLock<Option<SubscriptionContext>> = RwLock::new(None);

/// Callback function invoked by StatsD when subscription data is available.
///
/// Flow control / load handling: StatsD is expected to send a low number of events and has
/// internal throttling/flow control. The static method called is not doing blocking or expensive
/// operations.
///
/// # Safety
///
/// This function is called from C++ (StatsD). The caller must ensure that:
/// - `payload` is a valid, aligned, non-null pointer to a buffer of `num_bytes` size if `num_bytes > 0`.
/// - The memory pointed to by `payload` is not mutated or freed for the duration of this call.
pub(crate) unsafe extern "C" fn subscription_callback(
    subscription_id: i32,
    reason: i32,
    payload: *const u8,
    num_bytes: usize,
    cookie: *mut c_void,
) {
    let token = cookie as isize as jint;

    let ctx_guard = match CONTEXT.read() {
        Ok(guard) => guard,
        Err(err) => {
            log::error!("CONTEXT RwLock poisoned in callback: {:?}", err);
            return;
        }
    };
    let ctx = match &*ctx_guard {
        Some(c) => c,
        None => {
            log::error!("CONTEXT not initialized in callback");
            return;
        }
    };

    // SAFETY: We are creating a Rust slice from a raw pointer and length passed from StatsD.
    // Based on the safety contract of this function, we assume `payload` is valid if `num_bytes > 0`.
    // We handle `num_bytes == 0` or null pointer safely by returning an empty slice.
    // The slice is only used synchronously within this call to copy data to Java.
    let payload_slice = if num_bytes == 0 || payload.is_null() {
        &[] as &[u8]
    } else {
        // SAFETY: `payload` is guaranteed to be valid by the callback contract.
        unsafe { std::slice::from_raw_parts(payload, num_bytes) }
    };

    // Evaluate if the thread is already attached.
    // We do not permanently attach as daemon because it is too risky and complex
    // in the interaction with Binder thread pools (which manage these threads).
    let res = ctx.vm.with_local_frame(16, |env| {
        execute_callback(env, &ctx.class_ref, subscription_id, reason, payload_slice, token)
    });

    let res = match res {
        Err(jni::errors::Error::JniCall(jni::errors::JniError::ThreadDetached)) => {
            ctx.vm.attach_current_thread(|env| {
                execute_callback(env, &ctx.class_ref, subscription_id, reason, payload_slice, token)
            })
        }
        other => other,
    };

    if let Err(e) = res {
        // log spam: the callback should not throw exceptions under normal operations, so rare
        // event and only if a statsd rule is active.
        log::error!("Failed JNI static callback: {:?}", e);
    }
}

fn execute_callback(
    env: &mut Env,
    class_ref: &GlobalRef<JClass<'static>>,
    subscription_id: i32,
    reason: i32,
    payload_slice: &[u8],
    token: jint,
) -> Result<(), jni::errors::Error> {
    let j_payload = env.byte_array_from_slice(payload_slice)?;
    let res = env.call_static_method(
        class_ref,
        jni_str!("onSubscriptionDataStatic"),
        jni_sig!("(II[BI)V"),
        &[
            JValue::Int(subscription_id as jint),
            JValue::Int(reason as jint),
            (&j_payload).into(),
            JValue::Int(token),
        ],
    );
    if env.exception_check() {
        // Log the exception stack trace to logcat before clearing it.
        env.exception_describe();
        env.exception_clear();
    }
    res?;
    Ok(())
}

/// Saves the Java VM and class used for callbacks.
///
/// # Safety
///
/// This function is a JNI entry point. The caller (Java VM) must ensure:
/// - `env` is a valid JNI environment pointer.
/// - `class` is a valid JNI reference to the `StatsdWrapper` class.
///
/// We safely store the `JavaVM` (which is thread-safe and valid for the lifetime of the process)
/// and promote the `class` reference to a `GlobalRef` so it remains valid across callback sessions.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_com_android_os_profiling_anomaly_internal_StatsdWrapper_nativeSetup(
    mut env: EnvUnowned,
    class: JClass,
) {
    let outcome = env
        .with_env(|env| -> Result<(JavaVM, GlobalRef<JClass<'static>>), jni::errors::Error> {
            let vm = env.get_java_vm()?;
            let class_ref = env.new_global_ref(&class)?;
            Ok((vm, class_ref))
        })
        .into_outcome();

    let (vm, class_ref) = match outcome {
        Outcome::Ok(res) => res,
        Outcome::Err(e) => {
            log::error!("nativeSetup JNI calls failed: {:?}", e);
            return;
        }
        Outcome::Panic(p) => std::panic::resume_unwind(p),
    };

    let mut guard = match CONTEXT.write() {
        Ok(guard) => guard,
        Err(err) => {
            log::error!("CONTEXT RwLock poisoned in nativeSetup: {:?}", err);
            return;
        }
    };
    *guard = Some(SubscriptionContext { vm, class_ref });
}

/// JNI call to inject test data into the subscription callback.
///
/// # Safety
///
/// This function is a JNI entry point. The caller (Java VM) must ensure:
/// - `env` is a valid JNI environment pointer.
/// - `test_data` is a valid JNI reference to a byte array.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_com_android_os_profiling_anomaly_internal_StatsdWrapper_nativeInjectTestData(
    mut env: EnvUnowned,
    _class: JClass,
    test_data: JByteArray,
    subscription_id: jint,
    reason: jint,
    token: jint,
) {
    let outcome = env
        .with_env(|env| -> Result<Vec<u8>, jni::errors::Error> {
            let data = env.convert_byte_array(&test_data)?;
            Ok(data)
        })
        .into_outcome();

    let data = match outcome {
        Outcome::Ok(d) => d,
        Outcome::Err(e) => {
            log::error!("Failed to convert JByteArray for injection: {:?}", e);
            return;
        }
        Outcome::Panic(p) => std::panic::resume_unwind(p),
    };

    let cookie = token as isize as *mut c_void;
    // SAFETY: We pass `data.as_ptr()` which is valid for the duration of this call
    // as `data` (Vec) is alive. `subscription_callback` runs synchronously and copies
    // the data before returning. `cookie` is a token cast to pointer and not dereferenced.
    unsafe {
        subscription_callback(subscription_id, reason, data.as_ptr(), data.len(), cookie);
    }
}
