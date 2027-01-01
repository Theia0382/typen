//! JNI 진입점 — `com.starpiece.typen.formula.adapter.typst.engine.TypstNativeBinding` 의 `external` 선언과 짝이다.
//!
//! 모든 진입점은 패닉을 잡는다 — Rust 패닉이 JNI 경계를 넘으면 정의되지 않은 동작이다. 조판 중 패닉은 "엔진 패닉"
//! 레코드로, 그 밖의 진입점의 패닉은 실패 값(핸들 0 · null)으로 돌려준다. 핸들(World)은 만든 스레드에서만 쓴다.

use std::panic::{AssertUnwindSafe, catch_unwind};

use jni::JNIEnv;
use jni::objects::{JByteArray, JObject, JString};
use jni::sys::{jbyteArray, jdouble, jint, jlong, jstring};

use crate::ENGINE_VERSION;
use crate::record::{Diagnostic, panic_record, source_error_record, typeset};
use crate::world::FormulaWorld;
use crate::wrap::Display;

/// `nativeCreate(mathFont: ByteArray, textFont: ByteArray): Long` — World 핸들. 폰트를 읽지 못하면 0.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_starpiece_typen_formula_adapter_typst_engine_TypstNativeBinding_nativeCreate(
    env: JNIEnv,
    _this: JObject,
    math_font: JByteArray,
    text_font: JByteArray,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| {
        let (Ok(math), Ok(text)) = (env.convert_byte_array(&math_font), env.convert_byte_array(&text_font)) else {
            return 0;
        };
        match FormulaWorld::new(math, text) {
            Some(world) => Box::into_raw(Box::new(world)) as jlong,
            None => 0,
        }
    }))
    .unwrap_or(0)
}

/// `nativeTypeset(handle: Long, source: String, display: Int, sizePt: Double): ByteArray` — 레코드 v1.
/// 성공 · 소스 오류 · 엔진 패닉을 모두 레코드로 돌려주고 예외를 던지지 않는다.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_starpiece_typen_formula_adapter_typst_engine_TypstNativeBinding_nativeTypeset(
    mut env: JNIEnv,
    _this: JObject,
    handle: jlong,
    source: JString,
    display: jint,
    size_pt: jdouble,
) -> jbyteArray {
    let record = catch_unwind(AssertUnwindSafe(|| {
        if handle == 0 {
            return panic_record("formula engine handle is null");
        }
        let source: String = match env.get_string(&source) {
            Ok(s) => s.into(),
            Err(e) => return panic_record(&format!("cannot read formula source: {e}")),
        };
        #[cfg(feature = "test-hooks")]
        if source == crate::test_hooks::PANIC_SOURCE {
            panic!("test-hooks panic marker");
        }
        let Some(display) = Display::from_jni(display) else {
            return source_error_record(&[Diagnostic { message: format!("invalid display: {display}"), range: None }]);
        };
        // SAFETY: 핸들은 nativeCreate 가 만든 Box 이고, 앱은 만든 스레드에서만 그 핸들을 쓴다.
        let world = unsafe { &mut *(handle as *mut FormulaWorld) };
        typeset(world, &source, display, size_pt)
    }))
    .unwrap_or_else(|payload| panic_record(&panic_message(payload.as_ref())));
    match env.byte_array_from_slice(&record) {
        Ok(array) => array.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// `nativeDestroy(handle: Long)` — World 해제. 0 이면 아무것도 하지 않는다.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_starpiece_typen_formula_adapter_typst_engine_TypstNativeBinding_nativeDestroy(
    _env: JNIEnv,
    _this: JObject,
    handle: jlong,
) {
    if handle != 0 {
        let _ = catch_unwind(|| {
            // SAFETY: 핸들은 nativeCreate 가 만든 Box 이고 한 번만 해제된다.
            drop(unsafe { Box::from_raw(handle as *mut FormulaWorld) });
        });
    }
}

/// `nativeEngineVersion(): String` — 내장 엔진 판. 만들지 못하면 null.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_starpiece_typen_formula_adapter_typst_engine_TypstNativeBinding_nativeEngineVersion(
    env: JNIEnv,
    _this: JObject,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| match env.new_string(ENGINE_VERSION) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }))
    .unwrap_or(std::ptr::null_mut())
}

fn panic_message(payload: &(dyn std::any::Any + Send)) -> String {
    let detail = payload
        .downcast_ref::<&str>()
        .map(|s| s.to_string())
        .or_else(|| payload.downcast_ref::<String>().cloned())
        .unwrap_or_else(|| "unknown panic".to_string());
    format!("formula engine panicked: {detail}")
}
