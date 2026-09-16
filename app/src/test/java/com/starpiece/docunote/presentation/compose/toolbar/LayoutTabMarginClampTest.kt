package com.starpiece.docunote.presentation.compose.toolbar

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.CoordinateValidator
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import org.junit.Test

/**
 * D3 clamp 방어 회귀 가드 — `clampSingleMarginEmu` 경계값과 `applyPagePreset`/
 * `applyMarginPreset` 결선을 순수 도메인 타입만으로 직접 단언한다 (Robolectric 불요 —
 * plain JUnit4).
 *
 * `clampedTo`([PageMargins.clampedTo]) 직접 호출 케이스는
 * `PageSettingsWithPageSizeTest`(T2)로 이전했다 — 그 산식이 domain 으로 옮겨왔기
 * 때문이다. 본 파일은 `applyPagePreset`/`applyMarginPreset` **함수 자체**를 본다 — 이
 * 함수들을 실제로 호출하는 **UI 호출부** 의 결선은 `LayoutTabPresetDropdownTest` 의
 * G5-a(clamp)·G5-c(방향 유지) 가 메뉴 항목 실클릭으로 따로 고정한다(호출부를 인라인
 * `copy` 로 되돌리는 회귀는 여기서 검출되지 않는다. 여백 프리셋 적용 호출부의 결선은
 * G5-b 소관이다).
 */
class LayoutTabMarginClampTest {

    // ===== ① clampSingleMarginEmu — 본문 하한 20mm(720,000 EMU) 기준 상한 =====

    @Test
    fun `clampSingleMarginEmu boundary literal A5 width 100mm opposite clamps to 1008000`() {
        val result = clampSingleMarginEmu(
            valueEmu = 3_600_000L,
            oppositeEmu = 3_600_000L,
            pageDimensionEmu = 5_328_000L
        )

        assertWithMessage(
            "A5 폭(5,328,000)에서 반대면 100mm(3,600,000)일 때 상한은 " +
                "5,328,000-3,600,000-720,000=1,008,000 이어야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(1_008_000L)
    }

    @Test
    fun `clampSingleMarginEmu value just below boundary is identity`() {
        val result = clampSingleMarginEmu(
            valueEmu = 1_007_999L,
            oppositeEmu = 3_600_000L,
            pageDimensionEmu = 5_328_000L
        )

        assertWithMessage(
            "상한(1,008,000) 바로 아래 값은 clamp 되지 않고 항등이어야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(1_007_999L)
    }

    @Test
    fun `clampSingleMarginEmu zero lower boundary is identity`() {
        val result = clampSingleMarginEmu(
            valueEmu = 0L,
            oppositeEmu = 0L,
            pageDimensionEmu = 20_000_000L
        )

        assertWithMessage("0 입력은 하한 경계에서 항등이어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(0L)
    }

    @Test
    fun `clampSingleMarginEmu A4 width opposite zero caps to MAX_MARGIN_EMU literal 3600000`() {
        // pageDimensionEmu 가 충분히 커서 상한이 min(MAX_MARGIN_EMU, dimension-opposite-720,000) 중
        // MAX_MARGIN_EMU(=100mm=3,600,000 EMU) 쪽에서 결정되는 경우 — A4 폭(7,560,000).
        val result = clampSingleMarginEmu(
            valueEmu = 5_000_000L,
            oppositeEmu = 0L,
            pageDimensionEmu = 7_560_000L
        )

        assertWithMessage(
            "A4 폭에서 반대면 0 이면 상한은 mm 입력 상한(100mm=3,600,000 EMU) 이어야 한다 " +
                "— 실제=$result"
        )
            .that(result)
            .isEqualTo(3_600_000L)
    }

    @Test
    fun `clampSingleMarginEmu A5 width opposite 40mm caps to content floor bound 3168000`() {
        val result = clampSingleMarginEmu(
            valueEmu = 3_600_000L,
            oppositeEmu = 1_440_000L,
            pageDimensionEmu = 5_328_000L
        )

        assertWithMessage(
            "A5 폭(5,328,000)에서 반대면 40mm(1,440,000)일 때 상한은 " +
                "5,328,000-1,440,000-720,000=3,168,000 이어야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(3_168_000L)
    }

    @Test
    fun `clampSingleMarginEmu 100mm width opposite 40mm caps to content floor bound 1440000`() {
        val result = clampSingleMarginEmu(
            valueEmu = 3_600_000L,
            oppositeEmu = 1_440_000L,
            pageDimensionEmu = 3_600_000L
        )

        assertWithMessage(
            "폭 100mm(3,600,000)에서 반대면 40mm(1,440,000)일 때 상한은 " +
                "3,600,000-1,440,000-720,000=1,440,000 이어야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(1_440_000L)
    }

    @Test
    fun `clampSingleMarginEmu saturated re-input converges to content floor bound 2160000 regardless of overflowing input value`() {
        // 이미 상한(2,160,000)에 포화한 면에 다른 초과 입력을 다시 넣어도 같은 상한으로
        // 수렴한다(입력값 자체가 아니라 상한이 결과를 결정한다) — 폭 100mm 에서 반대면 20mm.
        val result = clampSingleMarginEmu(
            valueEmu = 5_000_000L,
            oppositeEmu = 720_000L,
            pageDimensionEmu = 3_600_000L
        )

        assertWithMessage(
            "초과 입력값(5,000,000)은 폭 100mm·반대면 20mm 상한 " +
                "3,600,000-720,000-720,000=2,160,000 으로 수렴해야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(2_160_000L)
    }

    @Test
    fun `clampSingleMarginEmu dimension below content floor converges to zero`() {
        // 치수(360,000 = 10mm)가 본문 하한(720,000 = 20mm) 에 못 미치면 상한 후보가
        // 음수가 된다. 방어층이 coerceIn(empty range) 로 스스로 크래시하지 않고
        // 하한 0 으로 수렴해야 한다 — 이 축은 로드 문서에서만 도달 가능하다.
        val result = clampSingleMarginEmu(
            valueEmu = 1_000L,
            oppositeEmu = 0L,
            pageDimensionEmu = 360_000L
        )

        assertWithMessage(
            "치수가 본문 하한보다 작으면 예외 없이 0 으로 수렴해야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(0L)
    }

    @Test
    fun `clampSingleMarginEmu out-of-contract opposite larger than dimension converges to zero`() {
        // 계약 밖 입력 — 반대면이 이미 치수 이상이면 상한 후보가 음수가 된다. 방어층이
        // coerceIn(empty range) 로 스스로 크래시하지 않고 하한 0 으로 수렴해야 한다
        // (PageMargins/PageSize 는 init 검증이 없고 본 함수는 internal 이라 계약 밖 호출이
        // 컴파일 수준에서 막히지 않는다).
        val result = clampSingleMarginEmu(
            valueEmu = 1_000_000L,
            oppositeEmu = 6_000_000L,
            pageDimensionEmu = 5_328_000L
        )

        assertWithMessage("계약 밖 입력에서 예외 없이 0 으로 수렴해야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(0L)
    }

    // ===== ③ 결선 케이스 =====

    @Test
    fun `applyPagePreset clamps margins that would violate the new A5 page size without throwing`() {
        val original = PageSettings(
            pageSize = PageSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L),
            margins = PageMargins(left = 2_700_000L, top = 2_700_000L, right = 2_700_000L, bottom = 2_700_000L)
        )

        val result = original.applyPagePreset(PageSizePreset.A5)

        assertWithMessage(
            "A5(5,328,000x7,560,000) 적용 시 폭 축만 위반해 (5,328,000-1)/2=2,663,999 로 " +
                "cap 된 독립 리터럴 margins 를 반환해야 한다(예외 없이) — 실제=${result.margins}"
        )
            .that(result.margins)
            .isEqualTo(
                PageMargins(left = 2_663_999L, top = 2_700_000L, right = 2_663_999L, bottom = 2_700_000L)
            )
        assertThat(result.pageSize).isEqualTo(PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L))
    }

    /**
     * T17 — 프리셋 적용은 현재 방향(`pageSize.isWide`)을 유지해야 한다.
     *
     * wide A4(10,692,000 x 7,560,000) 호스트에 A5 를 적용하면 A5 도 전치되어
     * (7,560,000 x 5,328,000) 이어야 한다 — 카탈로그 그대로(5,328,000 x 7,560,000) 를
     * 반환하면 방향이 세로로 되돌아가는 회귀다.
     */
    @Test
    fun `applyPagePreset preserves wide orientation when applying A5 to a wide A4 host`() {
        val wideA4 = PageSettings(
            pageSize = PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L),
            margins = PageMargins.DEFAULT_40MM
        )

        val result = wideA4.applyPagePreset(PageSizePreset.A5)

        assertWithMessage(
            "wide A4 호스트에 A5 를 적용하면 전치된 (7,560,000 x 5,328,000) 이어야 한다 " +
                "— 카탈로그 그대로(5,328,000 x 7,560,000) 를 반환하면 방향이 세로로 되돌아간다 " +
                "— 실제=${result.pageSize}"
        )
            .that(result.pageSize)
            .isEqualTo(PageSize(widthEmu = 7_560_000L, heightEmu = 5_328_000L))
    }

    /**
     * T17 — 세로 A4 호스트에 A5 를 적용하면 카탈로그 그대로(전치 없음) 여야 한다 — 위
     * wide 케이스와 대비되는 양성 컨트롤(post-fix 공허 통과 차단).
     */
    @Test
    fun `applyPagePreset keeps tall orientation when applying A5 to a tall A4 host`() {
        val tallA4 = PageSettings(
            pageSize = PageSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L),
            margins = PageMargins.DEFAULT_40MM
        )

        val result = tallA4.applyPagePreset(PageSizePreset.A5)

        assertWithMessage(
            "세로 A4 호스트에 A5 를 적용하면 카탈로그 그대로 (5,328,000 x 7,560,000) 여야 " +
                "한다 — 실제=${result.pageSize}"
        )
            .that(result.pageSize)
            .isEqualTo(PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L))
    }

    @Test
    fun `applyMarginPreset caps NORMAL preset margins against a narrow 76mm non-preset page size without throwing`() {
        val narrowPageSize = PageSize(widthEmu = 2_736_000L, heightEmu = 7_200_000L) // 76mm x 200mm
        val original = PageSettings(
            pageSize = narrowPageSize,
            margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
        )

        val result = original.applyMarginPreset(MarginPreset.NORMAL)

        assertWithMessage(
            "폭 76mm(2,736,000) 비프리셋 용지에 NORMAL(1,440,000 사방) 적용 시 폭 축만 위반해 " +
                "(2,736,000-1)/2=1,367,999 로 cap 된 리터럴을 반환해야 한다(예외 없이) — " +
                "실제=${result.margins}"
        )
            .that(result.margins)
            .isEqualTo(
                PageMargins(left = 1_367_999L, top = 1_440_000L, right = 1_367_999L, bottom = 1_440_000L)
            )
    }

    // ===== clampPageDimensionEmu / parseMmToEmu 직접 호출 =====

    @Test
    fun `clampPageDimensionEmu just below new lower bound clamps up to MIN_PAGE_DIMENSION_EMU literal 3600000`() {
        val result = clampPageDimensionEmu(3_599_999L)

        assertWithMessage("새 하한(3,600,000) 바로 아래 값은 하한으로 clamp 되어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(3_600_000L)
    }

    @Test
    fun `clampPageDimensionEmu new lower bound literal is identity`() {
        assertThat(clampPageDimensionEmu(3_600_000L)).isEqualTo(3_600_000L)
    }

    @Test
    fun `clampPageDimensionEmu new upper bound literal is identity`() {
        assertThat(clampPageDimensionEmu(54_000_000L)).isEqualTo(54_000_000L)
    }

    @Test
    fun `clampPageDimensionEmu just above new upper bound clamps down to MAX_PAGE_DIMENSION_EMU literal 54000000`() {
        val result = clampPageDimensionEmu(54_000_001L)

        assertWithMessage("새 상한(54,000,000) 바로 위 값은 상한으로 clamp 되어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(54_000_000L)
    }

    /**
     * P27 — `parseMmToEmu` 가 범위 clamp 를 갖지 않는 순수 파서임을 직접 증명한다. 여백
     * 상한(100mm=3,600,000 EMU) 을 크게 넘는 150mm 입력이 clamp 없이 그대로
     * 5,400,000 EMU 로 파싱된다 — 범위 제한은 하류(용지는 `clampPageDimensionEmu`, 여백은
     * `clampSingleMarginEmu`)가 진다.
     */
    @Test
    fun `parseMmToEmu applies no range clamp - 150mm parses past the old 100mm margin ceiling`() {
        val result = parseMmToEmu("150", 0L)

        assertWithMessage(
            "parseMmToEmu(\"150\", 0) 가 범위 clamp 없이 5,400,000 EMU 를 반환해야 한다 " +
                "(150 x 36,000) — 실제=$result"
        )
            .that(result)
            .isEqualTo(5_400_000L)
    }

    /**
     * 용지 치수 범위 상수는 제품 실용 범위(100mm ~ 1,500mm) 값이지만, 기술 봉투
     * ([CoordinateSystem.EMU_PER_PT] 이상 · [CoordinateValidator.MAX_EMU_COORDINATE] 이하)
     * 안에 들어야 한다는 사실은 여전히 봉인 대상이다.
     */
    @Test
    fun `MIN_PAGE_DIMENSION_EMU and MAX_PAGE_DIMENSION_EMU stay within the technical envelope`() {
        assertWithMessage(
            "MIN_PAGE_DIMENSION_EMU(${MIN_PAGE_DIMENSION_EMU})가 EMU_PER_PT" +
                "(${CoordinateSystem.EMU_PER_PT}) 이상이어야 한다(PDF 1pt 하한 이상)"
        )
            .that(MIN_PAGE_DIMENSION_EMU)
            .isAtLeast(CoordinateSystem.EMU_PER_PT.toLong())

        assertWithMessage(
            "MAX_PAGE_DIMENSION_EMU(${MAX_PAGE_DIMENSION_EMU})가 MAX_EMU_COORDINATE" +
                "(${CoordinateValidator.MAX_EMU_COORDINATE}) 이하여야 한다(좌표계 상한을 넘지 않음)"
        )
            .that(MAX_PAGE_DIMENSION_EMU)
            .isAtMost(CoordinateValidator.MAX_EMU_COORDINATE)
    }

    // ===== T13 (Stage 23 동반) — MIN_CONTENT_EXTENT_EMU 정합 =====

    @Test
    fun `MIN_CONTENT_EXTENT_EMU is the literal 720000`() {
        assertWithMessage("본문 하한(20mm)은 720,000 EMU 여야 한다 — 실제=$MIN_CONTENT_EXTENT_EMU")
            .that(MIN_CONTENT_EXTENT_EMU)
            .isEqualTo(720_000L)
    }

    /**
     * 사용자 하한 근거의 실행형 — 본문 하한과 **여백 프리셋 카탈로그 전수 중 가장 넓은
     * 축별 합**의 합이 용지 하한을 넘지 않아야 한다. 특정 entry(NARROW 등)를 이름으로
     * 지목하지 않고 `entries` 전수 max 로 표현해, 카탈로그에 프리셋이 추가·개정돼도 이
     * 불변식이 자동으로 재검증된다(R71).
     */
    @Test
    fun `MIN_CONTENT_EXTENT_EMU plus the widest margin preset axis sum stays within MIN_PAGE_DIMENSION_EMU`() {
        val widestAxisSum = MarginPreset.entries.maxOf {
            maxOf(it.leftEMU + it.rightEMU, it.topEMU + it.bottomEMU)
        }.toLong()
        val bound = MIN_CONTENT_EXTENT_EMU + widestAxisSum

        assertWithMessage(
            "본문 하한(720,000) + 여백 프리셋 카탈로그 전수 중 가장 넓은 축별 합" +
                "($widestAxisSum) 의 합이 용지 하한(${MIN_PAGE_DIMENSION_EMU}) 을 넘어선다 — " +
                "실제=$bound"
        )
            .that(bound)
            .isAtMost(MIN_PAGE_DIMENSION_EMU)
    }

    // ===== 요구 ② (D14 교체) — 프리셋 전수 항등 · 새 하한 무접힘 (T61) =====

    /**
     * 프리셋 전수(CUSTOM 제외)의 카탈로그 치수가 새 범위 [100mm, 1,500mm] 안에 전부 들어
     * 항등을 유지한다 — 프리셋 선택이 범위 clamp 로 왜곡되지 않는다는 보증이다(A5
     * 5,328,000 ~ LEGAL 12,801,600 전건).
     */
    @Test
    fun `clampPageDimensionEmu is identity for every non-CUSTOM PageSizePreset catalog dimension`() {
        PageSizePreset.entries.filter { it != PageSizePreset.CUSTOM }.forEach { preset ->
            assertWithMessage(
                "${preset.name} widthEMU(${preset.widthEMU}) 이 새 범위 clamp 로 왜곡됐다"
            )
                .that(clampPageDimensionEmu(preset.widthEMU.toLong()))
                .isEqualTo(preset.widthEMU.toLong())
            assertWithMessage(
                "${preset.name} heightEMU(${preset.heightEMU}) 이 새 범위 clamp 로 왜곡됐다"
            )
                .that(clampPageDimensionEmu(preset.heightEMU.toLong()))
                .isEqualTo(preset.heightEMU.toLong())
        }
    }

    /**
     * 새 하한(3,600,000 — 리터럴, 아직 개정되지 않은 `MIN_PAGE_DIMENSION_EMU` 심볼과는
     * 무관) 정사각 용지에 여백 프리셋 NORMAL·NARROW·WIDE 를 적용해도 `withContentFloor`
     * 가 접지 않는다 — I-P2(2,880,000 < 3,600,000)를 만족해 생성 가능하고, 그 값이 "본문
     * 하한 + 가장 넓은 프리셋 축별 합" 과 등호로 성립하도록 설계됐기 때문이다(위 부등식
     * 테스트). 범위 상수를 전혀 참조하지 않으므로 pre-fix 에도 GREEN 이다(K-4′).
     */
    @Test
    fun `NORMAL NARROW WIDE margin presets fit uncapped on a new-lower-bound square page`() {
        val pageSize = PageSize(widthEmu = 3_600_000L, heightEmu = 3_600_000L)

        listOf(MarginPreset.NORMAL, MarginPreset.NARROW, MarginPreset.WIDE).forEach { preset ->
            val margins = PageMargins(
                left = preset.leftEMU.toLong(),
                top = preset.topEMU.toLong(),
                right = preset.rightEMU.toLong(),
                bottom = preset.bottomEMU.toLong()
            )
            val settings = PageSettings(pageSize = pageSize, margins = margins)

            assertWithMessage(
                "${preset.name} 여백이 새 하한(3,600,000) 정사각 용지에서 withContentFloor " +
                    "로 절사됐다 — 실제=${settings.withContentFloor().margins}"
            )
                .that(settings.withContentFloor().margins)
                .isEqualTo(margins)
        }
    }
}
