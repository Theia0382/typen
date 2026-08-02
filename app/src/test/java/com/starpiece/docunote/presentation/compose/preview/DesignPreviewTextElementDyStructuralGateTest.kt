package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * [ElementHeightMode.Text] 로 등록된 요소는 소속 행의 top(`y`)과 무관하게 자기 typescale
 * [ElementHeightMode.Text.role] 의 fs-파라메트릭 줄높이를 그대로 추종한다 — 엔진의 요소 top
 * 산식은 `top = (y + el.dy + gridOff) x s` 이고 `dy` 는 fs-불변 오프셋으로 정의된다. 그 요소가
 * 부모 행과 다른 배율로 자라야 하는데(자기 role 추종) `dy` 가 0 이 아니면, fs 가 바뀌어도
 * `dy` 는 그대로 남아 요소가 자기 role 성장분만큼 부모 행 대비 위치가 어긋난다 — `dy` 는
 * 구조적으로 0 이어야 한다.
 *
 * 이 게이트는 census 등록 요소 전수([allChromeCensusRecords])에서 이 불변식을 스캔 등호로
 * 봉인한다.
 */
class DesignPreviewTextElementDyStructuralGateTest {

    /** [records] 전수에서 [ElementHeightMode.Text] 요소 중 `dyDp != 0.0` 인 위반을 모두 모은다 — 실 판정과 자기검증이 공유하는 유일한 판정 지점. */
    private fun textElementDyViolations(records: List<RowRecord>): List<String> =
        records.flatMap { row ->
            row.elements
                .filter { it.heightMode is ElementHeightMode.Text && it.dyDp != 0.0 }
                .map { "kind=${row.kind} ordinal=${it.ordinal} dy=${it.dyDp}" }
        }

    @Test
    fun `census 등록 요소 중 Text 모드는 dy 가 전건 0이다`() {
        val violations = textElementDyViolations(allChromeCensusRecords())
        assertWithMessage("Text 모드 dy 비0 위반:\n${violations.joinToString("\n")}").that(violations).isEmpty()
    }

    @Test
    fun `자기검증 RED — Text 모드 dy=-8 위조 등록을 textElementDyViolations 이 검출한다`() {
        val forged = RowRecord(
            kind = "forgedFloatingLabelRow",
            growthClass = RowGrowthClass.B,
            hasDom = true,
            texts = listOf(RowTextSlot("body-small")),
            combine = TextSlotCombine.MAX,
            minH = 17.376,
            fixedHeightDp = 0.0,
            gapAfterDp = 8.0,
            elements = listOf(
                RowElement(ordinal = 0, dyDp = -8.0, heightMode = ElementHeightMode.Text("body-small")),
                RowElement(ordinal = 1, dyDp = 0.0, heightMode = ElementHeightMode.Row)
            )
        )
        val violations = textElementDyViolations(listOf(forged))
        assertWithMessage("위조 등록(dy=-8) 이 검출되지 않았다 — 판정 함수 자체가 무력하다").that(violations).hasSize(1)
        assertThat(violations.single()).contains("dy=-8.0")
    }
}
