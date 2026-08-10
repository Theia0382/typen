package com.starpiece.docunote.presentation.compose.toolbar

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import org.junit.Test

/**
 * D3 clamp 방어 회귀 가드 — T5. `clampSingleMarginEmu`/`clampMarginsToPageSize` 경계값과
 * `applyPagePreset`/`applyMarginPreset` 결선을 순수 도메인 타입만으로 직접 단언한다
 * (Robolectric 불요 — plain JUnit4).
 *
 * 오라클은 독립 리터럴이다(forward 산식 재유도 금지). A5 폭(5,328,000 EMU = 148mm)과
 * 100mm(3,600,000 EMU) 조합은 clamp 상한 산식과 무관하게 손으로 계산한 값이다:
 * `5,328,000 - 3,600,000 - 1 = 1,727,999`.
 *
 * 두 경계는 별도 케이스로 고정한다 — **strict-less**(합이 치수와 같은 조합도 위반)와
 * **totality**(계약 밖 인자에서 방어층이 스스로 예외를 던지지 않음). 둘 다 다른 케이스가
 * 전부 통과한 채로 회귀할 수 있는 지점이다.
 *
 * 본 파일이 보는 것은 **함수 내부**다 — `applyPagePreset`/`applyMarginPreset` 을 실제로
 * 호출하는 **UI 호출부** 의 결선은 `LayoutTabPresetDropdownTest` 의 G5-a/G5-b 가 메뉴 항목
 * 실클릭으로 따로 고정한다(호출부를 인라인 `copy` 로 되돌리는 회귀는 여기서 검출되지 않는다).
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

    // ===== ② clampMarginsToPageSize =====

    @Test
    fun `clampMarginsToPageSize treats sum equal to dimension as a violation (strict less)`() {
        // I-P2 는 strict less 다 — 합이 치수와 '같은' 조합도 위반이다. 이 경계를 재는
        // 오라클이 없으면 `>=` 를 `>` 로 바꾸는 회귀가 다른 케이스를 전부 통과한 채 살아남고,
        // 결과 PageSettings 가 init 에서 I-P2 throw 한다.
        // 겸해서 **세로 축** cap 값을 독립 리터럴로 고정한다((5,400,000-1)/2 = 2,699,999).
        val margins = PageMargins(left = 100_000L, top = 2_700_000L, right = 200_000L, bottom = 2_700_000L)
        val pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 5_400_000L)

        val result = clampMarginsToPageSize(margins, pageSize)

        assertWithMessage(
            "세로 축 합(5,400,000)이 높이와 '같은' 경계는 위반으로 취급해 " +
                "(5,400,000-1)/2=2,699,999 로 cap 되어야 한다(strict less) — 실제=$result"
        )
            .that(result)
            .isEqualTo(
                PageMargins(left = 100_000L, top = 2_699_999L, right = 200_000L, bottom = 2_699_999L)
            )
    }

    @Test
    fun `clampMarginsToPageSize caps only the violating axis to (dimension-1)div2`() {
        // 폭 축만 위반 (A5 148mm=5,328,000 미만이어야 하는데 5,400,000) — 높이 축은 위반 없음.
        val margins = PageMargins(left = 2_700_000L, top = 2_700_000L, right = 2_700_000L, bottom = 2_700_000L)
        val pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L)

        val result = clampMarginsToPageSize(margins, pageSize)

        assertWithMessage("위반 축(폭)은 (5,328,000-1)/2=2,663,999 로 cap 되어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(
                PageMargins(left = 2_663_999L, top = 2_700_000L, right = 2_663_999L, bottom = 2_700_000L)
            )
    }

    @Test
    fun `clampMarginsToPageSize non-violating axis is untouched identity`() {
        // 두 축 모두 명백히 비위반인 픽스처다 — 세로 합 5,400,000 < 7,560,000.
        // (세로 합이 높이와 같아지는 경계는 위 strict-less 케이스가 따로 잰다.)
        val margins = PageMargins(left = 100_000L, top = 2_700_000L, right = 200_000L, bottom = 2_700_000L)
        val pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L)

        val result = clampMarginsToPageSize(margins, pageSize)

        assertWithMessage(
            "비위반 폭 축(left=100,000/right=200,000, 합 300,000 < 5,328,000)은 그대로 " +
                "항등이어야 한다 — 실제=$result"
        )
            .that(result.left)
            .isEqualTo(100_000L)
        assertThat(result.right).isEqualTo(200_000L)
        assertWithMessage("비위반 세로 축도 항등이어야 한다 — 실제=$result")
            .that(result.top to result.bottom)
            .isEqualTo(2_700_000L to 2_700_000L)
    }

    @Test
    fun `clampMarginsToPageSize full identity when both axes are non-violating`() {
        val margins = PageMargins(left = 1_440_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L)
        val pageSize = PageSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L)

        val result = clampMarginsToPageSize(margins, pageSize)

        assertWithMessage("A4 + 40mm 사방(기존 유효 조합)은 완전 항등이어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(margins)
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
}
