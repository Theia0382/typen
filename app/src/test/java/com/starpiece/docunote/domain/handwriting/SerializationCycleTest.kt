package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test

/**
 * 직렬화 사이클 통합 테스트 — v2 Page-First Domain Model 정합 (DOCUNOTE-178 Stage 4).
 *
 * # v1 → v2 mapping
 *
 * v1 의 직렬화 사이클 검증은 다음 v1 entity 에 의존:
 *
 * - [com.starpiece.docunote.domain.document.model.DrawingElement] — 폐기, v2 [com.starpiece.docunote.domain.document.model.StrokeElement]
 *   (PageElement sealed 자식 1/3) 가 대체.
 * - [com.starpiece.docunote.domain.handwriting.model.Stroke] — 폐기, v2 [com.starpiece.docunote.domain.document.model.StrokeElement]
 *   가 strokes 를 inline `points: List<StrokePoint>` 로 보유 (D4 결정 정합).
 * - [com.starpiece.docunote.data.handwriting.serializer.StrokeSerializerUtil] — 폐기,
 *   v2 .dnote 직렬화는 kotlinx.serialization @Serializable 자동 생성된 ctor 영역으로 통합.
 *
 * v2 직렬화 사이클 검증은 다음 위치로 분리되었습니다:
 * - [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializerTest] — Document
 *   전체 직렬화 사이클 (Page-First 구조 보존).
 * - 별도 sub-issue — StrokeElement 단위 직렬화 / 대량 stroke 성능 검증.
 *
 * 본 placeholder 는 v2 손글씨 직렬화 단위 test 재설계 명세 가 확정될 때까지 @Ignore.
 */
@Ignore("v2 손글씨 직렬화 단위 test 재설계 — DOCUNOTE-178 Stage 4 (별도 sub-issue 재설계 예정)")
class SerializationCycleTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
