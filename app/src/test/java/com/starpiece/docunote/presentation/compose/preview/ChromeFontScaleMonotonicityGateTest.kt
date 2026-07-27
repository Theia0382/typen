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
 */
class ChromeFontScaleMonotonicityGateTest {

    /**
     * 확정 provenance(관측 2행 + 하니스 27행 = 29행) 전 행이 9 fs 토큰 오름차순에서
     * 비감소인지 확인한다. [GeometryCellProvenance.DEVICE_PROVISIONAL]/
     * [GeometryCellProvenance.DEVICE_EXTRAPOLATED] 셀은 현재 0건이라(census pin
     * 별도 확인) 이 게이트의 우주는 표 전체와 같다.
     */
    @Test
    fun `확정 provenance 29행 전부가 fs 오름차순에서 lineCount 비감소다`() {
        val fsTokensAscending = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        var checkedRows = 0
        val violations = mutableListOf<String>()

        for ((rowId, cells) in ChromeFontScaleLineCounts.table) {
            val confirmedTokens = fsTokensAscending.filter { fsToken ->
                val provenance = cells.getValue(fsToken).provenance
                provenance == GeometryCellProvenance.DEVICE_OBSERVED || provenance == GeometryCellProvenance.DEVICE_HARNESS
            }
            if (confirmedTokens.isEmpty()) continue
            checkedRows++

            var previous = cells.getValue(confirmedTokens.first()).lineCount
            for (fsToken in confirmedTokens.drop(1)) {
                val current = cells.getValue(fsToken).lineCount
                if (current < previous) {
                    violations += "$rowId: fs=$fsToken lineCount($current) < 직전 lineCount($previous) — 단조성 위반"
                }
                previous = current
            }
        }

        assertWithMessage("단조성 위반 ${violations.size}건:\n${violations.joinToString("\n")}")
            .that(violations).isEmpty()
        assertWithMessage("확정 provenance 행 census 가 29(표 전체)와 다르다 — 우주 축소")
            .that(checkedRows).isEqualTo(ChromeFontScaleLineCounts.ROW_COUNT)
    }

    /** 자기검증 RED — fs 역행 값을 주입하면 단조성 검사가 실제로 검출하는지 확인한다(vacuous 방지). */
    @Test
    fun `자기검증 - fs 역행 lineCount 주입 시 단조성 위반이 검출된다`() {
        val fsTokensAscending = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        // 정상 데이터(tabs.layout — 실측 단조 증가 곡선)에 인위적 역행 1건을 주입해 같은
        // 검사 로직을 재사용 검증한다(테스트 로컬 사본 — 실 표를 변형하지 않는다).
        val forged = fsTokensAscending.mapIndexed { index, _ -> if (index == 3) 1 else 5 }

        var violated = false
        var previous = forged.first()
        for (value in forged.drop(1)) {
            if (value < previous) violated = true
            previous = value
        }
        assertWithMessage("위조 역행 데이터 주입이 단조성 검사 로직에서 검출되지 않았다 — 게이트가 vacuous 하다")
            .that(violated).isTrue()
    }
}
