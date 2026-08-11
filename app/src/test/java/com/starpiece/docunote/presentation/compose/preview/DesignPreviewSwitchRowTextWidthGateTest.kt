package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.presentation.compose.preview.DesignPreviewChromeMockupGenerator.ChromeStageVariant
import org.junit.Test

/**
 * DRAW 탭 switchRow(Section 0 "손글씨 입력 모드" · Section 4 "스타일러스 펜만 사용") 제목/설명
 * 텍스트 폭이 실 `DrawTab.kt` 레이아웃과 일치하는지 대조한다.
 *
 * # 배경 — fs=1.15 switch4 제목/설명 겹침(사용자 브라우저 실관측)
 *
 * `switchRow()`(`DesignPreviewChromeMockupGenerator.kt`)가 산정하던 텍스트 폭은
 * `CONTENT_WIDTH_DP(208) - SWITCH_TRACK_WIDTH_DP(52) - 8`(148dp)이었다 — 마지막 8dp 는
 * "Switch 행 텍스트 블록과 track 사이 시각 간격 근사"라는 자기-주석이 이미 밝히듯 실
 * `DrawTab.kt:287-308` 코드에는 대응하는 간격이 없다: `Row(Arrangement.SpaceBetween)` 안에
 * `Column(Modifier.weight(1f))`(텍스트) + `Switch`(고정 폭) 2개 자식뿐이라, weighted 자식
 * 하나가 잔여 폭을 전부 소비해 `Arrangement.SpaceBetween` 이 분배할 여유가 없다 — 텍스트
 * Column 은 `CONTENT_WIDTH_DP - SWITCH_TRACK_WIDTH_DP`(156dp) 전부를 차지한다.
 *
 * fs=1.15 에서 Section 4 제목("스타일러스 펜만 사용")은 148dp 예산 대비 실측 폭 146.07dp(embedded
 * `notosans-kr-subset-regular.woff2` hmtx 전수 합 + tracking, 여백 1.93dp/1.3%)로 브라우저의
 * 실 텍스트 셰이핑 오차 흡수 여유가 사실상 없었다 — 게다가 Section 4 는 `vPad=0`(패딩 없이
 * Switch 최소 터치 슬롯이 지배)라 제목이 예측보다 단 몇 px 만 더 넓게 셰이핑돼도 흡수할 세로
 * 여유가 전혀 없다(제목 박스 바로 아래가 설명 박스 시작점). 148dp 는 실 코드에 없는 폭이므로,
 * `ChromeFontScaleLineCountHarnessTest`(androidTest, 실 `DrawTab` 240dp 호스팅 — 텍스트
 * Column 이 실제로 차지하는 폭도 156dp)가 기록한 lineCount census 와 애초에 다른 폭을 전제하고
 * 있었다. 156dp 로 고치면 여백이 9.93dp(6.4%)로 넓어져 이 여유 소진이 해소된다.
 *
 * # 이 게이트가 대조하는 것
 *
 * [EXPECTED_TEXT_WIDTH_DP]는 이 KDoc 이 인용한 `DrawTab.kt` 실 레이아웃 사실(Row/weight/Switch)
 * 에서 손으로 유도한 독립 리터럴이다(생성기 상수 재참조 없음 — replica 방지). 커밋된
 * `docs/design-preview/index.html`(실 산출물, [DesignPreviewGeneratorTest] 가 신선도를 보증)
 * 에서 제목/설명 div 의 인라인 `width` px 값을 밀도별로 그대로 읽어(재유도 아닌 실 노드 소비)
 * dp 로 환산한 뒤 [EXPECTED_TEXT_WIDTH_DP] 집합과 대조한다.
 */
class DesignPreviewSwitchRowTextWidthGateTest {

    companion object {
        /**
         * DRAW 탭 switchRow 텍스트 Column 의 실 폭(dp) — `TOOLBAR_WIDTH_DP`(240.0) −
         * `PANEL_PADDING_DP`(16.0)×2 − `SwitchTokens.TrackWidth`(52.0, M3 Switch 트랙 폭) =
         * 156.0. `DrawTab.kt:287-308` 의 `Row(Arrangement.SpaceBetween) { Column(weight(1f)) {
         * ... }; Switch(...) }` 구조에서, weighted 자식 하나가 잔여 폭을 전부 소비해
         * `SpaceBetween` 이 분배할 여유 폭이 없으므로 유도된다(별도 간격 토큰 없음).
         */
        private const val EXPECTED_TEXT_WIDTH_DP = 156.0

        private const val SWITCH0_TITLE = "손글씨 입력 모드"
        private const val SWITCH0_SUBTITLE = "활성화 시 화면 터치로 손글씨 입력"
        private const val SWITCH4_TITLE = "스타일러스 펜만 사용"
        private const val SWITCH4_SUBTITLE = "터치 입력 무시 (향후 구현 예정)"
    }

    private fun widthsPxFor(html: String, cssClass: String, text: String): Set<Double> {
        // 다중 줄(N≥2) 슬롯은 `height:...px;` 뒤에 인라인 `line-height:...px;` 가 추가로 emit
        // 된다(`multiLineInlineLineHeightStyle`) — 단일 줄은 그 자리가 빈 문자열이라
        // `height:...px; ` 뒤 trailing space 뿐이다. 두 경우 모두 매치하도록 그 구간을 관대하게
        // 둔다(폭 대조 관심사와 무관한 attr 이므로 캡처하지 않는다).
        val pattern = Regex(
            """<div class="$cssClass"[^>]*style="left:[0-9.]+px; top:[0-9.]+px; """ +
                """width:([0-9.]+)px; height:[0-9.]+px; (?:line-height:[0-9.]+px; )?">""" +
                Regex.escape(text) + """</div>"""
        )
        val matches = pattern.findAll(html).map { it.groupValues[1].toDouble() }.toSet()
        assertWithMessage("커밋본에서 \"$text\"($cssClass) 박스를 하나도 찾지 못했다 — 정규식 형식 이상 또는 텍스트 유실")
            .that(matches).isNotEmpty()
        return matches
    }

    @Test
    fun `switch4 제목-설명 텍스트 폭이 실 DrawTab weight(1f) 레이아웃 폭과 밀도 전 구간 일치한다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val expectedWidthsPx = DesignPreviewProfile.DISPLAY_PROFILES
            .map { it.dpToPx(EXPECTED_TEXT_WIDTH_DP) }
            .toSet()

        val titleWidthsPx = widthsPxFor(html, "chrome-value", SWITCH4_TITLE)
        assertWithMessage(
            "switch4 제목(\"$SWITCH4_TITLE\") 박스 폭 집합 $titleWidthsPx 이 실 DrawTab 레이아웃 " +
                "기대 폭 $expectedWidthsPx 과 다르다 — SWITCH_TEXT_TRACK_GAP_DP 류 가공(허구) 간격이 재유입됐다"
        ).that(titleWidthsPx).isEqualTo(expectedWidthsPx)

        val subtitleWidthsPx = widthsPxFor(html, "chrome-sublabel", SWITCH4_SUBTITLE)
        assertWithMessage(
            "switch4 설명(\"$SWITCH4_SUBTITLE\") 박스 폭 집합 $subtitleWidthsPx 이 실 DrawTab 레이아웃 " +
                "기대 폭 $expectedWidthsPx 과 다르다"
        ).that(subtitleWidthsPx).isEqualTo(expectedWidthsPx)
    }

    @Test
    fun `switch0 제목-설명 텍스트 폭도 동일 기대 폭 집합과 일치한다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val expectedWidthsPx = DesignPreviewProfile.DISPLAY_PROFILES
            .map { it.dpToPx(EXPECTED_TEXT_WIDTH_DP) }
            .toSet()

        val titleWidthsPx = widthsPxFor(html, "chrome-value", SWITCH0_TITLE)
        assertWithMessage("switch0 제목 박스 폭 집합 $titleWidthsPx 이 기대 폭 $expectedWidthsPx 과 다르다")
            .that(titleWidthsPx).isEqualTo(expectedWidthsPx)

        val subtitleWidthsPx = widthsPxFor(html, "chrome-sublabel", SWITCH0_SUBTITLE)
        assertWithMessage("switch0 설명 박스 폭 집합 $subtitleWidthsPx 이 기대 폭 $expectedWidthsPx 과 다르다")
            .that(subtitleWidthsPx).isEqualTo(expectedWidthsPx)
    }

    /**
     * switch0/switch4 제목·설명 박스의 `subTop` 이 `DocunoteGeometryEngine.compute(fsToken)`
     * 산출에서 fs 9단계 × 밀도 5단계 = 45조합 × 2행 = 90조합 전 구간 `titleTop + titleH` 와
     * 정확히 일치하는지 pin 한다.
     *
     * # 스코프 — tautology 공시
     *
     * 이 pin 은 `subTop` 이 `titleTop + titleH` 와 **항등**임을 봉인할 뿐, 폭 기반 실 렌더 겹침
     * 위험을 독립적으로 검증하지 않는다 — `computeToolbarSection`
     * 의 switchRow 분기(`DesignPreviewGeometryEngineGenerator.kt`)가 `entry.subTop =
     * (textTop + titleH) * section.s`(`titleTop = textTop * section.s`, `titleH = titleH *
     * section.s` 와 동일한 배율 `section.s`)로 `subTop` 을 **정의 자체로** `titleTop + titleH`
     * 와 항등이 되도록 산출하므로, 이 대조는 두 산출 경로(entry 필드 vs 그 필드들의 합)가 서로
     * 흔들리지 않았는지 확인하는 회귀 pin(항등 봉인)이지 "실제 텍스트 폭이 예산 안에 들어와
     * 겹치지 않는다"는 독립 판정이 아니다(tautology). 텍스트가 폭 예산(156dp)을 실제로 넘어서
     * census 가 예약한 박스를 침범하는지 감지하는 책임은 [SwitchRowLineWrapOracle] 기반 census
     * 과소보고 검출 축([SwitchRowLineWrapOracleGateTest])이 진다 — 폭 여유 확보는 그 축과 위
     * 텍스트 폭 대조 두 곳이 나눠 담당하고, 이 pin 은 세로 배치 항등만 지킨다.
     */
    @Test
    fun `switch0-switch4 subTop 이 fs9 x 밀도5 = 45조합 전 구간에서 titleTop+titleH 와 항등이다`() {
        var checkedPairs = 0
        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            val variantIndex = ChromeStageVariant.entries.indexOf(ChromeStageVariant.DRAW_DEFAULT)

            for (fsToken in DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }) {
                val computed = bridge.compute(fsToken)
                for (densityIndex in DesignPreviewProfile.DISPLAY_PROFILES.indices) {
                    val sectionIndex = densityIndex * ChromeStageVariant.entries.size + variantIndex
                    val section = sections[sectionIndex]
                    val rows = requireNotNull(section.rows) { "섹션 $sectionIndex rows 가 null 이다" }
                    val computedRows = requireNotNull(computed[sectionIndex]).rows

                    val switchRowIndices = rows.withIndex()
                        .filter { (_, row) -> row.k == "switchRow" }
                        .map { it.index }
                    assertWithMessage("fs=$fsToken density=$densityIndex — switchRow 가 2개(Section 0/4)가 아니다")
                        .that(switchRowIndices).hasSize(2)

                    for (rowIndex in switchRowIndices) {
                        val entry = computedRows[rowIndex]
                        val titleBottom = requireNotNull(entry.titleTop) + requireNotNull(entry.titleH)
                        val subTop = requireNotNull(entry.subTop)
                        // IEEE754 배정도 누적 오차(px 단위 대비 10^-13 급) 허용 — 항등 봉인이지
                        // bit 단위 동일 요구가 아니다. 양측 단언이라 간극이 벌어지는 방향도 잡는다.
                        assertWithMessage(
                            "fs=$fsToken density=$densityIndex row=$rowIndex — subTop($subTop) 이 " +
                                "titleTop+titleH($titleBottom) 와 항등이 아니다(실 겹침 판정은 " +
                                "SwitchRowLineWrapOracleGateTest 소관)"
                        ).that(kotlin.math.abs(titleBottom - subTop)).isLessThan(1e-6)
                        checkedPairs++
                    }
                }
            }
        }

        assertWithMessage("검사된 (fs x 밀도 x switchRow) 조합 수가 45x2=90 이 아니다 — 스코프 붕괴")
            .that(checkedPairs).isEqualTo(90)
    }
}
