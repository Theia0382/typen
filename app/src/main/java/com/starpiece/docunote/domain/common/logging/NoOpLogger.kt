package com.starpiece.docunote.domain.common.logging

/**
 * 모든 로그를 부수효과 없이 버리는 [Logger] 구현.
 *
 * DI 가 만드는 로그 발신자 가운데 생성자 기본값을 두는 것(domain 엔진 · data 저장소 · 직렬화기 · 파일 연산 · 편집 ·
 * 손글씨 · 도형 · 이미지 ViewModel)의 기본값이다. 앱 조립은 DI 결선이 실 구현을 넘기므로, 기본값은 관측이 필요 없는 테스트 조립이 쓴다. 생산
 * 경로에서는 자동 저장 컨트롤러의 무동작 인스턴스(`AutoSaveController.noOp`)가 쓰며, 그 경로의
 * 로그는 기록되지 않는다.
 */
object NoOpLogger : Logger {
    /**
     * Verbose log - no operation.
     */
    override fun verbose(tag: String, message: String) {}

    /**
     * Debug log - no operation.
     */
    override fun debug(tag: String, message: String, throwable: Throwable?) {}

    /**
     * Info log - no operation.
     */
    override fun info(tag: String, message: String) {}

    /**
     * Warning log - no operation.
     */
    override fun warning(tag: String, message: String, throwable: Throwable?) {}

    /**
     * Error log - no operation.
     */
    override fun error(tag: String, message: String, throwable: Throwable?) {}
}
