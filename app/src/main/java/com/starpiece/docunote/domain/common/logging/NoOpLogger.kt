package com.starpiece.docunote.domain.common.logging

/**
 * 모든 로그를 부수효과 없이 버리는 [Logger] 구현.
 *
 * 테스트 전용이 아니다 — 로거 인자의 생성자 기본값(레이아웃 엔진 · 편집 엔진 구현 · 편집
 * ViewModel)이며, 로거를 넘기지 않는 PDF · 썸네일 격리 렌더 스택의 레이아웃 엔진과 자동
 * 저장 컨트롤러의 무동작 인스턴스(`AutoSaveController.noOp`)처럼 생산 경로에서도 쓰인다.
 * 그 경로들의 로그는 기록되지 않는다.
 */
object NoOpLogger : Logger {
    /**
     * Verbose log - no operation.
     */
    override fun verbose(tag: String, message: String) {}

    /**
     * Debug log - no operation.
     */
    override fun debug(tag: String, message: String) {}

    /**
     * Info log - no operation.
     */
    override fun info(tag: String, message: String) {}

    /**
     * Warning log - no operation.
     */
    override fun warning(tag: String, message: String) {}

    /**
     * Error log - no operation.
     */
    override fun error(tag: String, message: String, throwable: Throwable?) {}
}
