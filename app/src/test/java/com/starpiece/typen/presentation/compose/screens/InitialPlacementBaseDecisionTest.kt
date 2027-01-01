package com.starpiece.typen.presentation.compose.screens

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PageFlowAxis
import org.junit.Test

/**
 * [InitialPlacementBaseDecision.usesCurrentTransform] 의 순수 JVM 단위 테스트.
 *
 * [CenterTrigger] 는 `internal` 가시성이라 테스트 로컬 재현 없이 실 값 타입을 직접 구성한다 —
 * 이 술어의 판정 대상 자체가 `CenterTrigger` 동치([Any.equals])이므로, 같은 필드를 흉내 낸
 * 재현 타입으로는 실 타입의 동치 규칙을 검증하지 못한다.
 *
 * @see InitialPlacementBaseDecision
 */
class InitialPlacementBaseDecisionTest {

    private fun trigger(
        viewportWidth: Int = 2000,
        viewportHeight: Int = 1400,
        crossExtentPx: Float = 1322.834646f,
        axis: PageFlowAxis = PageFlowAxis.VERTICAL,
        documentId: DocumentId = DOCUMENT_ID
    ): CenterTrigger = CenterTrigger(
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        crossExtentPx = Px(crossExtentPx),
        axis = axis,
        userHasTransformed = false,
        documentId = documentId
    )

    /** 래치가 거짓이어도, 마지막 commit 트리거가 지금 트리거와 같으면(기하 · 문서 입력 불변) 현재 화면 변환을 쓴다. */
    @Test
    fun `래치 거짓 이어도 commit 값이 지금 값과 같으면 현재 변환을 쓴다`() {
        val t = trigger()
        assertThat(
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = false,
                committed = t,
                current = t
            )
        ).isTrue()
    }

    /** 아직 한 번도 commit 되지 않았으면(보관소가 비어 있으면) 재산출한다. */
    @Test
    fun `commit 이력이 없으면 초기 배치를 재산출한다`() {
        assertThat(
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = false,
                committed = null,
                current = trigger()
            )
        ).isFalse()
    }

    /** 래치가 참이면(사용자가 이미 뷰포트를 조작했다) commit 이력과 무관하게 항상 현재 변환을 쓴다. */
    @Test
    fun `래치가 참이면 commit 이력과 무관하게 현재 변환을 쓴다`() {
        assertThat(
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = true,
                committed = null,
                current = trigger()
            )
        ).isTrue()
        assertThat(
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = true,
                committed = trigger(documentId = DocumentId.generate()),
                current = trigger()
            )
        ).isTrue()
    }

    /** commit 값과 지금 값이 다르면(commit 이후 기준 입력이 바뀌었다) 재산출한다. */
    @Test
    fun `commit 값과 지금 값이 다르면 초기 배치를 재산출한다`() {
        val committed = trigger(crossExtentPx = 1322.834646f)
        val current = trigger(crossExtentPx = 999f)
        assertThat(
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = false,
                committed = committed,
                current = current
            )
        ).isFalse()
    }

    /** 축만 다른 commit(방향 전환 이전 축의 초기 배치)은 지금 트리거와 같지 않다 — 래치 거짓이면 재산출한다. */
    @Test
    fun `축이 다른 commit 은 지금 값과 다르다`() {
        assertThat(
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = false,
                committed = trigger(axis = PageFlowAxis.VERTICAL),
                current = trigger(axis = PageFlowAxis.HORIZONTAL)
            )
        ).isFalse()
    }

    private companion object {
        private val DOCUMENT_ID = DocumentId.generate()
    }
}
