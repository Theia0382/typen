package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 표 patch 전사 방어 축② — [ChromeFontScaleLineCounts.table] 의 확정 셀
 * ([GeometryCellProvenance.DEVICE_OBSERVED]/[GeometryCellProvenance.DEVICE_HARNESS]) 이
 * fontScale 토큰 오름차순에서 lineCount 가 단조 비감소(non-decreasing)임을 단언한다 — wrap 은
 * 글자 폭이 줄어드는 방향(fs 증가)에서 늘거나 유지될 뿐 줄어들 수 없다는 물리적 불변식이며,
 * 손전사 전사 과정의 행 뒤바뀜·오타(예: 중간 fs 토큰 값이 앞뒤보다 작게 잘못 옮겨 적힌 경우)를
 * 기계적으로 잡아낸다.
 *
 * 판정 본체는 [monotonicityViolations] 하나뿐이고 자기검증 RED 도 같은 함수를 통과한다 —
 * 검사 루프를 테스트 안에 복제하면 실 게이트가 망가져도 자기검증이 GREEN 을 유지한다.
 */
class ChromeFontScaleMonotonicityGateTest {

    /**
     * 확정 provenance(screencap 판독 9행 + 하니스 계측 12행 = 21행) 전 행이 9 fs 토큰
     * 오름차순에서 비감소인지 확인한다. [GeometryCellProvenance.DEVICE_PROVISIONAL]/
     * [GeometryCellProvenance.DEVICE_EXTRAPOLATED] 셀은 현재 0건이라(census pin
     * 별도 확인) 이 게이트의 우주는 표 전체와 같다.
     */
    @Test
    fun `확정 provenance 21행 전부가 fs 오름차순에서 lineCount 비감소다`() {
        var checkedRows = 0
        val violations = mutableListOf<String>()

        for ((rowId, cells) in ChromeFontScaleLineCounts.table) {
            val rowViolations = monotonicityViolations(rowId, cells) ?: continue
            checkedRows++
            violations += rowViolations
        }

        assertWithMessage("단조성 위반 ${violations.size}건:\n${violations.joinToString("\n")}")
            .that(violations).isEmpty()
        assertWithMessage("확정 provenance 행 census 가 ROW_COUNT(표 전체)와 다르다 — 우주 축소")
            .that(checkedRows).isEqualTo(ChromeFontScaleLineCounts.ROW_COUNT)
    }

    /**
     * 자기검증 RED — fs 역행 값을 주입한 행을 **실 판정 함수**에 통과시켜, 위반이 정확히 1건
     * 보고되는지 확인한다(검사 루프 복제 금지 — 판정 경로 단일화).
     */
    @Test
    fun `자기검증 - fs 역행 lineCount 주입 시 단조성 위반이 검출된다`() {
        val fsTokensAscending = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        val forged = fsTokensAscending.mapIndexed { index, fsToken ->
            fsToken to LineCountCell(
                lineCount = if (index == 3) 1 else 5,
                provenance = GeometryCellProvenance.DEVICE_OBSERVED
            )
        }.toMap()

        val violations = monotonicityViolations("forged.row", forged)

        assertWithMessage("위조 행이 확정 셀 우주에 들어오지 않았다 — 자기검증이 vacuous 하다")
            .that(violations).isNotNull()
        assertWithMessage("위조 역행 데이터 주입이 판정 함수에서 검출되지 않았다 — 게이트가 vacuous 하다")
            .that(violations).hasSize(1)
        assertWithMessage("검출된 위반이 위조 지점(fs 토큰 4번째)이 아니다")
            .that(violations!!.single()).contains(fsTokensAscending[3].toString())
    }

    /**
     * 한 행의 확정 셀 곡선에서 단조성 위반을 열거한다. 확정 셀이 하나도 없으면 `null`
     * (검사 우주 밖 — 호출부가 census 에서 제외한다).
     */
    private fun monotonicityViolations(rowId: String, cells: Map<Int, LineCountCell>): List<String>? {
        val fsTokensAscending = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        val confirmedTokens = fsTokensAscending.filter { fsToken ->
            val provenance = cells.getValue(fsToken).provenance
            provenance == GeometryCellProvenance.DEVICE_OBSERVED ||
                provenance == GeometryCellProvenance.DEVICE_HARNESS
        }
        if (confirmedTokens.isEmpty()) return null

        val violations = mutableListOf<String>()
        var previous = cells.getValue(confirmedTokens.first()).lineCount
        for (fsToken in confirmedTokens.drop(1)) {
            val current = cells.getValue(fsToken).lineCount
            if (current < previous) {
                violations += "$rowId: fs=$fsToken lineCount($current) < 직전 lineCount($previous) — 단조성 위반"
            }
            previous = current
        }
        return violations
    }
}
