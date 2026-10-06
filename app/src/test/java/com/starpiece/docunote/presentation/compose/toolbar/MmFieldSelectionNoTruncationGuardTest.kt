package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * LAYOUT 탭 mm 필드가 소수 표시값을 보일 때, 텍스트를 바꾸지 않는 조작(커서 · 선택 이동, 같은 문자열로
 * 전체 바꾸기)이 그 값을 정수로 절사하거나 확정하지 않는지 판정하는 가드(editor Spec §26.4 — 편집 없는
 * focus 이탈은 소수 표시값을 건드리지 않는다).
 *
 * # 결함 기제
 *
 * 상태 기반 텍스트 필드는 텍스트가 그대로여도 선택이 바뀐 사용자 조작(tap 커서 배치 · 화살표 키 · 선택
 * 의미 동작 · focus 상실의 선택 접기)과 결과 텍스트가 같은 편집(같은 문자열로 전체 바꾸기)에도 입력
 * 변환을 부른다. mm 필드의 입력 변환은 소수 표시값을 편집하기 시작하면 소수부를 떨어뜨리는데, 그 판정이
 * 텍스트가 실제로 바뀌었는지를 보지 않으면 커서만 옮겨도 `12.7` 이 `12` 가 되고 blur 에 그 값이 확정된다.
 *
 * # 하네스
 *
 * - LAYOUT 탭만 호스팅한다. 여백 면은 좌측 12.7 mm(457,200 EMU), 용지 폭 면은 사용자 지정 215.9 mm ×
 *   279.4 mm(7,772,400 × 10,058,400 EMU — Letter 치수라 사용자 지정 프리셋을 명시해야 폭 · 높이 칸이 열린다)
 * - focus 는 칸 중앙 클릭으로 준다 — 이 클래스의 조작 조건(기본 그래픽의 여백 · 폭 칸, 실제 글꼴 측정
 *   그래픽의 여백 칸)에서 중앙 클릭은 커서를 끝 위치에 그대로 둔다. 실제 글꼴 측정 그래픽에서는 칸 폭과
 *   텍스트 폭에 따라 중앙 클릭이 끝 앞에 커서를 놓기도 하므로(폭 칸 `"215.9"` 에서는 4 에 놓인다), 선택 이동 판정은
 *   초기 위치 리터럴이 아니라 조작 직전에 읽은 선택과 비교한다. 조작 직전 확정 기록 크기를 기준으로 그
 *   뒤의 확정만 센다
 * - 확정은 소프트 완료(`performImeAction`)로 일으킨다 — mm 필드의 확정 트리거는 blur 단독이고 완료는 그
 *   blur 를 일으킨다. 용지 폭 칸은 이 호스트에서 완료 뒤 비터치 재focus 로 다시 focus 를 얻으므로 focus
 *   상태를 blur 근거로 삼지 않는다 — 같은 면의 대조(첫 편집 절사 확정 1건)가 완료 → blur → 확정 경로가
 *   살아 있음을 보인다
 * - 선택 이동 조작은 먼저 **선택이 실제로 움직였는지**를 단언한다 — 조작이 칸에 닿지 않아 선택이 그대로면
 *   "표시 불변 · 확정 0" 이 공허하게 성립하기 때문이다
 * - 텍스트 위 터치 커서 배치는 실제 글꼴 측정 그래픽에서만 커서를 옮긴다 — 기본 그래픽에서는 글자 폭이
 *   거의 0 이라 탭이 텍스트 끝 너머로 가 커서가 끝에 머문다. 그 조작은 메서드 단위로 실제 글꼴 측정
 *   그래픽을 켠다
 * - 하드웨어 Ctrl+A 와 길게 누르기는 이 하네스에서 재현되지 않는다(Ctrl 조합이 문자 입력이 되고, 길게
 *   누르기는 돋보기 해제에서 실패한다) — 전체 범위 선택 의미 동작이 같은 선택 경로를 덮는다
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class MmFieldSelectionNoTruncationGuardTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /** 확정된 값 — 여백 면은 좌측 EMU, 용지 폭 면은 폭 EMU. */
    private val committed = mutableListOf<Long>()

    /** 좌측 여백만 12.7 mm, 나머지 3면 40 mm 인 사용자 정의 여백으로 호스팅하고 "좌측" 칸에 focus 를 준다. */
    private fun focusFractionalMarginField(): SemanticsNodeInteraction {
        val seed = PageMargins(left = 457_200L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L)
        composeRule.setContent {
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = PageSettings(margins = seed),
                    onPageSettingsChanged = { committed += it.margins.left },
                    selectedMarginPreset = MarginPreset.CUSTOM,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp),
                )
            }
        }
        composeRule.waitForIdle()
        return focus(composeRule.onNodeWithText("좌측"))
    }

    /** 폭 215.9 mm · 높이 279.4 mm 인 사용자 지정 용지로 호스팅하고 "폭" 칸에 focus 를 준다. */
    private fun focusFractionalWidthField(): SemanticsNodeInteraction {
        val seed = PageSettings(pageSize = PageSize(widthEmu = 7_772_400L, heightEmu = 10_058_400L))
        composeRule.setContent {
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = seed,
                    onPageSettingsChanged = { committed += it.pageSize.widthEmu },
                    selectedPageSizePreset = PageSizePreset.CUSTOM,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp),
                )
            }
        }
        composeRule.waitForIdle()
        return focus(composeRule.onNodeWithText("폭"))
    }

    private fun focus(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        node.performScrollTo().performClick()
        composeRule.waitForIdle()
        return node
    }

    private fun text(node: SemanticsNodeInteraction): String? =
        node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun selection(node: SemanticsNodeInteraction): TextRange? =
        node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange)

    /**
     * 텍스트를 바꾸지 않는 [operation] 이 소수 표시값 [shown] 을 건드리지 않는지 판정한다 — 조작 직후 표시,
     * 완료 뒤 확정 0건, 완료 뒤 표시를 차례로 본다.
     *
     * @param movesSelection 조작이 선택을 옮기는 종류인지 — 참이면 먼저 선택이 실제로 움직였는지 단언한다.
     */
    private fun assertNoTruncation(
        node: SemanticsNodeInteraction,
        shown: String,
        movesSelection: Boolean,
        operation: () -> Unit,
    ) {
        assertWithMessage("전제 실패 — focus 뒤 칸이 소수 표시값을 보이지 않는다").that(text(node)).isEqualTo(shown)
        val selectionBefore = selection(node)
        val baseline = committed.size

        operation()
        composeRule.waitForIdle()

        if (movesSelection) {
            assertWithMessage("전제 실패 — 조작이 칸의 선택을 옮기지 않았다(조작이 칸에 닿지 않으면 판정이 공허하다)")
                .that(selection(node)).isNotEqualTo(selectionBefore)
        }
        assertWithMessage("텍스트를 바꾸지 않는 조작이 소수 표시값을 바꿨다").that(text(node)).isEqualTo(shown)

        node.performImeAction()
        composeRule.waitForIdle()

        assertWithMessage("텍스트를 바꾸지 않은 칸의 blur 가 값을 확정했다").that(committed.drop(baseline)).isEmpty()
        assertWithMessage("blur 뒤 칸이 소수 표시값을 잃었다").that(text(node)).isEqualTo(shown)
    }

    /** 텍스트를 바꾸는 [edit] 뒤 칸이 [shownAfterEdit] 를 보이고, 완료가 [expectedCommit] 하나를 확정하는지 판정한다. */
    private fun assertEditCommits(
        node: SemanticsNodeInteraction,
        shownAfterEdit: String,
        expectedCommit: Long,
        edit: () -> Unit,
    ) {
        val baseline = committed.size

        edit()
        composeRule.waitForIdle()
        assertWithMessage("편집 뒤 칸 표시가 다르다").that(text(node)).isEqualTo(shownAfterEdit)

        node.performImeAction()
        composeRule.waitForIdle()

        assertWithMessage("편집한 칸의 blur 가 편집 결과를 한 번 확정하지 않았다")
            .that(committed.drop(baseline)).containsExactly(expectedCommit)
    }

    @Test
    fun `여백 소수 표시값에서 선택 의미 동작으로 커서만 옮기면 값이 그대로다`() {
        val field = focusFractionalMarginField()
        assertNoTruncation(field, shown = "12.7", movesSelection = true) {
            field.performTextInputSelection(TextRange(1))
        }
    }

    @Test
    fun `용지 폭 소수 표시값에서 선택 의미 동작으로 커서만 옮기면 값이 그대로다`() {
        val field = focusFractionalWidthField()
        assertNoTruncation(field, shown = "215.9", movesSelection = true) {
            field.performTextInputSelection(TextRange(1))
        }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun `여백 소수 표시값의 텍스트 앞쪽을 터치해 커서만 옮기면 값이 그대로다`() {
        val field = focusFractionalMarginField()
        assertNoTruncation(field, shown = "12.7", movesSelection = true) {
            field.performTouchInput { click(Offset(18.dp.toPx(), centerY)) }
        }
    }

    @Test
    fun `여백 소수 표시값에서 하드웨어 왼쪽 화살표로 커서만 옮기면 값이 그대로다`() {
        val field = focusFractionalMarginField()
        assertNoTruncation(field, shown = "12.7", movesSelection = true) {
            field.performKeyInput { pressKey(Key.DirectionLeft) }
        }
    }

    @Test
    fun `여백 소수 표시값 전체를 선택만 하고 편집 없이 벗어나면 값이 그대로다`() {
        val field = focusFractionalMarginField()
        assertNoTruncation(field, shown = "12.7", movesSelection = true) {
            field.performTextInputSelection(TextRange(0, 4))
        }
    }

    @Test
    fun `용지 폭 소수 표시값을 같은 문자열로 전체 바꾸면 값이 그대로다`() {
        val field = focusFractionalWidthField()
        assertNoTruncation(field, shown = "215.9", movesSelection = false) {
            field.performTextReplacement("215.9")
        }
    }

    @Test
    fun `대조 - 여백 소수 표시값 끝에 숫자를 덧붙이는 첫 편집은 소수부를 떨어뜨려 정수부를 확정한다`() {
        val field = focusFractionalMarginField()
        // 12 mm = 432,000 EMU
        assertEditCommits(field, shownAfterEdit = "12", expectedCommit = 432_000L) {
            field.performTextInput("5")
        }
    }

    @Test
    fun `대조 - 용지 폭 소수 표시값 끝에 숫자를 덧붙이는 첫 편집은 소수부를 떨어뜨려 정수부를 확정한다`() {
        val field = focusFractionalWidthField()
        // 215 mm = 7,740,000 EMU
        assertEditCommits(field, shownAfterEdit = "215", expectedCommit = 7_740_000L) {
            field.performTextInput("5")
        }
    }

    @Test
    fun `대조 - 여백 소수 표시값 전체를 선택한 뒤 정수를 입력하면 그 정수로 덮어써 확정한다`() {
        val field = focusFractionalMarginField()
        // 30 mm = 1,080,000 EMU
        assertEditCommits(field, shownAfterEdit = "30", expectedCommit = 1_080_000L) {
            field.performTextInputSelection(TextRange(0, 4))
            composeRule.waitForIdle()
            field.performTextInput("30")
        }
    }
}
