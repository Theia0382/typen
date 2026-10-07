package com.starpiece.docunote.presentation.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.presentation.compose.screens.CenterTrigger
import com.starpiece.docunote.presentation.compose.screens.CenterTriggerDecision
import org.junit.Test

/**
 * 가로 중앙 정렬 center 발화 가드 SSoT [CenterTriggerDecision.shouldCenter] 의 순수 JVM 단위 테스트.
 *
 * `shouldCenter` 는 Android/Compose 비의존 순수 술어이므로, Robolectric 없이 plain JUnit
 * (`@RunWith` 미지정) 으로 직접 검증한다. center 결선의 가드 정의가 단일 SSoT 로 수렴함을
 * Compose 런타임과 무관하게 봉인하여, 결선 회귀(Robolectric 합류 테스트) 와 가드 술어 단위를
 * 분리 검증한다.
 *
 * 검증 범위:
 * - `shouldCenter` 4-조건 동치: width 미측정 / height 미측정 / 빈 문서 / 조작 후 / 표준 진입.
 *   - viewport 게이트가 `width>0 AND height>0` 둘 다 요구함을 확인 — 재사용 도메인 산식
 *     `computeInitialTransform` 의 IDENTITY early-return 게이트와 정합. height 누락 시
 *     IDENTITY 좌상단 고착이 height 축에서 재현되므로 height==0 차단을 단위로 봉인.
 * - [CenterTrigger] 5-field 동치 (distinctUntilChanged 단위): 동일 5값 `==` / documentId 변경 `!=`
 *   / userHasTransformed 변경 `!=` / viewportHeight 변경 `!=`. 프로덕션 `CenterTrigger` 는
 *   `internal` 이라 실 값 타입을 직접 구성해 그 동치를 검증한다.
 *
 * @see CenterTriggerDecision
 */
class CenterTriggerDecisionTest {

    // ── shouldCenter 가드 4-조건 동치 ──────────────────────────────────────────

    @Test
    fun shouldCenter_returnsFalse_whenWidthUnmeasured() {
        // width==0 측정 미완료 — 측정 완료 게이트 미충족.
        assertThat(
            CenterTriggerDecision.shouldCenter(
                viewportWidth = 0,
                viewportHeight = 1200,
                crossExtentPx = 1322f,
                userHasTransformed = false
            )
        ).isFalse()
    }

    @Test
    fun shouldCenter_returnsFalse_whenHeightUnmeasured() {
        // width>0 & height==0 — 측정 중간 프레임. computeInitialTransform IDENTITY 게이트 정합으로
        //   height 미측정 차단(좌상단 고착 height 축 재현 방지).
        assertThat(
            CenterTriggerDecision.shouldCenter(
                viewportWidth = 2000,
                viewportHeight = 0,
                crossExtentPx = 1322f,
                userHasTransformed = false
            )
        ).isFalse()
    }

    @Test
    fun shouldCenter_returnsFalse_whenContentEmpty() {
        // crossExtentPx==0 — 빈 문서.
        assertThat(
            CenterTriggerDecision.shouldCenter(
                viewportWidth = 2000,
                viewportHeight = 1200,
                crossExtentPx = 0f,
                userHasTransformed = false
            )
        ).isFalse()
    }

    @Test
    fun shouldCenter_returnsFalse_whenUserHasTransformed() {
        // userHasTransformed==true — 조작 후 억제(재center 미발화).
        assertThat(
            CenterTriggerDecision.shouldCenter(
                viewportWidth = 2000,
                viewportHeight = 1200,
                crossExtentPx = 1322f,
                userHasTransformed = true
            )
        ).isFalse()
    }

    @Test
    fun shouldCenter_returnsTrue_whenMeasuredAndUntransformedAndNonEmpty() {
        // width>0 AND height>0 AND crossExtentPx>0 AND !userHasTransformed — 표준 진입.
        assertThat(
            CenterTriggerDecision.shouldCenter(
                viewportWidth = 2000,
                viewportHeight = 1200,
                crossExtentPx = 1322f,
                userHasTransformed = false
            )
        ).isTrue()
    }

    // ── CenterTrigger 6-field 동치 (distinctUntilChanged 단위) ──────────────────

    @Test
    fun trigger_equalsTrue_whenAllSixFieldsIdentical() {
        // 동일 6값 → `==` true → distinctUntilChanged 재방출 억제.
        val docId = DocumentId("doc-A")
        val a = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.VERTICAL, false, docId)
        val b = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.VERTICAL, false, docId)
        assertThat(a).isEqualTo(b)
    }

    @Test
    fun trigger_notEquals_whenDocumentIdChanges() {
        // documentId 변경 → `!=` → D4 문서 swap 재방출 보장.
        val a = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.VERTICAL, false, DocumentId("doc-A"))
        val b = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.VERTICAL, false, DocumentId("doc-B"))
        assertThat(a).isNotEqualTo(b)
    }

    @Test
    fun trigger_notEquals_whenUserHasTransformedChanges() {
        // userHasTransformed 변경 → `!=` → false 복귀 재방출 보장(재center 재발화).
        val docId = DocumentId("doc-A")
        val a = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.VERTICAL, true, docId)
        val b = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.VERTICAL, false, docId)
        assertThat(a).isNotEqualTo(b)
    }

    @Test
    fun trigger_notEquals_whenAxisChanges() {
        // 페이지 배열 축 변경 → `!=` — 교차축 크기가 우연히 같아도 옛 축의 commit 을 지금 트리거와 같다고 보지 않는다.
        val docId = DocumentId("doc-A")
        val a = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.VERTICAL, false, docId)
        val b = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.HORIZONTAL, false, docId)
        assertThat(a).isNotEqualTo(b)
    }

    @Test
    fun trigger_notEquals_whenViewportHeightChanges() {
        // viewportHeight 변경 → `!=` → height 측정 완료 재방출 보장(height 축 재발화 단위 근거).
        val docId = DocumentId("doc-A")
        val a = CenterTrigger(2000, 0, 1322f, PageFlowAxis.VERTICAL, false, docId)
        val b = CenterTrigger(2000, 1200, 1322f, PageFlowAxis.VERTICAL, false, docId)
        assertThat(a).isNotEqualTo(b)
    }
}
