package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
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
 * [LayoutTab] 표시 축(mm 접미사 제거·앵커 단축+치수 부제·프리셋 적용값 사전 고지)
 * 실 노드 가드 — T58(mm 접미사 제거)·T59(앵커 단축+치수 부제 · 프리셋 적용값 사전 고지).
 *
 * 고지 줄 testTag 접두 2종은 [LayoutTabTestTags.PAGE_SIZE_ITEM_NOTICE_PREFIX]·
 * [LayoutTabTestTags.MARGIN_PRESET_ITEM_NOTICE_PREFIX] 상수를 참조한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LayoutTabDisplayNodeGuardTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun hostLayoutTab(seed: PageSettings) {
        composeRule.setContent {
            var settings by remember { mutableStateOf(seed) }
            TypenTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = { settings = it },
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun anchorText(tag: String): String? =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun openPageSizeMenu() {
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun openMarginMenu() {
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /**
     * 고지 태그로 식별한 노드 — 고지 `Text` 는 클릭 가능한 `DropdownMenuItem` 행 내부의 자손이라
     * 그 행의 `mergeDescendants` 경계에 태그가 흡수돼 병합 트리 기본 조회로는 잡히지 않는다
     * (코드베이스의 nested testTag 관례 — `ColorPaletteSelectorTest` KDoc 참조 — 와 동형).
     */
    private fun noticeNode(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    /** 고지 노드의 렌더 텍스트 — 여러 [SemanticsProperties.Text] 항목이 있어도 이어붙인다. */
    private fun noticeText(tag: String): String? =
        noticeNode(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(separator = "") { it.text }

    // ===== T58 — D19: mm 접미사 제거 + 섹션 라벨 이관 =====

    /**
     * CUSTOM 용지(비프리셋 치수) + CUSTOM 여백(비프리셋 4면) host — 폭·높이·좌측·상단·우측·하단
     * 6개 [MmTextField] 가 전부 노출된다. 그 어떤 필드에도 `"mm"` suffix 노드가 없고, 대신
     * 섹션 라벨이 `"용지 크기 (mm)"`·`"여백 (mm)"` 로 단위를 표기한다.
     *
     * 이 가드가 잡는 결함 양식 — 필드마다 `suffix = { Text("mm") }` 가 남아 있으면
     * `onAllNodesWithText("mm")` 가 0건이 아니고, 라벨이 단위 접미사 없는 `"용지 크기"`·
     * `"여백"` 이면 두 존재 단언이 RED.
     */
    @Test
    fun `T58 CUSTOM 용지+여백 host 에서 mm 접미사 노드가 0건이고 섹션 라벨이 mm 단위를 표기한다`() {
        val nonPresetPageSize = PageSize(widthEmu = Emu(6_000_000L), heightEmu = Emu(8_000_000L))
        val nonPresetMargins = PageMargins(left = Emu(720_000L), top = Emu(720_000L), right = Emu(720_000L), bottom = Emu(720_000L))
        hostLayoutTab(PageSettings(pageSize = nonPresetPageSize, margins = nonPresetMargins))

        // 대조(양성 컨트롤) — CUSTOM 필드 자체는 노출된다(mm 접미사 제거는 라벨·suffix 만 건드린다).
        composeRule.onNodeWithText("폭").assertExists("CUSTOM 용지 host 인데 \"폭\" 필드가 없다")
        composeRule.onNodeWithText("상단").assertExists("CUSTOM 여백 host 인데 \"상단\" 필드가 없다")

        composeRule.onAllNodesWithText("mm").assertCountEquals(0)

        composeRule.onNodeWithText("용지 크기 (mm)").assertExists(
            "\"용지 크기 (mm)\" 섹션 라벨이 없다 — D19(단위의 섹션 라벨 이관) 미구현"
        )
        composeRule.onNodeWithText("여백 (mm)").assertExists(
            "\"여백 (mm)\" 섹션 라벨이 없다 — D19(단위의 섹션 라벨 이관) 미구현"
        )
    }

    // ===== T59 — D21: 앵커 단축 + 치수 부제 / D20: 프리셋 적용값 사전 고지 =====

    /**
     * 기본 host(A4 + NORMAL) — 앵커는 `"A4"`(치수 없는 단축 이름)이고, 메뉴를 열면 A4 항목에
     * 치수 부제 `"210 x 297 mm"` 가 별도 텍스트 노드로 존재한다. CUSTOM 은 부제가 없으므로
     * `"0 x 0 mm"` 류 텍스트는 어디에도 없다.
     *
     * 이 가드가 잡는 결함 양식 — 앵커가 이름 뒤 괄호 치수가 붙은 장문이면 `"A4"` exact-match
     * 가 RED, 항목이 단일 `Text(displayName)` 뿐이면 치수 부제 exact-match 가 RED(부분
     * 문자열은 exact-match 노드 탐색을 통과하지 못한다).
     */
    @Test
    fun `T59 기본 host 앵커가 A4 로 단축되고 메뉴 항목에 치수 부제가 별도 노드로 존재한다`() {
        hostLayoutTab(PageSettings())

        assertWithMessage(
            "기본 host(A4) 앵커가 \"A4\" 가 아니다 — 실제=\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\" " +
                "(앵커 단축 미구현)"
        ).that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)).isEqualTo("A4")

        openPageSizeMenu()
        composeRule.onNodeWithText("210 x 297 mm").assertExists(
            "A4 항목의 치수 부제 \"210 x 297 mm\" 노드가 없다 — D21(치수 부제) 미구현"
        )
        composeRule.onNodeWithText("0 x 0 mm").assertDoesNotExist()
    }

    /**
     * D20 host — 300mm² 정사각(10,800,000 EMU) + 4면 100mm(3,600,000 EMU, I-P2 만족: 여백 합
     * 7,200,000 < 10,800,000). A4 프리셋을 이 용지에 적용하면(editor Spec §26.8 예고=발행
     * 논증) 폭 축만 접혀 좌우 95mm 로, A5 프리셋은 두 축 모두 접혀 상하 95·좌우 64mm 로
     * 바뀐다 — 두 값 모두 손유도했다.
     */
    @Test
    fun `T59 D20 host 용지 메뉴에서 A4-A5 고지가 예고=발행 문면과 일치한다`() {
        val squareLoadedPageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_800_000L), heightEmu = Emu(10_800_000L)),
            margins = PageMargins(left = Emu(3_600_000L), top = Emu(3_600_000L), right = Emu(3_600_000L), bottom = Emu(3_600_000L))
        )
        hostLayoutTab(squareLoadedPageSettings)
        openPageSizeMenu()

        noticeNode(LayoutTabTestTags.PAGE_SIZE_ITEM_NOTICE_PREFIX + "A4").assertExists(
            "D20 host 의 A4 고지 태그가 없다 — D20(프리셋 적용값 사전 고지) 미구현"
        )
        assertWithMessage("A4 고지 문면이 단일 축(좌우 95) 형태가 아니다")
            .that(noticeText(LayoutTabTestTags.PAGE_SIZE_ITEM_NOTICE_PREFIX + "A4"))
            .isEqualTo("이 용지에선 좌우 95mm")

        noticeNode(LayoutTabTestTags.PAGE_SIZE_ITEM_NOTICE_PREFIX + "A5").assertExists(
            "D20 host 의 A5 고지 태그가 없다 — D20(프리셋 적용값 사전 고지) 미구현"
        )
        assertWithMessage("A5 고지 문면이 두 축 상이(상하 95·좌우 64) 형태가 아니다")
            .that(noticeText(LayoutTabTestTags.PAGE_SIZE_ITEM_NOTICE_PREFIX + "A5"))
            .isEqualTo("이 용지에선 상하 95·좌우 64mm")
    }

    /**
     * 기본 host(A4+NORMAL — `T59 기본 host 앵커가 A4 로 단축되고 …` 테스트와 동일한
     * `PageSettings()` seed)에서는 어떤 프리셋을 적용해도 현재 여백보다 넉넉해 고지가 필요
     * 없다 — 고지 태그가 PageSizePreset 6종·MarginPreset 4종 전수 부재해야 한다.
     *
     * 이 가드가 잡는 결함 양식 — 고지 태그 자체가 프로덕션에 없으면 존재 단언은 전부 RED,
     * 부재 단언은 트리비얼하게 GREEN(태그가 아예 없으므로) 이라 그 셀은 별도 양성 대조
     * ([openPageSizeMenu] 뒤의 메뉴 실개방 확인)로 무차별 GREEN 이 아님을 보인다.
     */
    @Test
    fun `T59 기본 host 는 용지-여백 두 메뉴 모두 고지 태그가 전부 부재한다`() {
        hostLayoutTab(PageSettings())

        openPageSizeMenu()
        // 양성 대조 — 메뉴가 실제로 열렸음을 증명한다(앵커 클릭 실패로 메뉴가 안 열려도 부재
        // 단언만으로는 트리비얼 GREEN 이 될 수 있다).
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "B5").assertExists()
        PageSizePreset.entries.map { it.name }.forEach { name ->
            noticeNode(LayoutTabTestTags.PAGE_SIZE_ITEM_NOTICE_PREFIX + name).assertDoesNotExist()
        }

        openMarginMenu()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "NARROW").assertExists()
        MarginPreset.entries.map { it.name }.forEach { name ->
            noticeNode(LayoutTabTestTags.MARGIN_PRESET_ITEM_NOTICE_PREFIX + name).assertDoesNotExist()
        }
    }

    /**
     * D15 형 로드 문서(80mm² 정사각 = 2,880,000 EMU, 여백 0 — I-P2 만족: 0 < 2,880,000)에서
     * NORMAL(40mm) 프리셋을 적용하면 두 축 모두 30mm 로 동일하게 접힌다("상하·좌우" 합쳐진
     * 단일 문면). NARROW(12.7mm)는 25.4mm ≤ 60mm(2,880,000-720,000)라 접히지 않으므로 고지가
     * 없다.
     */
    @Test
    fun `T59 D15 host 여백 메뉴에서 NORMAL 고지가 두 축 동일 문면과 일치하고 NARROW 는 고지가 없다`() {
        val tinyLoadedPageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(2_880_000L), heightEmu = Emu(2_880_000L)),
            margins = PageMargins(left = Emu(0L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L))
        )
        hostLayoutTab(tinyLoadedPageSettings)
        openMarginMenu()

        noticeNode(LayoutTabTestTags.MARGIN_PRESET_ITEM_NOTICE_PREFIX + "NORMAL").assertExists(
            "D15 host 의 NORMAL 고지 태그가 없다 — D20(프리셋 적용값 사전 고지) 미구현"
        )
        assertWithMessage("NORMAL 고지 문면이 두 축 동일(상하·좌우 30) 형태가 아니다")
            .that(noticeText(LayoutTabTestTags.MARGIN_PRESET_ITEM_NOTICE_PREFIX + "NORMAL"))
            .isEqualTo("이 용지에선 상하·좌우 30mm")

        noticeNode(LayoutTabTestTags.MARGIN_PRESET_ITEM_NOTICE_PREFIX + "NARROW").assertDoesNotExist()
    }
}
