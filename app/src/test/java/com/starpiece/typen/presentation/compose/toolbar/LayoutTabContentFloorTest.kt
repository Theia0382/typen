package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.MarginPreset
import com.starpiece.typen.document.PageSizePreset
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [withContentFloor] 직접 호출(T15 UI legs)과, [LayoutTab] 의 6 발행 지점 전건이 그
 * 정규화를 지난다는 단일 명제(T19, D16)를 함께 고정한다.
 *
 * # T15 — withContentFloor() 직접 호출
 *
 * `PageSettings.withContentFloor()` 를 [PageMargins.clampedTo] 를 거치지 않고 직접 호출해
 * 대표 치수별 cap 리터럴(Planning-02 §2.3 원장)을 고정한다.
 *
 * # T19 — 총괄 명제
 *
 * "[LayoutTab] 이 발행하는 모든 [PageSettings] 는 양축 본문이 `min(720,000, 그 축 치수)`
 * 이상이다" 를 [assertContentFloorHolds] 로 매 leg 의 전 emit 에 적용하고, 각 leg 마다
 * 실측 리터럴(§2.3·§2.5 원장)로 값 자체도 고정한다. 7 개 실조작 경로(용지 프리셋·2필드·
 * 전치·여백 프리셋·단면 편집·항등 재클릭·`dim < C`)를 각각 별도 [Test] 로 나눈다 —
 * 각 leg 안에서 emit 되는 모든 [PageSettings] 가 이미 "전건" 이므로, 명제가 요구하는
 * 전수 검사는 leg 단위로 충족된다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE,
 * qualifiers = "w1280dp-h800dp-land")` — 형제 규약(`LayoutTabPresetDropdownTest`) 동형.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LayoutTabContentFloorTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun hostLayoutTab(
        seed: PageSettings,
        seedPagePreset: PageSizePreset? = null,
        seedMarginPreset: MarginPreset? = null,
        onEmitted: (PageSettings) -> Unit
    ) {
        composeRule.setContent {
            var settings by remember { mutableStateOf(seed) }
            var pagePreset by remember { mutableStateOf(seedPagePreset) }
            var marginPreset by remember { mutableStateOf(seedMarginPreset) }
            TypenTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = { newSettings ->
                        settings = newSettings
                        onEmitted(newSettings)
                    },
                    selectedPageSizePreset = pagePreset,
                    onPageSizePresetSelected = { pagePreset = it },
                    selectedMarginPreset = marginPreset,
                    onMarginPresetSelected = { marginPreset = it },
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    /** 총괄 명제 — `dim - sum >= min(720_000, dim)` 을 두 축 모두에서 검사한다. */
    private fun assertContentFloorHolds(settings: PageSettings) {
        val widthContent = (settings.pageSize.widthEmu - (settings.margins.left + settings.margins.right)).value
        val heightContent = (settings.pageSize.heightEmu - (settings.margins.top + settings.margins.bottom)).value

        assertWithMessage(
            "폭 축 본문($widthContent)이 min(720000, ${settings.pageSize.widthEmu}) 미만이다 " +
                "— 실제=$settings"
        ).that(widthContent).isAtLeast(minOf(720_000L, settings.pageSize.widthEmu.value))
        assertWithMessage(
            "높이 축 본문($heightContent)이 min(720000, ${settings.pageSize.heightEmu}) " +
                "미만이다 — 실제=$settings"
        ).that(heightContent).isAtLeast(minOf(720_000L, settings.pageSize.heightEmu.value))
    }

    // ===== T15 (Stage 23 동반) — withContentFloor() 직접 호출 =====

    @Test
    fun `withContentFloor caps a 50mm wide load-only page left right to 540000 while A4-height top bottom stays identity`() {
        // margins 는 원본 PageSettings 자체가 I-P2(sum < dim) 를 만족해야 생성 가능하다 —
        // 폭 1,800,000 에서 사방 NORMAL(1,440,000, 합 2,880,000)은 I-P2 위반이라 직접
        // 생성할 수 없다. 좌우 합(1,600,000)이 I-P2(<1,800,000)는 만족하되 본문 하한
        // 임계값(dim-C=1,080,000)은 넘는 값을 쓴다.
        val settings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(1_800_000L), heightEmu = Emu(10_692_000L)),
            margins = PageMargins(left = Emu(800_000L), top = Emu(1_440_000L), right = Emu(800_000L), bottom = Emu(1_440_000L))
        )

        val result = settings.withContentFloor()

        assertWithMessage("폭 50mm 좌우가 본문 20mm 보장 상한 540,000 으로 cap 되지 않았다 — 실제=$result")
            .that(result.margins.left.value to result.margins.right.value)
            .isEqualTo(540_000L to 540_000L)
        assertWithMessage("상하는 A4 높이 대비 이미 비위반이라 항등이어야 한다 — 실제=$result")
            .that(result.margins.top.value to result.margins.bottom.value)
            .isEqualTo(1_440_000L to 1_440_000L)
    }

    @Test
    fun `withContentFloor caps a 76mm wide page left right to 1008000`() {
        val settings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(2_736_000L), heightEmu = Emu(10_692_000L)),
            margins = PageMargins(left = Emu(1_200_000L), top = Emu(1_440_000L), right = Emu(1_200_000L), bottom = Emu(1_440_000L))
        )

        val result = settings.withContentFloor()

        assertThat(result.margins.left.value to result.margins.right.value).isEqualTo(1_008_000L to 1_008_000L)
    }

    @Test
    fun `withContentFloor caps A5 width margins to 2304000 while height stays identity`() {
        // 좌우 합(5,327,998)은 A5 폭(5,328,000) 대비 I-P2 는 만족하되 본문 하한 임계값
        // (dim-C=4,608,000)은 넘는다.
        val settings = PageSettings(
            pageSize = PageSize.A5,
            margins = PageMargins(left = Emu(2_663_999L), top = Emu(2_000_000L), right = Emu(2_663_999L), bottom = Emu(2_000_000L))
        )

        val result = settings.withContentFloor()

        assertWithMessage("A5 폭 축이 본문 20mm 보장 상한 2,304,000 으로 cap 되지 않았다 — 실제=$result")
            .that(result.margins.left.value to result.margins.right.value)
            .isEqualTo(2_304_000L to 2_304_000L)
        assertWithMessage("A5 높이 축은 비위반이라 항등이어야 한다 — 실제=$result")
            .that(result.margins.top.value to result.margins.bottom.value)
            .isEqualTo(2_000_000L to 2_000_000L)
    }

    @Test
    fun `withContentFloor is identity for the A4 NORMAL default`() {
        assertThat(PageSettings.DEFAULT.withContentFloor()).isEqualTo(PageSettings.DEFAULT)
    }

    @Test
    fun `withContentFloor converges a 10mm wide page margins to zero`() {
        val settings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(360_000L), heightEmu = Emu(10_692_000L)),
            margins = PageMargins(left = Emu(100_000L), top = Emu(1_440_000L), right = Emu(100_000L), bottom = Emu(1_440_000L))
        )

        val result = settings.withContentFloor()

        assertWithMessage("치수(360,000)가 본문 하한 미만이면 좌우가 0 으로 수렴해야 한다 — 실제=$result")
            .that(result.margins.left.value to result.margins.right.value)
            .isEqualTo(0L to 0L)
    }

    // ===== T19 (Stage 23 동반) — LayoutTab 6 발행 지점의 단일 명제 =====

    @Test
    fun `T19 page size preset A4 to A5 publishes within the content floor`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize.A4,
            margins = PageMargins(left = Emu(2_700_000L), top = Emu(2_700_000L), right = Emu(2_700_000L), bottom = Emu(2_700_000L))
        )
        hostLayoutTab(seed) { emitted += it }

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A5").performClick()
        composeRule.waitForIdle()

        assertThat(emitted).isNotEmpty()
        emitted.forEach { assertContentFloorHolds(it) }
        assertWithMessage("A5 전환 후 최종 margins 가 2,304,000/2,700,000 리터럴과 다르다 — 실제=${emitted.last()}")
            .that(emitted.last().margins)
            .isEqualTo(PageMargins(left = Emu(2_304_000L), top = Emu(2_700_000L), right = Emu(2_304_000L), bottom = Emu(2_700_000L)))
    }

    @Test
    fun `T19 two field width 50 clamps to the 100mm floor without folding NORMAL margins`() {
        // 입력 50mm 는 MIN_PAGE_DIMENSION_EMU(100mm) 미만이라 UI clamp 로 100mm 로 올라간다.
        // NORMAL 기본 여백 합(2,880,000)이 100mm(3,600,000) 미만이라 더 이상 접히지 않는다 —
        // 이 무접힘이 하한값(100mm) 자체가 지키는 불변식이다(MIN_PAGE_DIMENSION_EMU KDoc).
        val emitted = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPagePreset = PageSizePreset.CUSTOM) { emitted += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("50")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertThat(emitted).isNotEmpty()
        emitted.forEach { assertContentFloorHolds(it) }
        assertWithMessage(
            "폭 \"50\" commit 후 pageSize 가 100mm 하한(3,600,000)으로 clamp 되지 않았다 — " +
                "실제=${emitted.last().pageSize}"
        )
            .that(emitted.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(3_600_000L), heightEmu = Emu(10_692_000L)))
        assertThat(emitted.last().margins)
            .isEqualTo(PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L)))
    }

    @Test
    fun `T19 orientation toggle on tall A5 with 90mm top bottom publishes within the content floor`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize.A5,
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(3_240_000L), right = Emu(1_440_000L), bottom = Emu(3_240_000L))
        )
        hostLayoutTab(seed) { emitted += it }

        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE)
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertThat(emitted).isNotEmpty()
        emitted.forEach { assertContentFloorHolds(it) }
        assertWithMessage("전치 후 상하가 본문 20mm 보장 상한 2,304,000 으로 cap 되지 않았다 — 실제=${emitted.last()}")
            .that(emitted.last())
            .isEqualTo(
                PageSettings(
                    pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)),
                    margins = PageMargins(left = Emu(1_440_000L), top = Emu(2_304_000L), right = Emu(1_440_000L), bottom = Emu(2_304_000L))
                )
            )
    }

    @Test
    fun `T19 margin preset NORMAL on a 50mm wide load-only page publishes within the content floor`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(1_800_000L), heightEmu = Emu(10_692_000L)),
            margins = PageMargins(left = Emu(0L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L))
        )
        hostLayoutTab(seed) { emitted += it }

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "NORMAL").performClick()
        composeRule.waitForIdle()

        assertThat(emitted).isNotEmpty()
        emitted.forEach { assertContentFloorHolds(it) }
        assertThat(emitted.last().margins)
            .isEqualTo(PageMargins(left = Emu(540_000L), top = Emu(1_440_000L), right = Emu(540_000L), bottom = Emu(1_440_000L)))
    }

    @Test
    fun `T19 single field edit on a legacy out-of-range document publishes within the content floor`() {
        val emitted = mutableListOf<PageSettings>()
        val x6legacy = PageSettings(
            pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)),
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(2_663_999L), right = Emu(1_440_000L), bottom = Emu(2_663_999L))
        )
        hostLayoutTab(x6legacy, seedMarginPreset = MarginPreset.CUSTOM) { emitted += it }

        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("50")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertThat(emitted).isNotEmpty()
        emitted.forEach { assertContentFloorHolds(it) }
        assertWithMessage(
            "x6legacy 좌측 50mm 편집 후 최종 margins 가 R48 관측 리터럴과 다르다 — 실제=${emitted.last().margins}"
        )
            .that(emitted.last().margins)
            .isEqualTo(PageMargins(left = Emu(1_800_000L), top = Emu(2_304_000L), right = Emu(1_440_000L), bottom = Emu(2_304_000L)))
    }

    @Test
    fun `T19 reclicking the already-selected wide segment on a legacy document still folds margins`() {
        val emitted = mutableListOf<PageSettings>()
        val x6legacy = PageSettings(
            pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)),
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(2_663_999L), right = Emu(1_440_000L), bottom = Emu(2_663_999L))
        )
        hostLayoutTab(x6legacy) { emitted += it }

        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE)
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertThat(emitted).hasSize(1)
        assertContentFloorHolds(emitted.single())
        assertWithMessage(
            "이미 선택된 세그먼트 재클릭이 치수를 바꾸면 안 된다 — 실제=${emitted.single().pageSize}"
        ).that(emitted.single().pageSize).isEqualTo(x6legacy.pageSize)
        assertWithMessage(
            "재클릭도 발행 정규화를 지나 상하가 2,304,000 으로 접혀야 한다(§2.2 ④ 처분) — 실제=" +
                "${emitted.single().margins}"
        ).that(emitted.single().margins)
            .isEqualTo(PageMargins(left = Emu(1_440_000L), top = Emu(2_304_000L), right = Emu(1_440_000L), bottom = Emu(2_304_000L)))
    }

    @Test
    fun `T19 dim below content floor edit converges margin to zero and leaves the dimension unchanged`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(360_000L), heightEmu = Emu(10_692_000L)),
            margins = PageMargins(left = Emu(0L), top = Emu(1_440_000L), right = Emu(0L), bottom = Emu(1_440_000L))
        )
        hostLayoutTab(seed, seedMarginPreset = MarginPreset.CUSTOM) { emitted += it }

        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("3")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertThat(emitted).isNotEmpty()
        emitted.forEach { assertContentFloorHolds(it) }
        val last = emitted.last()
        assertWithMessage("dim<C 축 편집 후 치수가 바뀌면 안 된다 — 실제=${last.pageSize}")
            .that(last.pageSize.widthEmu.value).isEqualTo(360_000L)
        assertWithMessage("dim<C 축 편집 후 좌측이 0 으로 수렴해야 한다 — 실제=${last.margins.left}")
            .that(last.margins.left.value).isEqualTo(0L)
    }
}
