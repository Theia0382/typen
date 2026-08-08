package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * DRAW 탭 Section 0(`draw.switch0.*`)과 Section 4(`draw.switch4.*`)의 switchRow 는 텍스트
 * 구조가 같다 — 제목(body-medium) + 설명(body-small), [TextSlotCombine.SUM] 결합. 두 행의
 * lineCount 곡선이 특정 fs 에서 우연히 같아지면, 그 fs 에서는 **어느 typescale 모델을 쓰든**
 * 두 행의 텍스트 결합 높이가 정확히 같아야 한다 — 이는 모델에 의존하지 않는 구조적 귀결이다.
 *
 * 확정 census 에서 두 행의 lineCount 구성이 일치하는 fs 는 여러 지점에 걸쳐 있다(제목 1줄 +
 * 설명 2줄 구성은 fs=1.0 부터 성립한다). 실기기 캡처 판정이 두 행의 잔여값을 서로 같다고 관측한
 * 것은 이 구조적 등식의 구체 사례다. 그 관측 수치 자체는 typescale 모델이 바뀌면 함께 이동하는
 * 값이라 이 게이트는 수치를 pin 하지 않고, 모델이 바뀌어도 살아남는 **구조 등식**만 pin 한다 —
 * 어느 typescale 모델로 재실행해도 이 등식은 성립해야 한다.
 */
class DesignPreviewSwitchRowStructuralEquivalenceGateTest {

    private data class SwitchRowCurves(
        val titleLcByFsToken: Map<Int, Int>,
        val subtitleLcByFsToken: Map<Int, Int>
    )

    private fun curvesOf(titleLcRef: String, subtitleLcRef: String): SwitchRowCurves {
        val fsTokens = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        val titleTable = ChromeFontScaleLineCounts.table.getValue(titleLcRef)
        val subtitleTable = ChromeFontScaleLineCounts.table.getValue(subtitleLcRef)
        return SwitchRowCurves(
            titleLcByFsToken = fsTokens.associateWith { titleTable.getValue(it).lineCount },
            subtitleLcByFsToken = fsTokens.associateWith { subtitleTable.getValue(it).lineCount }
        )
    }

    @Test
    fun `switch0 switch4 의 title subtitle lineCount 가 동시에 같은 fs 에서는 결합 텍스트 높이가 정확히 같다`() {
        val section0 = curvesOf("draw.switch0.title", "draw.switch0.subtitle")
        val section4 = curvesOf("draw.switch4.title", "draw.switch4.subtitle")

        val section0Slots = listOf(
            RowTextSlot("body-medium", "draw.switch0.title"),
            RowTextSlot("body-small", "draw.switch0.subtitle")
        )
        val section4Slots = listOf(
            RowTextSlot("body-medium", "draw.switch4.title"),
            RowTextSlot("body-small", "draw.switch4.subtitle")
        )

        var structurallyIdenticalFsCount = 0
        var structurallyDifferentFsCount = 0
        for (fs in DesignPreviewProfile.FONT_SCALES) {
            val fsToken = fs.toFontScaleToken()
            val titleMatches = section0.titleLcByFsToken.getValue(fsToken) == section4.titleLcByFsToken.getValue(fsToken)
            val subtitleMatches =
                section0.subtitleLcByFsToken.getValue(fsToken) == section4.subtitleLcByFsToken.getValue(fsToken)

            val combined0 = section0Slots.sumOf {
                DesignPreviewGeometryReference.textSlotHeightDp(it, fs, DesignPreviewProfile.BASE.densityDpi)
            }
            val combined4 = section4Slots.sumOf {
                DesignPreviewGeometryReference.textSlotHeightDp(it, fs, DesignPreviewProfile.BASE.densityDpi)
            }

            if (titleMatches && subtitleMatches) {
                structurallyIdenticalFsCount++
                assertWithMessage(
                    "fs=$fsToken — title/subtitle lineCount 가 두 섹션에서 같은데 텍스트 결합 높이가 다르다" +
                        "(S0=$combined0, S4=$combined4) — 구조 등식 위반"
                ).that(combined0).isEqualTo(combined4)
            } else {
                structurallyDifferentFsCount++
                assertWithMessage(
                    "fs=$fsToken — title/subtitle lineCount 가 다른데 텍스트 결합 높이가 우연히 같다" +
                        "(S0=$combined0, S4=$combined4) — 검사 우주가 부실할 위험"
                ).that(combined0).isNotEqualTo(combined4)
            }
        }

        // fs=0.8/0.9/1.0/1.08/1.15/2.0(6개) 는 title·subtitle lc 가 모두 같고,
        // fs=1.3/1.5(title 만 S4 가 앞서 2줄로 전환)·1.7(subtitle 만 S0 가 앞서 3줄로 전환)
        // 3개는 구조가 갈린다 — census 정정 후 확정된 곡선의 구조적 귀결이다.
        assertWithMessage("구조 동일 fs 개수가 6 이 아니다").that(structurallyIdenticalFsCount).isEqualTo(6)
        assertWithMessage("구조 상이 fs 개수가 3 이 아니다").that(structurallyDifferentFsCount).isEqualTo(3)
    }

    /**
     * fs=1.15(280dpi) 는 실기기 캡처(V-M1) 판정이 두 행의 잔여값이 서로 같다고 직접 관측한
     * 지점이다 — 위 전수 검사가 이미 이 fs 를 포함해 등식을 확인하지만, 그 관측이 인용하는
     * 정확한 지점을 별도로 명시해 pin 한다.
     */
    @Test
    fun `fs=1_15 에서 switch0 switch4 텍스트 결합 높이가 정확히 같다 - 실기기 캡처 S0=S4 잔여 관측 지점`() {
        val fs = 1.15
        val section0Slots = listOf(
            RowTextSlot("body-medium", "draw.switch0.title"),
            RowTextSlot("body-small", "draw.switch0.subtitle")
        )
        val section4Slots = listOf(
            RowTextSlot("body-medium", "draw.switch4.title"),
            RowTextSlot("body-small", "draw.switch4.subtitle")
        )

        val combined0 = section0Slots.sumOf {
            DesignPreviewGeometryReference.textSlotHeightDp(it, fs, DesignPreviewProfile.BASE.densityDpi)
        }
        val combined4 = section4Slots.sumOf {
            DesignPreviewGeometryReference.textSlotHeightDp(it, fs, DesignPreviewProfile.BASE.densityDpi)
        }

        assertWithMessage("fs=1.15 에서 S0/S4 텍스트 결합 높이가 다르다(S0=$combined0, S4=$combined4)")
            .that(combined0).isEqualTo(combined4)
    }
}
