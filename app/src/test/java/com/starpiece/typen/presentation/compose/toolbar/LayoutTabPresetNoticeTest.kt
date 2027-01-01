package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * [LayoutTab] 표시 축 신설 심볼(치수 부제 · 프리셋 적용값 사전 고지)의 직접 호출
 * 오라클 — T56([PageSizePreset.dimensionLabel])·T57([PageSettings.pagePresetMarginPreview]·
 * [PageSettings.marginPresetPreview]·[presetClampNotice]·예고=발행 결선).
 *
 * `LayoutTabDisplayBudgetGuardTest`(항목 축 hmtx 예산)는 이 파일이 검증하는 산출과 무관하게
 * 독립 리터럴로 예산만 잰다(R60 — 예산 가드는 프로덕션 심볼을 재호출하지 않는다) — 그
 * 리터럴이 실제로 [PageSizePreset.displayName]·[PageSizePreset.dimensionLabel] 산출과
 * 일치하는지는 본 파일 T56 이 진다(editor Spec §26.4·§26.8).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LayoutTabPresetNoticeTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    // ===== T56 — dimensionLabel() =====

    @Test
    fun `T56 dimensionLabel 이 카탈로그 치수를 반올림 정수 mm 문자열로 낸다`() {
        assertWithMessage("A4 치수 부제")
            .that(PageSizePreset.A4.dimensionLabel()).isEqualTo("210 x 297 mm")
        assertWithMessage("A5 치수 부제")
            .that(PageSizePreset.A5.dimensionLabel()).isEqualTo("148 x 210 mm")
        assertWithMessage("B5 치수 부제")
            .that(PageSizePreset.B5.dimensionLabel()).isEqualTo("176 x 250 mm")
        assertWithMessage("LETTER 치수 부제 — 215.9mm 반올림")
            .that(PageSizePreset.LETTER.dimensionLabel()).isEqualTo("216 x 279 mm")
        assertWithMessage("LEGAL 치수 부제 — 355.6mm 반올림")
            .that(PageSizePreset.LEGAL.dimensionLabel()).isEqualTo("216 x 356 mm")
    }

    /**
     * `LayoutTabDisplayBudgetGuardTest` 의 항목 축 예산 가드가 쓰는 문자열 리터럴
     * (`ITEM_SHORT_NAMES`·`ITEM_DIMENSION_SUBTITLES`)이 실제 프로덕션 산출과 일치함을
     * 고정한다 — 두 파일은 서로 독립 리터럴을 쥐므로, 이 leg 없이는 한쪽만 갱신돼도 아무
     * 테스트도 RED 가 되지 않는다.
     */
    @Test
    fun `T56 단축 displayName 6종과 dimensionLabel 5종이 예산 가드 리터럴과 일치한다`() {
        assertWithMessage("단축 displayName 6종")
            .that(PageSizePreset.entries.map { it.displayName })
            .isEqualTo(listOf("A4", "A5", "B5", "Letter", "Legal", "사용자 정의"))

        assertWithMessage("CUSTOM 제외 dimensionLabel 5종")
            .that(PageSizePreset.entries.filter { it != PageSizePreset.CUSTOM }.map { it.dimensionLabel() })
            .isEqualTo(
                listOf("210 x 297 mm", "148 x 210 mm", "176 x 250 mm", "216 x 279 mm", "216 x 356 mm")
            )
    }

    // ===== T57(1) — pagePresetMarginPreview =====

    @Test
    fun `T57 pagePresetMarginPreview 이 300mm 정사각+4면100mm host 에서 A4는 폭 축만, A5는 두 축을 접는다`() {
        val host = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_800_000L), heightEmu = Emu(10_800_000L)),
            margins = PageMargins(left = Emu(3_600_000L), top = Emu(3_600_000L), right = Emu(3_600_000L), bottom = Emu(3_600_000L))
        )

        val a4 = host.pagePresetMarginPreview(PageSizePreset.A4)
        assertWithMessage("A4 적용 예고 — 폭 축만 좌우 95mm(3,420,000) 로 접힌다")
            .that(a4)
            .isEqualTo(PageMargins(left = Emu(3_420_000L), top = Emu(3_600_000L), right = Emu(3_420_000L), bottom = Emu(3_600_000L)))

        val a5 = host.pagePresetMarginPreview(PageSizePreset.A5)
        assertWithMessage("A5 적용 예고 — 두 축 모두(좌우 64mm·상하 95mm) 로 접힌다")
            .that(a5)
            .isEqualTo(PageMargins(left = Emu(2_304_000L), top = Emu(3_420_000L), right = Emu(2_304_000L), bottom = Emu(3_420_000L)))
    }

    @Test
    fun `T57 pagePresetMarginPreview 이 기본 A4+NORMAL host 에서는 6종 전부 null 이다`() {
        val default = PageSettings()
        PageSizePreset.entries.forEach { preset ->
            assertWithMessage("기본 A4+NORMAL host 에서 ${preset.name} 적용 예고는 null 이어야 한다")
                .that(default.pagePresetMarginPreview(preset)).isNull()
        }
    }

    // ===== T57(2) — marginPresetPreview =====

    @Test
    fun `T57 marginPresetPreview 이 80mm 정사각+여백0 host 에서 NORMAL 은 접히고 NARROW 는 무접힘이다`() {
        val host = PageSettings(
            pageSize = PageSize(widthEmu = Emu(2_880_000L), heightEmu = Emu(2_880_000L)),
            margins = PageMargins(left = Emu(0L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L))
        )

        val normal = host.marginPresetPreview(MarginPreset.NORMAL)
        assertWithMessage("NORMAL 적용 예고 — 두 축 모두 30mm(1,080,000) 로 접힌다")
            .that(normal)
            .isEqualTo(PageMargins(left = Emu(1_080_000L), top = Emu(1_080_000L), right = Emu(1_080_000L), bottom = Emu(1_080_000L)))

        assertWithMessage("NARROW(12.7mm) 는 25.4mm ≤ 60mm 라 접히지 않아 예고가 없어야 한다")
            .that(host.marginPresetPreview(MarginPreset.NARROW)).isNull()
    }

    // ===== T57(3) — presetClampNotice: D23 확정 문면 3 형태 =====

    @Test
    fun `T57 presetClampNotice 가 D23 확정 문면 3 형태를 낸다`() {
        assertWithMessage("단일 축(좌우) 문면")
            .that(
                presetClampNotice(
                    before = PageMargins(left = Emu(3_600_000L), top = Emu(3_600_000L), right = Emu(3_600_000L), bottom = Emu(3_600_000L)),
                    after = PageMargins(left = Emu(3_420_000L), top = Emu(3_600_000L), right = Emu(3_420_000L), bottom = Emu(3_600_000L))
                )
            ).isEqualTo("이 용지에선 좌우 95mm")

        assertWithMessage("두 축 상이 문면")
            .that(
                presetClampNotice(
                    before = PageMargins(left = Emu(3_600_000L), top = Emu(3_600_000L), right = Emu(3_600_000L), bottom = Emu(3_600_000L)),
                    after = PageMargins(left = Emu(2_304_000L), top = Emu(3_420_000L), right = Emu(2_304_000L), bottom = Emu(3_420_000L))
                )
            ).isEqualTo("이 용지에선 상하 95·좌우 64mm")

        assertWithMessage("두 축 동일 문면")
            .that(
                presetClampNotice(
                    before = PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L)),
                    after = PageMargins(left = Emu(1_080_000L), top = Emu(1_080_000L), right = Emu(1_080_000L), bottom = Emu(1_080_000L))
                )
            ).isEqualTo("이 용지에선 상하·좌우 30mm")

        assertWithMessage("어느 축도 안 바뀌면 null")
            .that(
                presetClampNotice(
                    before = PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L)),
                    after = PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
                )
            ).isNull()
    }

    // ===== T57(4) — 예고 == 발행 =====

    /**
     * [LayoutTab] 을 240dp 폭으로 호스팅하고 매 dispatch 마다 [onDispatched] 를 발화한다 —
     * `LayoutTabPresetDropdownTest.hostLayoutTab` 과 동형(값-무변동 guard 없이 매 호출 그대로
     * 전달, 여기서는 마지막 발화만 관측하면 충분하다).
     */
    private fun hostLayoutTab(seed: PageSettings, onDispatched: (PageSettings) -> Unit) {
        composeRule.setContent {
            var settings by remember { mutableStateOf(seed) }
            TypenTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = { newSettings ->
                        settings = newSettings
                        onDispatched(newSettings)
                    },
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `T57 용지 축 - A4 항목 실클릭 dispatch 의 margins 가 pagePresetMarginPreview 예고와 같다`() {
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_800_000L), heightEmu = Emu(10_800_000L)),
            margins = PageMargins(left = Emu(3_600_000L), top = Emu(3_600_000L), right = Emu(3_600_000L), bottom = Emu(3_600_000L))
        )
        val expected = seed.pagePresetMarginPreview(PageSizePreset.A4)
        assertThat(expected).isNotNull()

        var dispatched: PageSettings? = null
        hostLayoutTab(seed) { dispatched = it }

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4").performClick()
        composeRule.waitForIdle()

        assertWithMessage("A4 항목 클릭이 dispatch 한 margins 가 예고 술어 결과와 다르다")
            .that(dispatched?.margins).isEqualTo(expected)
    }

    @Test
    fun `T57 여백 축 - NORMAL 항목 실클릭 dispatch 의 margins 가 marginPresetPreview 예고와 같다`() {
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(2_880_000L), heightEmu = Emu(2_880_000L)),
            margins = PageMargins(left = Emu(0L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L))
        )
        val expected = seed.marginPresetPreview(MarginPreset.NORMAL)
        assertThat(expected).isNotNull()

        var dispatched: PageSettings? = null
        hostLayoutTab(seed) { dispatched = it }

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "NORMAL").performClick()
        composeRule.waitForIdle()

        assertWithMessage("NORMAL 항목 클릭이 dispatch 한 margins 가 예고 술어 결과와 다르다")
            .that(dispatched?.margins).isEqualTo(expected)
    }
}
