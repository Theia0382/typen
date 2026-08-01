package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * [SwitchRowLineWrapOracle](hmtx 기반 폭 예산 greedy 줄바꿈 해석 오라클)이 산출한
 * `draw.switch0.subtitle` 예측 lineCount 곡선과, 계측 하니스가 실기기에서 재채취한 실측 census
 * 를 셀 단위로 대조해 이탈 셀을 **기록**한다.
 *
 * 이 파일은 이탈을 해소하지 않는다 — 오라클과 census 는 서로 다른 원천(폭 예산 해석 vs 실기기
 * 렌더)이므로 두 곡선이 정확히 어느 셀에서 갈리는지 pin 해, census 재채취 시 그 이탈 셀 집합이
 * 조용히 더 벌어지지 않았는지 보장하는 기준선으로 삼는다. 위험 방향 판정(오라클이 census 보다
 * 많은 줄을 요구하는 census 과소보고 검출)과 경계 마진 면제는 [SwitchRowLineWrapOracleGateTest]
 * 가 전담한다 — 이 파일은 방향 무관하게 "몇 개 셀에서, 어느 방향으로" 갈리는지만 기록한다.
 */
class ChromeFontScalePredictedCurveDeviationTest {

    /**
     * 오라클의 예측 lineCount 곡선 — fs 0.8→2.0 9토큰, [SwitchRowLineWrapOracle.predictLineCount]
     * 실행 결과 그대로다(손전사 리터럴이 아니다 — 오라클이 갱신되면 이 곡선도 자동 추종한다).
     */
    private val predictedCurve: List<Int> by lazy {
        val slot = SwitchRowLineWrapOracle.SLOTS.single { it.rowId == "draw.switch0.subtitle" }
        DesignPreviewProfile.FONT_SCALES.map { fs -> SwitchRowLineWrapOracle.predictLineCount(slot, fs) }
    }

    @Test
    fun `draw switch0 subtitle 실측 census 가 해석 오라클 예측 곡선과 정확히 2개 셀에서만 이탈한다`() {
        assertWithMessage("오라클 예측 곡선이 독립 리터럴 기대값(Investigation 유도)과 다르다 — 오라클 구현 drift")
            .that(predictedCurve).isEqualTo(listOf(1, 2, 2, 2, 2, 2, 2, 2, 3))

        val actualCurve = DesignPreviewProfile.FONT_SCALES.map { fs ->
            ChromeFontScaleLineCounts.table.getValue("draw.switch0.subtitle")
                .getValue(fs.toFontScaleToken()).lineCount
        }

        assertWithMessage("예측 곡선 길이가 9(fs 토큰 수) 가 아니다").that(predictedCurve).hasSize(9)
        assertWithMessage("실측 곡선 길이가 9(fs 토큰 수) 가 아니다").that(actualCurve).hasSize(9)

        val deviations = DesignPreviewProfile.FONT_SCALES.mapIndexedNotNull { index, fs ->
            val predicted = predictedCurve[index]
            val actual = actualCurve[index]
            if (predicted != actual) {
                Triple(fs.toFontScaleToken(), predicted, actual)
            } else {
                null
            }
        }

        assertWithMessage(
            "이탈 셀 fs 토큰 집합이 {90, 170} 이 아니다 — 실측 " +
                "(${deviations.joinToString { (fsToken, p, a) -> "fs=$fsToken predicted=$p actual=$a" }})"
        ).that(deviations.map { it.first }).containsExactly(90, 170)

        // fs=0.9: 예측 2줄(경계 여유 −1.3%) vs 실측 1줄 — 실기기가 경계에서 wrap 하지 않음을 확정.
        val fs90 = deviations.single { it.first == 90 }
        assertWithMessage("fs=0.9 이탈 방향이 예측(2)>실측(1) 이 아니다").that(fs90.second > fs90.third).isTrue()

        // fs=1.7: 예측 2줄 vs 실측 3줄 — 해석 모델의 발산 시작점(fs=1.15↔1.3)보다 늦은 지점에서
        // 추가로 한 번 더 갈린다.
        val fs170 = deviations.single { it.first == 170 }
        assertWithMessage("fs=1.7 이탈 방향이 예측(2)<실측(3) 이 아니다").that(fs170.second < fs170.third).isTrue()
    }

    /**
     * 자기검증 — 예측 곡선에 위조 셀을 추가로 넣으면(이탈 셀이 3개가 되도록) 위 pin 이
     * `containsExactly` 위반으로 즉시 검출되는지, 판정 로직을 그대로 재사용해 확인한다.
     */
    @Test
    fun `자기검증 - 예측 곡선에 위조 이탈 셀을 추가하면 이탈 집합이 늘어난 것이 검출된다`() {
        val forgedPredictedCurve = predictedCurve.toMutableList().also { it[4] = it[4] + 1 } // fs=1.15 위조
        val actualCurve = DesignPreviewProfile.FONT_SCALES.map { fs ->
            ChromeFontScaleLineCounts.table.getValue("draw.switch0.subtitle")
                .getValue(fs.toFontScaleToken()).lineCount
        }

        val deviations = DesignPreviewProfile.FONT_SCALES.mapIndexedNotNull { index, fs ->
            if (forgedPredictedCurve[index] != actualCurve[index]) fs.toFontScaleToken() else null
        }

        assertWithMessage("위조 주입 후 이탈 셀 집합이 {90, 115, 170} 이 아니다 — 자기검증이 vacuous 하다")
            .that(deviations).containsExactly(90, 115, 170)
    }
}
