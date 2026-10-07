package com.starpiece.docunote.presentation.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.presentation.compose.screens.ContentWidthBasis
import com.starpiece.docunote.presentation.compose.screens.ContentWidthReclampDecision
import org.junit.Test

/**
 * 문서 교차축 크기 재-clamp 중심축 보정 발화 가드 SSoT [ContentWidthReclampDecision.keepsCenterAxis] 의
 * 순수 JVM 진리표 단위 테스트 ([CenterTriggerDecisionTest] 와 동형 — Android/Compose 비의존 순수
 * 함수라 Robolectric 없이 plain JUnit 으로 직접 검증한다).
 *
 * 6 조건(직전 스냅숏 존재 · 사용자 변형 상태 · 같은 문서 · 같은 dpi · 같은 축 · 교차축 크기 변화)을 모두
 * 충족할 때만 true — 하나라도 깨지면 false(행마다 나머지 5 조건은 참으로 두고 한 조건만 깬다). "래치 false → false" 행이 CenterTrigger 재-fit 과의 이중 적용을
 * effect 실행 순서와 무관하게 차단하는 서로소 근거다.
 *
 * @see ContentWidthReclampDecision
 */
class ContentWidthReclampDecisionTest {

    private val docA = DocumentId("doc-A")
    private val docB = DocumentId("doc-B")

    @Test
    fun `축이 다르면(방향 전환 프레임) false`() {
        val previous = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 800f)
        val current = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.HORIZONTAL, crossExtentPx = 1000f)
        assertThat(
            ContentWidthReclampDecision.keepsCenterAxis(
                previous = previous,
                current = current,
                userHasTransformed = true
            )
        ).isFalse()
    }

    @Test
    fun `직전 스냅숏이 없으면 false`() {
        val current = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 1000f)
        assertThat(
            ContentWidthReclampDecision.keepsCenterAxis(
                previous = null,
                current = current,
                userHasTransformed = true
            )
        ).isFalse()
    }

    @Test
    fun `사용자 변형 상태가 아니면 폭이 변해도 false`() {
        val previous = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 800f)
        val current = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 1000f)
        assertThat(
            ContentWidthReclampDecision.keepsCenterAxis(
                previous = previous,
                current = current,
                userHasTransformed = false
            )
        ).isFalse()
    }

    @Test
    fun `documentId 가 다르면 false`() {
        val previous = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 800f)
        val current = ContentWidthBasis(docB, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 1000f)
        assertThat(
            ContentWidthReclampDecision.keepsCenterAxis(
                previous = previous,
                current = current,
                userHasTransformed = true
            )
        ).isFalse()
    }

    @Test
    fun `dpi 가 다르면 false`() {
        val previous = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 800f)
        val current = ContentWidthBasis(docA, dpi = 280f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 1000f)
        assertThat(
            ContentWidthReclampDecision.keepsCenterAxis(
                previous = previous,
                current = current,
                userHasTransformed = true
            )
        ).isFalse()
    }

    @Test
    fun `폭이 동일하면 false`() {
        val previous = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 1000f)
        val current = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 1000f)
        assertThat(
            ContentWidthReclampDecision.keepsCenterAxis(
                previous = previous,
                current = current,
                userHasTransformed = true
            )
        ).isFalse()
    }

    @Test
    fun `직전 스냅숏 존재 + 사용자 변형 상태 + 같은 문서 + 같은 dpi + 폭 변화면 true`() {
        val previous = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 800f)
        val current = ContentWidthBasis(docA, dpi = 160f, axis = PageFlowAxis.VERTICAL, crossExtentPx = 1000f)
        assertThat(
            ContentWidthReclampDecision.keepsCenterAxis(
                previous = previous,
                current = current,
                userHasTransformed = true
            )
        ).isTrue()
    }
}
