package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * [com.starpiece.docunote.domain.layout.LayoutEngine.promote] 의 반환 표면.
 *
 * @property document 격상 완료 문서 (atomic commit 산출).
 * @property splitMappings 시작 경계 걸침 문단의 split 매핑 — 원 [ParagraphId] → [좌측, 우측]
 *   재발급 id (promote 1회당 최대 1건 — end-side split 은 추출 범위 확장으로 불발).
 *   호출자(Editor)는 cursor / selection 의 paragraphId 가 key 에 있으면 재매핑할 의무를 진다.
 */
data class PromotionResult(
    val document: Document,
    val splitMappings: Map<ParagraphId, List<ParagraphId>>
)
