package com.starpiece.docunote.presentation.compose.preview

/**
 * DRAW 탭 switchRow(Section 0/4) 제목·설명 텍스트의 hmtx 기반 폭 예산 greedy 줄바꿈 해석
 * 오라클 — [ChromeFontScaleLineCounts] 가 기록한 census lineCount 와 독립적으로 예측
 * lineCount 를 산출한다.
 *
 * `GEO.lineCounts`(엔진 emit 산출)를 전혀 읽지 않는 원천이다 — 앱 내장 폰트 자산을
 * [SfntMetricsParser] 로 직접 파싱해 각 문자의 실 glyph advance width(hmtx, cmap 경유)를 구하고,
 * 실 typescale fontSize dp([DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP] 경유)와 tracking
 * dp 를 더해 문자 폭을 얻은 뒤, [TEXT_WIDTH_BUDGET_DP] 예산 안에서 문자 단위(공백 포함, 단어
 * 단위 아님) greedy 줄바꿈을 시뮬레이션한다.
 *
 * 문자 단위 greedy 는 실 렌더 줄 수의 **보수적 하한**이다 — 단어 경계 wrap 이 개입하면 실제
 * 필요한 줄 수는 이 하한 이상이 된다. 그래서 판정 방향도 한 쪽만 성립한다(아래).
 *
 * 이 오라클은 truth 가 아니다 — census([ChromeFontScaleLineCounts])가 유일한 실기기 truth
 * 원천이고(D90=A), 이 오라클은 그 census 가 실제 필요한 줄 수보다 **적게** 보고하는 위험(폭
 * 초과인데 census 는 여전히 N 줄로 남아 있어 레이아웃이 그 N 줄 높이만 예약하는 상황)을
 * 기계적으로 검출하는 교차 검증 축이다.
 */
object SwitchRowLineWrapOracle {

    /**
     * DRAW 탭 switchRow 텍스트 Column 의 실 폭(dp) — `TOOLBAR_WIDTH_DP`(240.0) −
     * `PANEL_PADDING_DP`(16.0)×2 − `SwitchTokens.TrackWidth`(52.0, M3 Switch 트랙 폭) = 156.0.
     * `DrawTab.kt` 의 `Row(Arrangement.SpaceBetween) { Column(weight(1f)) { ... }; Switch(...) }`
     * 구조에서 weighted 자식 하나가 잔여 폭을 전부 소비하므로 유도된다(별도 간격 토큰 없음) —
     * [DesignPreviewSwitchRowTextWidthGateTest.EXPECTED_TEXT_WIDTH_DP] 와 같은 실 레이아웃
     * 사실에서 독립적으로 유도한 값이다(그 파일의 상수를 참조하지 않는다 — replica 방지).
     */
    const val TEXT_WIDTH_BUDGET_DP: Double = 156.0

    /**
     * switchRow 제목 역할의 letterSpacing(sp) — `Typography.kt` `bodyMedium.letterSpacing` 손전사.
     * 반사 스냅샷과의 정합은 [SwitchRowLineWrapOracleGateTest] 의 tracking drift 게이트가 봉인한다.
     */
    const val TITLE_TRACKING_SP = 0.25

    /**
     * switchRow 설명 역할의 letterSpacing(sp) — `Typography.kt` `bodySmall.letterSpacing` 손전사.
     * 반사 스냅샷과의 정합은 [SwitchRowLineWrapOracleGateTest] 의 tracking drift 게이트가 봉인한다.
     */
    const val SUBTITLE_TRACKING_SP = 0.4

    /**
     * 해석 오라클이 대조하는 슬롯 하나 — census rowId(census 조회 키) + typescale 역할 +
     * tracking sp + 실 문자열([DrawTab.kt] switchRow 제목/설명 리터럴).
     */
    data class Slot(val rowId: String, val role: String, val trackingSp: Double, val text: String)

    /** DRAW 탭 switchRow(Section 0/4) 제목·설명 4슬롯 — [ChromeFontScaleLineCounts.table] 의 대응 행과 1:1. */
    val SLOTS: List<Slot> = listOf(
        Slot("draw.switch0.title", "body-medium", TITLE_TRACKING_SP, "손글씨 입력 모드"),
        Slot("draw.switch0.subtitle", "body-small", SUBTITLE_TRACKING_SP, "활성화 시 화면 터치로 손글씨 입력"),
        Slot("draw.switch4.title", "body-medium", TITLE_TRACKING_SP, "스타일러스 펜만 사용"),
        Slot("draw.switch4.subtitle", "body-small", SUBTITLE_TRACKING_SP, "터치 입력 무시 (향후 구현 예정)")
    )

    /**
     * [slot] 이 [fs] 에서 필요한 예측 lineCount — [wrapOverflowPercents] 가 보고하는 줄바꿈 발생
     * 횟수 + 1.
     */
    fun predictLineCount(slot: Slot, fs: Double): Int = wrapOverflowPercents(slot, fs).size + 1

    /**
     * [slot] 텍스트를 [fs] 에서 [TEXT_WIDTH_BUDGET_DP] 예산으로 greedy 줄바꿈 시뮬레이션했을 때,
     * 줄이 넘어가는(예산을 초과해 새 줄을 시작하는) 각 지점의 초과율(%) 목록 — 목록 크기가
     * 줄바꿈 발생 횟수([predictLineCount] − 1)다. n 번째(0-index) 원소는 census 가 `n+1` 줄로
     * 주장할 때, 실제로는 그보다 더 필요하다고 이 오라클이 판단하는 지점의 초과율이다.
     *
     * 문자 단위(공백 포함) greedy 다 — 단어 경계 wrap 이 아니다. 따라서 산출은 실 렌더 줄 수의
     * 보수적 하한이며, 검출도 한 방향(census 가 이 하한보다 적게 보고하는 경우)에서만 성립한다.
     */
    fun wrapOverflowPercents(slot: Slot, fs: Double): List<Double> {
        val fontSizeDp = DesignPreviewProfile.spToDp(
            DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue(slot.role),
            fs
        )
        val trackingDp = DesignPreviewProfile.spToDp(slot.trackingSp, fs)
        val metrics = DesignPreviewFontMetrics.regular

        var lineWidthDp = 0.0
        val overflowPercents = mutableListOf<Double>()
        for (ch in slot.text) {
            val glyphAdvanceUnits = metrics.advanceWidthOf(ch.code)
            val charWidthDp = glyphAdvanceUnits.toDouble() / metrics.unitsPerEm * fontSizeDp + trackingDp
            val candidateDp = lineWidthDp + charWidthDp
            if (candidateDp > TEXT_WIDTH_BUDGET_DP) {
                overflowPercents += (candidateDp - TEXT_WIDTH_BUDGET_DP) / TEXT_WIDTH_BUDGET_DP * 100.0
                lineWidthDp = charWidthDp
            } else {
                lineWidthDp = candidateDp
            }
        }
        return overflowPercents
    }
}
