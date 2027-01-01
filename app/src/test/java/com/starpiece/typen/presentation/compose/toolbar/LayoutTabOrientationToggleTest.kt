package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Emu
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LayoutTab] 방향 토글(T16) + 앵커 라벨(T18) + 정사각 파생 CUSTOM 게이트(T45) 회귀 가드.
 *
 * 방향 세그먼트("세로"/"가로")는 M3 [androidx.compose.material3.SegmentedButton] 이며,
 * `InsertTabImageStyleTest` 가 이미 기록한 환경 한계 — **광폭(약 100dp+) M3 SegmentedButton
 * 노드는 Robolectric 실 터치 주입이 도달하지 않는다** — 가 그대로 적용된다. 따라서 클릭은
 * `performClick()` 이 아니라 [performSemanticsAction] (`SemanticsActions.OnClick`) 으로
 * 발화한다 — semantics OnClick 액션도 실 composition 노드의 onClick 결선을 그대로 구동하므로
 * emit 형상 오라클은 동일하게 유지된다.
 *
 * 오라클은 전부 수기 산출 독립 리터럴이다(부록 A).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LayoutTabOrientationToggleTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun hostLayoutTab(seed: PageSettings, onDispatched: (PageSettings) -> Unit = {}) {
        composeRule.setContent {
            var settings by remember { mutableStateOf(seed) }
            TypenTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = { newSettings ->
                        settings = newSettings
                        onDispatched(newSettings)
                    },
                    onFocusClaimChanged = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun clickOrientationSegment(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** 태그로 식별한 앵커 노드의 현재 표시값([SemanticsProperties.EditableText]). */
    private fun anchorText(tag: String): String? =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    // ===== T16 — A4 세로 host: WIDE → TALL 왕복 dispatch =====

    @Test
    fun `T16 A4 host clicking wide segment dispatches transposed pageSize`() {
        val emitted = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(pageSize = PageSize.A4)) { emitted += it }

        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertIsSelected()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE).assertIsNotSelected()

        clickOrientationSegment(LayoutTabTestTags.ORIENTATION_WIDE)

        assertThat(emitted.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)))
        assertThat(emitted.last().margins).isEqualTo(PageMargins.DEFAULT_40MM)

        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE).assertIsSelected()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertIsNotSelected()

        clickOrientationSegment(LayoutTabTestTags.ORIENTATION_TALL)

        assertThat(emitted.last().pageSize).isEqualTo(PageSize.A4)

        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertIsSelected()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE).assertIsNotSelected()
    }

    // ===== T16 — 이미 선택된 세그먼트 재클릭도 무조건 발행한다(P20) =====

    @Test
    fun `T16 clicking the already-selected segment still dispatches an equal pageSize`() {
        val emitted = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(pageSize = PageSize.A4)) { emitted += it }

        clickOrientationSegment(LayoutTabTestTags.ORIENTATION_TALL)

        assertThat(emitted).hasSize(1)
        assertThat(emitted.single().pageSize).isEqualTo(PageSize.A4)
    }

    // ===== T16 — clamp 축 행동 오라클: A5 세로 + 상하 100mm host 를 가로로 토글 =====

    @Test
    fun `T16 A5 host with 100mm top-bottom margins clamps on wide toggle`() {
        // host: A5 세로(5,328,000 x 7,560,000) + margins left=right=40mm(1,440,000),
        // top=bottom=100mm(3,600,000) — I-P2 는 만족(top+bottom=7,200,000 < heightEmu=7,560,000).
        val seed = PageSettings(
            pageSize = PageSize.A5,
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(3_600_000L), right = Emu(1_440_000L), bottom = Emu(3_600_000L))
        )
        val emitted = mutableListOf<PageSettings>()
        hostLayoutTab(seed) { emitted += it }

        clickOrientationSegment(LayoutTabTestTags.ORIENTATION_WIDE)

        // 전치 후 pageSize = (7,560,000 x 5,328,000). 세로축은 본문 하한(20mm=720,000) 을
        // 보장하는 발행 정규화까지 두 단계를 거친다:
        // - 가로축: left+right=2,880,000 <= widthEmu-720,000=6,840,000 → 비위반, 항등(1,440,000/1,440,000)
        // - 세로축: top+bottom=7,200,000 >= heightEmu=5,328,000 → 위반, cap=(5,328,000-720,000)/2
        //   = 4,608,000 / 2 = 2,304,000
        assertThat(emitted.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)))
        assertThat(emitted.last().margins)
            .isEqualTo(PageMargins(left = Emu(1_440_000L), top = Emu(2_304_000L), right = Emu(1_440_000L), bottom = Emu(2_304_000L)))
    }

    // ===== T18 — 앵커 라벨 (봉인) =====

    @Test
    fun `T18 wide A4 host shows catalog preset label and keeps orientation segments`() {
        // wide A4 는 카탈로그 프리셋(전치 매칭)이므로 앵커는 "A4" 이고 방향
        // 세그먼트가 존재한다 — 정사각(T45)과 달리 여기서는 게이트가 열린다.
        hostLayoutTab(PageSettings(pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L))))

        assertThat(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)).isEqualTo("A4")
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE).assertExists()
    }

    @Test
    fun `T18 square host anchor shows custom label`() {
        hostLayoutTab(PageSettings(pageSize = PageSize(widthEmu = Emu(7_200_000L), heightEmu = Emu(7_200_000L))))

        assertThat(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)).isEqualTo("사용자 정의")
    }

    // ===== T45 — 정사각 host 방향 세그먼트 부재(파생 CUSTOM 게이트) + 양성 컨트롤 =====

    @Test
    fun `T45 square host hides orientation segments while A4 host shows them`() {
        hostLayoutTab(PageSettings(pageSize = PageSize(widthEmu = Emu(7_200_000L), heightEmu = Emu(7_200_000L))))

        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertDoesNotExist()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE).assertDoesNotExist()
    }

    @Test
    fun `T45 A4 host shows orientation segments as positive control`() {
        hostLayoutTab(PageSettings(pageSize = PageSize.A4))

        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertExists()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE).assertExists()
    }
}
