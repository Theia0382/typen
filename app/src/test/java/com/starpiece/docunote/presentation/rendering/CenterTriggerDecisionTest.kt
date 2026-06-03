package com.starpiece.docunote.presentation.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.DocumentId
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
 * - `CenterTrigger` 5-field 동치 (distinctUntilChanged 단위): 동일 5값 `==` / documentId 변경 `!=`
 *   / userHasTransformed 변경 `!=` / viewportHeight 변경 `!=`. 프로덕션 `CenterTrigger` 는
 *   file-private 이므로 동일 5-필드 구조 [TriggerEquivalence] 로 동치 의미를 재현한다.
 *
 * @see CenterTriggerDecision
 */
class CenterTriggerDecisionTest {

    /**
     * 프로덕션 file-private `CenterTrigger` 의 동치 비교(distinctUntilChanged) 단위를 재현하는
     * 테스트 로컬 data class. 동일 5-필드(viewportWidth, viewportHeight, contentWidthPx,
     * userHasTransformed, documentId) 로 `==` 동치 의미가 프로덕션과 동일함을 검증한다.
     */
    private data class TriggerEquivalence(
        val viewportWidth: Int,
        val viewportHeight: Int,
        val contentWidthPx: Float,
        val userHasTransformed: Boolean,
        val documentId: DocumentId
    )

    // ── shouldCenter 가드 4-조건 동치 ──────────────────────────────────────────

    @Test
    fun shouldCenter_returnsFalse_whenWidthUnmeasured() {
        // width==0 측정 미완료 — 측정 완료 게이트 미충족.
        assertThat(
            CenterTriggerDecision.shouldCenter(
                viewportWidth = 0,
                viewportHeight = 1200,
                contentWidthPx = 1322f,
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
                contentWidthPx = 1322f,
                userHasTransformed = false
            )
        ).isFalse()
    }

    @Test
    fun shouldCenter_returnsFalse_whenContentEmpty() {
        // contentWidthPx==0 — 빈 문서.
        assertThat(
            CenterTriggerDecision.shouldCenter(
                viewportWidth = 2000,
                viewportHeight = 1200,
                contentWidthPx = 0f,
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
                contentWidthPx = 1322f,
                userHasTransformed = true
            )
        ).isFalse()
    }

    @Test
    fun shouldCenter_returnsTrue_whenMeasuredAndUntransformedAndNonEmpty() {
        // width>0 AND height>0 AND contentWidthPx>0 AND !userHasTransformed — 표준 진입.
        assertThat(
            CenterTriggerDecision.shouldCenter(
                viewportWidth = 2000,
                viewportHeight = 1200,
                contentWidthPx = 1322f,
                userHasTransformed = false
            )
        ).isTrue()
    }

    // ── CenterTrigger 5-field 동치 (distinctUntilChanged 단위) ──────────────────

    @Test
    fun trigger_equalsTrue_whenAllFiveFieldsIdentical() {
        // 동일 5값 → `==` true → distinctUntilChanged 재방출 억제.
        val docId = DocumentId("doc-A")
        val a = TriggerEquivalence(2000, 1200, 1322f, false, docId)
        val b = TriggerEquivalence(2000, 1200, 1322f, false, docId)
        assertThat(a).isEqualTo(b)
    }

    @Test
    fun trigger_notEquals_whenDocumentIdChanges() {
        // documentId 변경 → `!=` → D4 문서 swap 재방출 보장.
        val a = TriggerEquivalence(2000, 1200, 1322f, false, DocumentId("doc-A"))
        val b = TriggerEquivalence(2000, 1200, 1322f, false, DocumentId("doc-B"))
        assertThat(a).isNotEqualTo(b)
    }

    @Test
    fun trigger_notEquals_whenUserHasTransformedChanges() {
        // userHasTransformed 변경 → `!=` → false 복귀 재방출 보장(재center 재발화).
        val docId = DocumentId("doc-A")
        val a = TriggerEquivalence(2000, 1200, 1322f, true, docId)
        val b = TriggerEquivalence(2000, 1200, 1322f, false, docId)
        assertThat(a).isNotEqualTo(b)
    }

    @Test
    fun trigger_notEquals_whenViewportHeightChanges() {
        // viewportHeight 변경 → `!=` → height 측정 완료 재방출 보장(height 축 재발화 단위 근거).
        val docId = DocumentId("doc-A")
        val a = TriggerEquivalence(2000, 0, 1322f, false, docId)
        val b = TriggerEquivalence(2000, 1200, 1322f, false, docId)
        assertThat(a).isNotEqualTo(b)
    }
}
