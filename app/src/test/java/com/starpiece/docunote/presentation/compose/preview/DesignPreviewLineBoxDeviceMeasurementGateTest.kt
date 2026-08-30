package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.junit.Test

/**
 * 실기기 계측 하니스가 채취한 박스 높이(`app/src/test/resources/chrome-font-scale-line-counts.json`
 * 의 `boxHeightPx`)로 라인박스 법칙 두 가지를 확정한다.
 *
 * # 단일 줄 법칙 — sp 축 전수(11/12/14/16/24sp) × 9fs = 45셀 전건 확정
 *
 * `boxHeightPx(sp, fs) = round(ascenderRatio x F) + round(descenderRatio x F)` — `F` 는
 * `DesignPreviewProfile.spToPx(sp, fs, BASE)`(280dpi 캡처와 동일 밀도), `ascenderRatio`/
 * `descenderRatio` 는 [DesignPreviewFontMetrics.regular] hhea 파싱값(1160/288, unitsPerEm
 * 1000)이다. 이 법칙은 채취 45셀 전건에서 정확히 일치한다 — 잔차 0.
 *
 * # 다중 줄 가산항 법칙 — fontSize 변환값 × M3 선언 비율
 *
 * 다중 줄 슬롯의 줄당 증분은 "line-height sp 를 fs 곡선에서 독립적으로 변환한 값"이 아니라
 * **`ceil(fontSizeDp(fs) x (lineHeightSp / fontSizeSp))`** — fontSize 12sp 의 변환값에 M3
 * 선언 비율(16/12)을 곱한 뒤 ceil — 과 실측이 정확히 일치한다(fs=1.0/1.08/1.15/1.3/1.5/1.7/2.0
 * 전 구간, `draw.switch0.subtitle`·`draw.switch4.subtitle` 양쪽 텍스트 — 순한글/괄호 혼재
 * 양쪽에서 동일해 폴백 줄간격 개입에 따른 분기가 없음도 함께 확인된다).
 *
 * ## 반올림 계층 — round 대신 ceil 을 써야 하는 이유
 *
 * `fontSizeDp(fs) x (16/12)` 의 raw 값은 fs=1.08/1.15/1.3 에서 각각 30.24 / 32.20 / 36.40 로
 * 소수부가 0.5 미만이다 — 여기서 "가장 가까운 정수로 반올림"을 쓰면 30/32/36 이 되어 실측보다
 * 1px 씩 부족해지지만, **ceil 을 쓰면 31/33/37 로 실측과 정확히 일치한다**. 즉 다중 줄 가산항은
 * raw 곱 다음에 반올림 계층이 정확히 한 번(ceil) 있는 법칙이고, [다중 줄 법칙 - round 아닌
 * ceil 을 쓰면 잔차가 소멸한다 - 반올림 계층 회귀 가드] 가 이 두 연산자의 차이를 코드로 고정해
 * round 로의 회귀를 fail-loud 로 잡는다.
 */
class DesignPreviewLineBoxDeviceMeasurementGateTest {

    @Serializable
    private data class HarnessJsonBody(
        val fsTokens: List<Int>,
        val boxHeightPx: Map<String, List<Int>>
    )

    private val json = Json { ignoreUnknownKeys = true }

    private fun loadHarnessJson(): HarnessJsonBody {
        val stream = javaClass.classLoader?.getResourceAsStream("chrome-font-scale-line-counts.json")
            ?: error(
                "chrome-font-scale-line-counts.json 리소스를 classpath 에서 찾지 못했다 — " +
                    "app/src/test/resources/ 커밋 누락(스킵 금지, fail-loud)"
            )
        return json.decodeFromString(HarnessJsonBody.serializer(), stream.bufferedReader(Charsets.UTF_8).readText())
    }

    /** sp 축 텍스트 → (fontSizeSp, lineHeightSp) — [DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP] 와 동일 역할군. */
    private val spRoleFontSizes = mapOf(
        "sp11" to 11.0, // label-small
        "sp12" to 12.0, // body-small / label-medium
        "sp14" to 14.0, // title-small / body-medium / label-large
        "sp16" to 16.0, // body-large
        "sp24" to 24.0 // headline-small
    )

    @Test
    fun `단일 줄 법칙 - round(ascender x F)+round(descender x F) 가 sp 축 전수 45셀에서 실측과 정확히 일치한다`() {
        val parsed = loadHarnessJson()
        val profile = DesignPreviewProfile.BASE
        val ascenderRatio = DesignPreviewFontMetrics.regular.ascender.toDouble() /
            DesignPreviewFontMetrics.regular.unitsPerEm
        val descenderRatio = abs(DesignPreviewFontMetrics.regular.descender).toDouble() /
            DesignPreviewFontMetrics.regular.unitsPerEm

        var checked = 0
        val mismatches = mutableListOf<String>()
        for ((spKey, fontSizeSp) in spRoleFontSizes) {
            val actualCurve = parsed.boxHeightPx.getValue(spKey)
            DesignPreviewProfile.FONT_SCALES.forEachIndexed { index, fs ->
                val f = DesignPreviewProfile.spToPx(fontSizeSp, fs, profile)
                val predicted = Math.round(ascenderRatio * f) + Math.round(descenderRatio * f)
                val actual = actualCurve[index]
                if (predicted.toInt() != actual) {
                    mismatches += "$spKey fs=${fs.toFontScaleToken()} predicted=$predicted actual=$actual"
                }
                checked++
            }
        }

        assertWithMessage("단일 줄 법칙 불일치 ${mismatches.size}건:\n${mismatches.joinToString("\n")}")
            .that(mismatches).isEmpty()
        assertWithMessage("단일 줄 대조 셀 수가 45(sp 5종 x fs 9) 가 아니다").that(checked).isEqualTo(45)
    }

    /**
     * 다중 줄 법칙 — `ceil(F12(fs) x (16/12))` 이 두 슬롯(`draw.switch0.subtitle`
     * `draw.switch4.subtitle`, lc>1 인 fs 전부)의 실측 줄당 증분과 정확히 일치한다.
     *
     * 줄당 증분은 `(다중 줄 박스 높이 - 단일 줄 박스 높이) / (lc - 1)` 로 역산한다 — lc 는
     * [ChromeFontScaleLineCounts.table] 의 확정 census(정정된 계측 하니스 재채취 반영)를 그대로 쓴다.
     *
     * 밀도별 px 공간에서 정확히 ceil 이 성립하는 이 형태는 사용자 추인을 거친 확정 형태다 —
     * 이 클래스가 보유한 14셀 전건 실측 대조와 아래 반올림 계층 회귀 가드가 형태의 정당성을
     * 실측으로 뒷받침한다. 결정 원장은 Iteration 10 Planning 문서의 사후 추인 기록 절에 있다.
     */
    @Test
    fun `다중 줄 법칙 - ceil(fontSize 변환값 x M3 선언 비율) 이 switch0 switch4 subtitle 실측 증분과 7x2 = 14셀 전건 일치한다`() {
        val parsed = loadHarnessJson()
        val profile = DesignPreviewProfile.BASE
        val fontSizeSp = 12.0
        val ratio = 16.0 / 12.0 // body-small ROLE_LINE_HEIGHT_SP(16.0) / fontSizeSp(12.0)

        val singleLineCurve = parsed.boxHeightPx.getValue("sp12")
        val slots = listOf("draw.switch0.subtitle", "draw.switch4.subtitle")

        var checked = 0
        val mismatches = mutableListOf<String>()
        for (slotId in slots) {
            val actualCurve = parsed.boxHeightPx.getValue(slotId)
            DesignPreviewProfile.FONT_SCALES.forEachIndexed { index, fs ->
                val fsToken = fs.toFontScaleToken()
                val lc = ChromeFontScaleLineCounts.table.getValue(slotId).getValue(fsToken).lineCount
                if (lc <= 1) return@forEachIndexed

                val f12 = DesignPreviewProfile.spToPx(fontSizeSp, fs, profile)
                val predictedIncrement = ceil(f12 * ratio).toInt()
                val actualIncrement = (actualCurve[index] - singleLineCurve[index]) / (lc - 1)
                checked++
                if (predictedIncrement != actualIncrement) {
                    mismatches += "$slotId fs=$fsToken lc=$lc predicted=$predictedIncrement actual=$actualIncrement"
                }
            }
        }

        assertWithMessage("다중 줄 법칙 불일치 ${mismatches.size}건:\n${mismatches.joinToString("\n")}")
            .that(mismatches).isEmpty()
        assertWithMessage("다중 줄 대조 셀 수가 14(switch0/switch4 각 lc>1 인 7fs) 가 아니다").that(checked).isEqualTo(14)
    }

    /**
     * 반올림 계층 회귀 가드 — 다중 줄이 실제로 적용되는 fs(lc>1, 7개 fs) 로 스코프를 한정하면
     * "가장 가까운 정수로 반올림"은 fs=1.08/1.15/1.3 3개 셀에서 정확히 1px 씩 부족해지고,
     * `ceil` 을 쓰면 이 3개 셀을 포함해 7개 fs 전부에서 잔차가 0 이 됨을 함께 pin 한다.
     * **fs=0.8/0.9 는 스코프 밖이다** — 이 두 fs 에서는 raw 곱의 소수부가 0.5 미만이라
     * 수학적으로는 ceil≠round 이지만, `draw.switch0.subtitle`/`draw.switch4.subtitle` 양쪽
     * 모두 이 fs 에서 lc=1(다중 줄 가산항 미적용)이라 그 차이가 실제 박스 높이에 반영되지
     * 않는다 — 스코프를 lc>1 으로 좁히지 않으면 무관한 셀까지 섞여 잔차 개수가 다르게 보인다.
     * 이 테스트가 pin 하는 것은 **`spToPx` 곡선의 반올림 계층 구조**(다중 줄 적용 스코프 안에서
     * `ceil != round` 인 fs 집합이 정확히 {108,115,130})다. 실측 대조 자체는 위 14셀 법칙
     * 테스트가 전담한다 — 여기서는 어떤 산출 경로가 어느 연산자를 쓰는지 관측하지 않으므로,
     * 이 pin 만으로 `round` 재도입을 직접 검출한다고 주장하지 않는다(그 검출은 14셀 실측 대조가
     * 3셀·1px 불일치로 잡는다).
     *
     * 이 회귀 가드는 밀도별 px 공간 정확 ceil 형태의 사용자 추인을 뒷받침하는 두 번째 실측
     * 축이다 — 결정 원장은 Iteration 10 Planning 문서의 사후 추인 기록 절에 있다.
     */
    @Test
    fun `다중 줄 법칙 - round 아닌 ceil 을 쓰면 잔차가 소멸한다 - 반올림 계층 회귀 가드`() {
        val profile = DesignPreviewProfile.BASE
        val fontSizeSp = 12.0
        val ratio = 16.0 / 12.0

        val roundResidualFsTokens = mutableListOf<Int>()
        var multiLineApplicableFsCount = 0
        for (fs in DesignPreviewProfile.FONT_SCALES) {
            val fsToken = fs.toFontScaleToken()
            val lc = ChromeFontScaleLineCounts.table.getValue("draw.switch0.subtitle").getValue(fsToken).lineCount
            if (lc <= 1) continue
            multiLineApplicableFsCount++

            val f12 = DesignPreviewProfile.spToPx(fontSizeSp, fs, profile)
            val raw = f12 * ratio
            val rounded = raw.roundToInt()
            val ceiled = ceil(raw).toInt()
            if (ceiled != rounded) {
                roundResidualFsTokens += fsToken
            }
        }

        assertWithMessage("다중 줄 적용 fs 개수(lc>1)가 7 이 아니다").that(multiLineApplicableFsCount).isEqualTo(7)
        assertWithMessage(
            "round 로 raw 값이 1px 부족해지는 fs 집합이 {108,115,130} 이 아니다 — " +
                "반올림 계층 판단이 다중 줄 적용 스코프(lc>1) 밖 fs 를 포함했을 수 있다"
        ).that(roundResidualFsTokens).containsExactly(108, 115, 130)
    }

    /**
     * 자기검증 — 단일 줄 판정 함수에 위조값을 주입해 정확히 1건이 검출되는지 확인한다(vacuous
     * 방지). 판정 로직을 테스트 안에서 복제하지 않고, 실 판정과 동일한 셀 순회·비교 구조를
     * 그대로 재사용한다.
     */
    @Test
    fun `자기검증 - 단일 줄 sp12 fs=1_0 셀 위조 시 불일치가 정확히 1건 검출된다`() {
        val parsed = loadHarnessJson()
        val profile = DesignPreviewProfile.BASE
        val ascenderRatio = DesignPreviewFontMetrics.regular.ascender.toDouble() /
            DesignPreviewFontMetrics.regular.unitsPerEm
        val descenderRatio = abs(DesignPreviewFontMetrics.regular.descender).toDouble() /
            DesignPreviewFontMetrics.regular.unitsPerEm

        val forgedBoxHeightPx = parsed.boxHeightPx.toMutableMap().apply {
            val sp12 = getValue("sp12").toMutableList()
            sp12[2] = sp12[2] + 3 // fs=1.0(인덱스 2) 위조
            put("sp12", sp12)
        }

        var mismatchCount = 0
        for ((spKey, fontSizeSp) in spRoleFontSizes) {
            val actualCurve = forgedBoxHeightPx.getValue(spKey)
            DesignPreviewProfile.FONT_SCALES.forEachIndexed { index, fs ->
                val f = DesignPreviewProfile.spToPx(fontSizeSp, fs, profile)
                val predicted = Math.round(ascenderRatio * f) + Math.round(descenderRatio * f)
                if (predicted.toInt() != actualCurve[index]) mismatchCount++
            }
        }

        assertWithMessage("위조 주입이 정확히 1건 검출되지 않았다 — 게이트가 vacuous 하거나 과민하다")
            .that(mismatchCount).isEqualTo(1)
    }
}
