package com.starpiece.docunote.presentation.rendering

/**
 * Renderer 단계에서 발생하는 비복구 오류.
 *
 * Renderer spec v0.1 §11.6 정합.
 *
 * 발생 조건 예시:
 * - orphan EphemeralPage (Domain invariant I-D3 위반 — 정상 상태에서는 발생 안 함)
 * - Sub-renderer 구현 비복구 오류 (UDQ-3 = C selective catch 정책에서 throw 영역)
 *
 * @param message 실패 사유
 * @param cause 원인 예외 (선택)
 */
class RenderingException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)
