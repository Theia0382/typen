package com.starpiece.docunote.domain.editor

/**
 * 페이지 삭제 (`EditorCommand.DeletePage`) 실패 예외 — Editor spec v0.3 §8.7 의 atomic
 * transaction 위반 시 throw.
 *
 * `MergeFailureException` / `SplitFailureException`
 * ([com.starpiece.docunote.domain.layout.exception]) 이 LayoutEngine 소유 atomic transaction
 * (Merge / Split) 의 실패를 표현하는 것과 대칭으로, 본 예외는 `EditorEngineImpl.executeDeletePage`
 * 가 조립하는 atomic transaction 의 실패를 표현한다 — 격상(Promotion)이나 Split / Merge 와 달리
 * 페이지 삭제 자체는 LayoutEngine 이 아닌 EditorEngine 이 조립하는 연산이므로, 그 실패 예외도
 * `domain/editor` 에 귀속된다.
 *
 * 발생 조건 예시:
 * - (b) 경로의 첫 자식 EphemeralPage 격상이 실패
 *   ([com.starpiece.docunote.domain.layout.exception.PromotionFailureException] 을 cause 로 보존).
 * - 삭제 후 Document 가 관계 invariant 를 위반
 *   ([com.starpiece.docunote.domain.document.exception.DomainInvariantViolation] 을 cause 로 보존).
 *
 * cause 는 항상 non-null 로 보존한다 — `Throwable.invariantIdOrNull`
 * ([com.starpiece.docunote.domain.document.exception]) 이 cause 사슬을 따라 근본
 * invariant ID 를 추출할 수 있어야 하기 때문이다.
 *
 * @param message 실패 사유
 * @param cause 원인 예외
 */
class DeletePageFailureException(
    message: String,
    cause: Throwable
) : RuntimeException(message, cause)
