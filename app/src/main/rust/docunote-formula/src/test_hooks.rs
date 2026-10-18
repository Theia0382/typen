//! 호스트 테스트 빌드(`test-hooks` 기능) 전용 표지. Android 빌드에는 이 모듈이 없다.

/// `nativeTypeset` 이 이 소스를 받으면 컴파일 전에 패닉한다 — 진입점의 패닉 경계와 앱 쪽 World 교체를 함께
/// 지나게 하는 테스트 경로다.
pub const PANIC_SOURCE: &str = "#docunote-test-hooks-panic";
