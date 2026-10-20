//! Docunote 수식 엔진 — typst 수식 하나를 조판해 엔진과 무관한 레코드로 돌려준다.
//!
//! 앱(Kotlin)과의 경계는 JNI 진입점([`jni`] 모듈)뿐이다. 엔진의 외부 접점은 [`world::FormulaWorld`] 가 막는다
//! (파일 읽기 오류 · 날짜 없음 · 패키지 내려받기 없음 — ADR-0279). 수식을 문서로 감싸는 형상은 [`wrap`],
//! 조판과 결과 레코드는 [`record`] 가 정한다.

pub mod jni;
pub mod record;
pub mod world;
pub mod wrap;

#[cfg(feature = "test-hooks")]
pub mod test_hooks;

/// 내장한 typst 엔진의 판. `Cargo.toml` 의 정확 판 지정 · `Cargo.lock` 과 같아야 한다(앱 쪽 가드가 대조한다).
pub const ENGINE_VERSION: &str = "typst 0.15.1";
