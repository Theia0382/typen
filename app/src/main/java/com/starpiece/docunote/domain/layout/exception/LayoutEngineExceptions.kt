package com.starpiece.docunote.domain.layout.exception

/**
 * LayoutEngine 현재 atomic transaction 실패 예외 계층.
 *
 * Page-First Domain Model 의 atomic transaction 알고리즘 (격상) 의 실패
 * 시 throw. 실패 시 호출자는 (1) 변경 폐기 + 직전 Document 유지, 또는 (2) 사용자에게 실패
 * notify 후 롤백. atomic 성격에 의해 부분 성공 상태는 불가능 — 실패 시 모든 stage 변경이 폐기.
 *
 * - [PromotionFailureException] → 격상 실패
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine
 * @see <a href="/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine spec §7</a>
 */

/**
 * 격상 (Promotion) 실패 예외 — LayoutEngine spec §7.2 의 atomic transaction 위반 시 throw.
 *
 * 발생 조건 예시:
 * - 격상 대상이 EphemeralPage 가 아님
 * - newOverlay 의 ElementId 가 부모 PermanentPage 의 overlays 안 충돌 (I-P3)
 * - 격상 대상의 부모 PermanentPage 가 Document 안에 없음
 *
 * @param message 실패 사유
 * @param cause 원인 예외 (선택)
 */
class PromotionFailureException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)
