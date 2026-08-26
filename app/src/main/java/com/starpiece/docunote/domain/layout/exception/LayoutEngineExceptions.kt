package com.starpiece.docunote.domain.layout.exception

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation

/**
 * LayoutEngine 현재 atomic transaction 실패 예외 계층.
 *
 * Page-First Domain Model 의 atomic transaction 알고리즘 (격상 / Split / Merge) 의 실패
 * 시 throw. 실패 시 호출자는 (1) 변경 폐기 + 직전 Document 유지, 또는 (2) 사용자에게 실패
 * notify 후 롤백. atomic 성격에 의해 부분 성공 상태는 불가능 — 실패 시 모든 stage 변경이 폐기.
 *
 * - [PromotionFailureException] → 격상 실패
 * - [SplitFailureException] → Split 실패
 * - [MergeFailureException] → Merge 실패
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3 §7 / §8 / §9</a>
 */

/**
 * 격상 (Promotion) 실패 예외 — LayoutEngine spec v0.3 §7.2 의 atomic transaction 위반 시 throw.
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

/**
 * 격상 실패의 근본 invariant ID — cause 가 [DomainInvariantViolation] 일 때만 non-null.
 * (staged build 등 비-invariant 원인 실패는 null — 소비자가 fallback 문면을 붙인다.)
 */
val PromotionFailureException.invariantIdOrNull: String?
    get() = (cause as? DomainInvariantViolation)?.invariantId

/**
 * 페이지 나누기 (Split) 실패 예외 — LayoutEngine spec v0.3 §8.3 의 atomic transaction 위반 시 throw.
 *
 * 발생원은 둘이다 — (1) `com.starpiece.docunote.domain.layout.LayoutEngine.split` atomic
 * transaction 자체의 위반, (2) Editor 진입부의 재해석 최종 국면(`cursor.paragraphId` 가
 * Document 안에 없는 경우, ADR-0031) — 후자는 그 호출 전에
 * `com.starpiece.docunote.domain.editor.EditorEngineImpl` 이 직접 생성한다.
 *
 * 발생 조건 예시:
 * - splitParaIndex 가 PermanentPage.flow.paragraphs 범위 밖
 * - splitOriginPageId 가 PermanentPage 의 자식 EphemeralPage chain 에 없음
 * - cursorCharOffset 이 splitParaIndex paragraph 의 길이 초과
 * - Editor 진입 재해석 실패 — cursor.paragraphId 가 문서에 부재 (stale cursor, ADR-0031)
 *
 * @param message 실패 사유
 * @param cause 원인 예외 (선택)
 */
class SplitFailureException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

/**
 * 페이지 합치기 (Merge) 실패 예외 — LayoutEngine spec v0.3 §9.3 의 atomic transaction 위반 시 throw.
 *
 * 발생 조건 예시:
 * - anchorPermanentPageId 또는 mergedPermanentPageId 가 Document 안 PermanentPage 가 아님
 * - anchorPermanentPageId 와 mergedPermanentPageId 가 인접 PermanentPage 가 아님 (Document.pages 평탄 sequence 기준)
 * - 합치기 후 paragraphs 안 ParagraphId 충돌 (I-TF3)
 *
 * @param message 실패 사유
 * @param cause 원인 예외 (선택)
 */
class MergeFailureException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)
