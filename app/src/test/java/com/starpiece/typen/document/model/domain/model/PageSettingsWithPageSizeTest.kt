package com.starpiece.typen.document.model.domain.model

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 실효 치수 모델 단위 테스트(T1~T4) — [PageSize.isWide]/[PageSize.transposed]·
 * [PageMargins.clampedTo]·[PageSettings.withPageSize]·[PageSettings] 2-필드 생성자.
 *
 * 오라클은 전부 수기 산출 독립 리터럴이다(forward 산식 재유도 금지).
 *
 * # T2 이전 이력
 *
 * [PageMargins.clampedTo] 의 직접 호출 케이스(구 `clampMarginsToPageSize`)는
 * `LayoutTabMarginClampTest` 에서 본 파일로 이전했다 — 그 산식이 domain 으로 옮겨왔기
 * 때문이다. `clampSingleMarginEmu`/`applyPagePreset`/`applyMarginPreset` 케이스는
 * `LayoutTabMarginClampTest` 에 그대로 남는다(검출 대상이 다르다 — G5-a/G5-b 결선 가드와
 * 중복이 아니다).
 */
class PageSettingsWithPageSizeTest {

    // ===== T1 — PageSize.isWide / transposed =====

    @Test
    fun `isWide is true when width exceeds height`() {
        assertThat(PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)).isWide).isTrue()
    }

    @Test
    fun `isWide is false for A4 portrait`() {
        assertThat(PageSize.A4.isWide).isFalse()
    }

    @Test
    fun `isWide is false for square page`() {
        assertThat(PageSize(widthEmu = Emu(8_000_000L), heightEmu = Emu(8_000_000L)).isWide).isFalse()
    }

    @Test
    fun `transposed swaps width and height for A4`() {
        assertThat(PageSize.A4.transposed())
            .isEqualTo(PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)))
    }

    @Test
    fun `transposed is identity for square page`() {
        val square = PageSize(widthEmu = Emu(8_000_000L), heightEmu = Emu(8_000_000L))

        assertThat(square.transposed()).isEqualTo(square)
    }

    // ===== T2 — PageMargins.clampedTo (← LayoutTabMarginClampTest ② 케이스 이전) =====

    @Test
    fun `clampedTo treats sum equal to dimension as a violation (strict less)`() {
        // I-P2 는 strict less 다 — 합이 치수와 '같은' 조합도 위반이다. 이 경계를 재는
        // 오라클이 없으면 `>=` 를 `>` 로 바꾸는 회귀가 다른 케이스를 전부 통과한 채 살아남고,
        // 결과 PageSettings 가 init 에서 I-P2 throw 한다.
        // 겸해서 **세로 축** cap 값을 독립 리터럴로 고정한다((5,400,000-1)/2 = 2,699,999).
        val margins = PageMargins(left = Emu(100_000L), top = Emu(2_700_000L), right = Emu(200_000L), bottom = Emu(2_700_000L))
        val pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(5_400_000L))

        val result = margins.clampedTo(pageSize)

        assertWithMessage(
            "세로 축 합(5,400,000)이 높이와 '같은' 경계는 위반으로 취급해 " +
                "(5,400,000-1)/2=2,699,999 로 cap 되어야 한다(strict less) — 실제=$result"
        )
            .that(result)
            .isEqualTo(
                PageMargins(left = Emu(100_000L), top = Emu(2_699_999L), right = Emu(200_000L), bottom = Emu(2_699_999L))
            )
    }

    @Test
    fun `clampedTo caps only the violating axis to (dimension-1)div2`() {
        // 폭 축만 위반 (A5 148mm=5,328,000 미만이어야 하는데 5,400,000) — 높이 축은 위반 없음.
        val margins = PageMargins(left = Emu(2_700_000L), top = Emu(2_700_000L), right = Emu(2_700_000L), bottom = Emu(2_700_000L))
        val pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L))

        val result = margins.clampedTo(pageSize)

        assertWithMessage("위반 축(폭)은 (5,328,000-1)/2=2,663,999 로 cap 되어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(
                PageMargins(left = Emu(2_663_999L), top = Emu(2_700_000L), right = Emu(2_663_999L), bottom = Emu(2_700_000L))
            )
    }

    @Test
    fun `clampedTo non-violating axis is untouched identity`() {
        // 두 축 모두 명백히 비위반인 픽스처다 — 세로 합 5,400,000 < 7,560,000.
        // (세로 합이 높이와 같아지는 경계는 위 strict-less 케이스가 따로 잰다.)
        val margins = PageMargins(left = Emu(100_000L), top = Emu(2_700_000L), right = Emu(200_000L), bottom = Emu(2_700_000L))
        val pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L))

        val result = margins.clampedTo(pageSize)

        assertWithMessage(
            "비위반 폭 축(left=100,000/right=200,000, 합 300,000 < 5,328,000)은 그대로 " +
                "항등이어야 한다 — 실제=$result"
        )
            .that(result.left.value)
            .isEqualTo(100_000L)
        assertThat(result.right.value).isEqualTo(200_000L)
        assertWithMessage("비위반 세로 축도 항등이어야 한다 — 실제=$result")
            .that(result.top.value to result.bottom.value)
            .isEqualTo(2_700_000L to 2_700_000L)
    }

    @Test
    fun `clampedTo full identity when both axes are non-violating`() {
        val margins = PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        val pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L))

        val result = margins.clampedTo(pageSize)

        assertWithMessage("A4 + 40mm 사방(기존 유효 조합)은 완전 항등이어야 한다 — 실제=$result")
            .that(result)
            .isEqualTo(margins)
    }

    // ===== T15 (Stage 23 동반) — clampedTo(pageSize, minContentEmu) 2-인자 =====

    @Test
    fun `clampedTo with explicit minContentEmu 720000 caps A5 width margins to 2304000`() {
        val margins = PageMargins(left = Emu(2_700_000L), top = Emu(2_700_000L), right = Emu(2_700_000L), bottom = Emu(2_700_000L))

        val result = margins.clampedTo(PageSize.A5, minContentEmu = Emu(720_000L))

        assertWithMessage(
            "A5 폭 축에 본문 하한 720,000 을 적용하면 (5,328,000-720,000)/2=2,304,000 으로 " +
                "cap 되어야 한다 — 실제=$result"
        )
            .that(result)
            .isEqualTo(PageMargins(left = Emu(2_304_000L), top = Emu(2_700_000L), right = Emu(2_304_000L), bottom = Emu(2_700_000L)))
    }

    @Test
    fun `clampedTo boundary pair sum equal to dimension minus minContentEmu is an asymmetric identity`() {
        // 경계 판별 쌍 — 좌우가 다른 값이라 `>` 를 `>=` 로 오기하면 대칭 접힘(1,440,000/1,440,000)
        // 으로 이동한다(P58 min-intervention 위반의 직접 관측).
        val pageSize = PageSize(widthEmu = Emu(3_600_000L), heightEmu = Emu(10_692_000L))
        val margins = PageMargins(left = Emu(2_000_000L), top = Emu(1_440_000L), right = Emu(880_000L), bottom = Emu(1_440_000L))

        val result = margins.clampedTo(pageSize, minContentEmu = Emu(720_000L))

        assertWithMessage(
            "합(2,880,000)이 정확히 dim-C(3,600,000-720,000=2,880,000)와 같으면 위반이 아니라 " +
                "손대지 않은 비대칭 값 그대로여야 한다 — 실제=$result"
        )
            .that(result.left.value to result.right.value)
            .isEqualTo(2_000_000L to 880_000L)
    }

    @Test
    fun `clampedTo boundary pair plus one folds both sides symmetrically`() {
        val pageSize = PageSize(widthEmu = Emu(3_600_000L), heightEmu = Emu(10_692_000L))
        val margins = PageMargins(left = Emu(2_000_000L), top = Emu(1_440_000L), right = Emu(880_001L), bottom = Emu(1_440_000L))

        val result = margins.clampedTo(pageSize, minContentEmu = Emu(720_000L))

        assertWithMessage(
            "합(2,880,001)이 dim-C 를 1 넘으면 양면 모두 (3,600,000-720,000)/2=1,440,000 으로 " +
                "접혀야 한다 — 실제=$result"
        )
            .that(result.left.value to result.right.value)
            .isEqualTo(1_440_000L to 1_440_000L)
    }

    @Test
    fun `clampedTo default minContentEmu is equivalent to an explicit 1L for a violating axis`() {
        val pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L))
        val margins = PageMargins(left = Emu(2_700_000L), top = Emu(2_700_000L), right = Emu(2_700_000L), bottom = Emu(2_700_000L))

        assertWithMessage("기본값 호출과 명시적 minContentEmu=1L 호출은 동치여야 한다(접기가 실제로 일어나는 케이스)")
            .that(margins.clampedTo(pageSize))
            .isEqualTo(margins.clampedTo(pageSize, minContentEmu = Emu(1L)))
    }

    @Test
    fun `clampedTo rejects a minContentEmu below the I-P2 floor of one`() {
        val pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L))

        assertThrows(IllegalArgumentException::class.java) {
            PageMargins.DEFAULT_40MM.clampedTo(pageSize, minContentEmu = Emu(0L))
        }
    }

    @Test
    fun `clampedTo default C equal one strict-less boundary is an asymmetric identity`() {
        val pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(20_000_000L))
        val margins = PageMargins(left = Emu(3_000_000L), top = Emu(100_000L), right = Emu(2_327_999L), bottom = Emu(100_000L))

        val result = margins.clampedTo(pageSize)

        assertWithMessage(
            "합(5,327,999)이 정확히 폭-1(C=1 기본값)과 같은 비대칭 조합은 항등이어야 한다 — " +
                "실제=$result"
        )
            .that(result.left.value to result.right.value)
            .isEqualTo(3_000_000L to 2_327_999L)
    }

    // ===== T3 — PageSettings.withPageSize =====

    @Test
    fun `withPageSize transposes A5 and clamps 100mm margins to 2663999`() {
        val original = PageSettings(
            pageSize = PageSize.A5,
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(3_600_000L), right = Emu(1_440_000L), bottom = Emu(3_600_000L))
        )

        val result = original.withPageSize(PageSize.A5.transposed())

        assertWithMessage("withPageSize 는 새 pageSize 를 그대로 채택해야 한다 — 실제=${result.pageSize}")
            .that(result.pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)))
        assertWithMessage(
            "전치 후 높이(5,328,000)에서 상하 100mm(3,600,000+3,600,000) 는 위반해 " +
                "(5,328,000-1)/2=2,663,999 로 cap 되어야 한다 — 실제=${result.margins}"
        )
            .that(result.margins)
            .isEqualTo(
                PageMargins(left = Emu(1_440_000L), top = Emu(2_663_999L), right = Emu(1_440_000L), bottom = Emu(2_663_999L))
            )
    }

    @Test
    fun `withPageSize keeps margins identical when no violation occurs`() {
        val original = PageSettings.DEFAULT

        val result = original.withPageSize(PageSize.A4.transposed())

        assertThat(result.pageSize).isEqualTo(PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)))
        assertThat(result.margins).isEqualTo(PageMargins.DEFAULT_40MM)
    }

    @Test
    fun `withPageSize never produces an I-P2 violating instance`() {
        val original = PageSettings(
            pageSize = PageSize.A5,
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(3_600_000L), right = Emu(1_440_000L), bottom = Emu(3_600_000L))
        )

        // init 이 throw 하지 않고 정상 반환되는 것 자체가 증거다(생성자가 검증을 강제한다).
        val result = original.withPageSize(PageSize.A5.transposed())

        assertThat((result.margins.top + result.margins.bottom).value).isLessThan(result.pageSize.heightEmu.value)
        assertThat((result.margins.left + result.margins.right).value).isLessThan(result.pageSize.widthEmu.value)
    }

    // ===== T4 — PageSettings 2-필드 생성자 / DEFAULT =====

    @Test
    fun `PageSettings has exactly pageSize and margins fields`() {
        val settings = PageSettings(pageSize = PageSize.A5, margins = PageMargins.DEFAULT_40MM)

        assertThat(settings.pageSize).isEqualTo(PageSize.A5)
        assertThat(settings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
    }

    @Test
    fun `DEFAULT equals PageSettings A4 DEFAULT_40MM`() {
        assertThat(PageSettings.DEFAULT).isEqualTo(
            PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM)
        )
    }
}
