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

    // ===== ① clampSingleMarginEmu =====

    @Test
    fun `clampSingleMarginEmu boundary literal A5 width 100mm opposite clamps to 1727999`() {
        val result = clampSingleMarginEmu(
            valueEmu = 3_600_000L,
            oppositeEmu = 3_600_000L,
            pageDimensionEmu = 5_328_000L
        )

        assertWithMessage(
            "A5 폭(5,328,000)에서 반대면 100mm(3,600,000)일 때 상한은 " +
                "5,328,000-3,600,000-1=1,727,999 이어야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(1_727_999L)
    }

    @Test
    fun `clampSingleMarginEmu value just below boundary is identity`() {
        val result = clampSingleMarginEmu(
            valueEmu = 1_727_998L,
            oppositeEmu = 3_600_000L,
            pageDimensionEmu = 5_328_000L
        )

        assertWithMessage(
            "상한(1,727,999) 바로 아래 값은 clamp 되지 않고 항등이어야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(1_727_998L)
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
    fun `clampSingleMarginEmu large value clamps to MAX_MARGIN_EMU literal 100mm when page dimension is generous`() {
        // pageDimensionEmu 가 충분히 커서 상한이 min(MAX_MARGIN_EMU, dimension-opposite-1) 중
        // MAX_MARGIN_EMU(=100mm=3,600,000 EMU) 쪽에서 결정되는 경우.
        val result = clampSingleMarginEmu(
            valueEmu = 10_000_000L,
            oppositeEmu = 0L,
            pageDimensionEmu = 20_000_000L
        )

        assertWithMessage(
            "용지가 충분히 넓으면 상한은 mm 입력 상한(100mm=3,600,000 EMU) 이어야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(3_600_000L)
    }

    @Test
    fun `clampSingleMarginEmu saturated re-input converges to same bound regardless of overflowing input value`() {
        // R9 — 이미 상한(1,727,999)에 포화한 면에 다른 초과 입력을 다시 넣어도 같은 상한으로
        // 수렴한다(입력값 자체가 아니라 상한이 결과를 결정한다).
        val result = clampSingleMarginEmu(
            valueEmu = 5_000_000L,
            oppositeEmu = 3_600_000L,
            pageDimensionEmu = 5_328_000L
        )

        assertWithMessage(
            "초과 입력값(5,000,000)이 이전 초과 입력(3,600,000)과 달라도 같은 상한 " +
                "1,727,999 로 수렴해야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(1_727_999L)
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

    // ===== T33 — clampPageDimensionEmu / parseMmToEmu 직접 호출 (P27·P29·P35) =====

    @Test
    fun `clampPageDimensionEmu just below lower bound clamps up to MIN_PAGE_DIMENSION_EMU literal 36000`() {
        val result = clampPageDimensionEmu(35_999L)

        assertWithMessage("하한(36,000) 바로 아래 값은 하한으로 clamp 되어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(36_000L)
    }

    @Test
    fun `clampPageDimensionEmu lower bound literal is identity`() {
        assertThat(clampPageDimensionEmu(36_000L)).isEqualTo(36_000L)
    }

    @Test
    fun `clampPageDimensionEmu upper bound literal is identity`() {
        assertThat(clampPageDimensionEmu(99_972_000L)).isEqualTo(99_972_000L)
    }

    @Test
    fun `clampPageDimensionEmu just above upper bound clamps down to MAX_PAGE_DIMENSION_EMU literal 99972000`() {
        val result = clampPageDimensionEmu(99_972_001L)

        assertWithMessage("상한(99,972,000) 바로 위 값은 상한으로 clamp 되어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(99_972_000L)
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
     * P29 — 유도 관계 3부등식. 독립 리터럴 pin 만으로는 하드코딩 구현도 GREEN 이므로, 새
     * 리터럴 없이 SSoT([CoordinateSystem.EMU_PER_PT]·[CoordinateValidator.MAX_EMU_COORDINATE])
     * 대비 관계만 단언해 "새 리터럴 0" 유도 요건을 순변환 재유도 없이 검증한다.
     */
    @Test
    fun `MIN_PAGE_DIMENSION_EMU and MAX_PAGE_DIMENSION_EMU satisfy their derivation relations against SSoT constants`() {
        assertWithMessage(
            "MIN_PAGE_DIMENSION_EMU(${MIN_PAGE_DIMENSION_EMU})가 EMU_PER_PT" +
                "(${CoordinateSystem.EMU_PER_PT}) 이상이어야 한다(PDF 1pt 하한 이상으로 올림)"
        )
            .that(MIN_PAGE_DIMENSION_EMU)
            .isAtLeast(CoordinateSystem.EMU_PER_PT.toLong())

        assertWithMessage(
            "MAX_PAGE_DIMENSION_EMU(${MAX_PAGE_DIMENSION_EMU})가 MAX_EMU_COORDINATE" +
                "(${CoordinateValidator.MAX_EMU_COORDINATE}) 이하여야 한다(좌표계 상한을 넘지 않음)"
        )
            .that(MAX_PAGE_DIMENSION_EMU)
            .isAtMost(CoordinateValidator.MAX_EMU_COORDINATE)

        assertWithMessage(
            "MAX_PAGE_DIMENSION_EMU + EMU_PER_MM 가 MAX_EMU_COORDINATE 를 초과해야 한다" +
                "(정수 mm 내림의 최대성 — 1mm 를 더 올리면 상한을 넘는다)"
        )
            .that(MAX_PAGE_DIMENSION_EMU + CoordinateSystem.EMU_PER_MM.toLong())
            .isGreaterThan(CoordinateValidator.MAX_EMU_COORDINATE)
    }
}
