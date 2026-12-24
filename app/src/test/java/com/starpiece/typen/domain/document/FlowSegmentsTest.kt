package com.starpiece.typen.domain.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.flowSegmentsBetween
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Test

/**
 * [flowSegmentsBetween] 단위 테스트 — F3 fixture([EditorEngineFixtures.crossFlowF3Document])
 * 위의 흐름 구간 분해.
 */
class FlowSegmentsTest {

    @Test
    fun `F3 forward selection across three flows decomposes into owner segments in document order`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val document = fixture.document
        val aId = fixture.permanentPageIds[0]
        val mId = fixture.permanentPageIds[1]
        val bId = fixture.permanentPageIds[3]
        val a0 = fixture.paragraphIds[0] // A 흐름 첫 문단 "Hello"
        val b0 = fixture.paragraphIds[4] // B 흐름 첫 문단 "World"

        val segments = document.flowSegmentsBetween(
            startParagraphId = a0,
            startCharOffset = 2,
            endParagraphId = b0,
            endCharOffset = 3
        )

        assertThat(segments).isNotNull()
        val nonNullSegments = requireNotNull(segments)
        assertThat(nonNullSegments).hasSize(3)

        val (segmentA, segmentM, segmentB) = nonNullSegments
        assertThat(segmentA.owner.id).isEqualTo(aId)
        assertThat(segmentA.startParaIndex).isEqualTo(0)
        assertThat(segmentA.startCharOffset).isEqualTo(2)
        assertThat(segmentA.endParaIndex).isEqualTo(1)
        assertThat(segmentA.endCharOffset).isEqualTo(5)

        assertThat(segmentM.owner.id).isEqualTo(mId)
        assertThat(segmentM.startParaIndex).isEqualTo(0)
        assertThat(segmentM.startCharOffset).isEqualTo(0)
        assertThat(segmentM.endParaIndex).isEqualTo(1)
        assertThat(segmentM.endCharOffset).isEqualTo(4)

        assertThat(segmentB.owner.id).isEqualTo(bId)
        assertThat(segmentB.startParaIndex).isEqualTo(0)
        assertThat(segmentB.startCharOffset).isEqualTo(0)
        assertThat(segmentB.endParaIndex).isEqualTo(0)
        assertThat(segmentB.endCharOffset).isEqualTo(3)
    }

    @Test
    fun `reversed owner order (end flow before start flow) returns null`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val document = fixture.document
        val a0 = fixture.paragraphIds[0]
        val b0 = fixture.paragraphIds[4]

        // 정순 선택 (A0,2)→(B0,3) 의 두 점을 뒤집어 넘긴다 — 시작이 B, 끝이 A.
        val segments = document.flowSegmentsBetween(
            startParagraphId = b0,
            startCharOffset = 3,
            endParagraphId = a0,
            endCharOffset = 2
        )

        assertThat(segments).isNull()
    }

    @Test
    fun `unresolved paragraph id (not in document) returns null`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val document = fixture.document
        val a0 = fixture.paragraphIds[0]
        val orphanParagraphId = ParagraphId.generate()

        val segments = document.flowSegmentsBetween(
            startParagraphId = a0,
            startCharOffset = 0,
            endParagraphId = orphanParagraphId,
            endCharOffset = 0
        )

        assertThat(segments).isNull()
    }

    @Test
    fun `same owner selection decomposes into a single segment`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val document = fixture.document
        val aId = fixture.permanentPageIds[0]
        val a0 = fixture.paragraphIds[0] // "Hello"
        val a1 = fixture.paragraphIds[1] // "Alpha"

        val segments = document.flowSegmentsBetween(
            startParagraphId = a0,
            startCharOffset = 1,
            endParagraphId = a1,
            endCharOffset = 3
        )

        assertThat(segments).isNotNull()
        val nonNullSegments = requireNotNull(segments)
        assertThat(nonNullSegments).hasSize(1)
        val segment = nonNullSegments.single()
        assertThat(segment.owner.id).isEqualTo(aId)
        assertThat(segment.startParaIndex).isEqualTo(0)
        assertThat(segment.startCharOffset).isEqualTo(1)
        assertThat(segment.endParaIndex).isEqualTo(1)
        assertThat(segment.endCharOffset).isEqualTo(3)
    }

    @Test
    fun `same owner reversed paragraph order returns null`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val document = fixture.document
        val a0 = fixture.paragraphIds[0] // "Hello"
        val a1 = fixture.paragraphIds[1] // "Alpha"

        val segments = document.flowSegmentsBetween(
            startParagraphId = a1,
            startCharOffset = 0,
            endParagraphId = a0,
            endCharOffset = 2
        )

        assertThat(segments).isNull()
    }

    @Test
    fun `same paragraph reversed char offsets returns null`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val document = fixture.document
        val a0 = fixture.paragraphIds[0] // "Hello"

        val segments = document.flowSegmentsBetween(
            startParagraphId = a0,
            startCharOffset = 4,
            endParagraphId = a0,
            endCharOffset = 1
        )

        assertThat(segments).isNull()
    }

    @Test
    fun `flow boundary only range decomposes into two empty segments`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val document = fixture.document
        val aId = fixture.permanentPageIds[0]
        val mId = fixture.permanentPageIds[1]
        val a1 = fixture.paragraphIds[1] // "Alpha" — 끝(offset 5)
        val m0 = fixture.paragraphIds[2] // "Mid1" — 머리(offset 0)

        val segments = requireNotNull(
            document.flowSegmentsBetween(
                startParagraphId = a1,
                startCharOffset = 5,
                endParagraphId = m0,
                endCharOffset = 0
            )
        )

        assertThat(segments).hasSize(2)
        val (segmentA, segmentM) = segments
        assertThat(segmentA.owner.id).isEqualTo(aId)
        assertThat(listOf(segmentA.startParaIndex, segmentA.startCharOffset, segmentA.endParaIndex, segmentA.endCharOffset))
            .containsExactly(1, 5, 1, 5).inOrder()
        assertThat(segmentM.owner.id).isEqualTo(mId)
        assertThat(listOf(segmentM.startParaIndex, segmentM.startCharOffset, segmentM.endParaIndex, segmentM.endCharOffset))
            .containsExactly(0, 0, 0, 0).inOrder()
    }
}
