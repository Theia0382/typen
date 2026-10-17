package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.presentation.compose.toolbar.LineSpacingFieldTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 툴바의 편집형 칸(HOME 줄 간격 칸)이 편집 중인 값을 쥔 채 문서를 조작하면, 조작이 커서 · 텍스트 선택을 바꾸기
 * 전에 칸의 편집이 그때의 선택에 확정되는지 — 실 `EditorScreenHost` · 실 [EditorViewModel] · 실 편집 엔진에서 잰다.
 *
 * 칸의 blur 확정을 문서 focus 요청(세션 활성 효과)에 맡기면 확정은 tap 이 커서를 옮긴 뒤에 일어나, 칸에 친 값이
 * 선택했던 문단이 아니라 tap 한 문단에 간다. 문서 조작 직전 훅이 칸의 focus 를 먼저 해제해야 한다(editor Spec
 * §18.2). element 잡기 · tap 도 텍스트 선택을 접으므로 같은 훅을 부른다.
 *
 * 문서: 400×900 px 페이지(여백 0, dpi 160 · density 1) 한 장에 짧은 세 문단. 앞 두 문단을 선택하고 칸에 2.5 를 친다.
 * 셋째 문단 tap 은 텍스트 아래 빈 곳(페이지-local y [BELOW_TEXT_Y] px — 앞 두 문단에 2.5 가 적용돼 줄이 높아진 뒤에도
 * 텍스트 아래)이라 마지막 줄 — 셋째 문단 — 로 착지한다. 도형은 도형 문서에만 있다(좌 100 · 상 200 · 150×150 px). 판정은 문서의 문단별 줄 간격 · 커서 문단 · 칸 글자와,
 * 확정 뒤 조작이 원래대로 이어지는지(문서 IME 세션 · 도형 선택)다.
 *
 * 확정이 레이아웃을 바꾸는 경우(앞 두 문단 줄 간격 3 · 상단 여백 60 mm)의 tap · long-press 는 확정 전 — 화면에 그려진 —
 * 레이아웃으로 해석돼야 한다. 기대값은 같은 점을 칸 편집 없이 누른 결과이고, 그 결과가 셋째 문단에 착지하는지를
 * 사전조건으로 단언한다. 손가락 펜(DRAW "손글씨 입력 모드")을 켜면 손가락은 잉크 경로로 들어가 칸 확정이 down 에서 일어나고,
 * 그리기 경로의 판정(tap · long-press)은 그 뒤 프레임에 난다 — 그 경로도 같은 기대값(칸 없이 같은 손가락 펜 조작의 결과)을 잰다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditableFieldCommitBeforeDocumentGestureGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val shapeId = ElementId.generate()

    private lateinit var store: ViewModelStore

    private fun document(thirdLineSpacing: Float = 1.0f, withShape: Boolean = false): Document {
        fun paragraph(text: String, lineSpacing: Float) = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(lineSpacing = lineSpacing),
            runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
        )
        val emuPerPx = PageNavigationGuardHarness.EMU_PER_PX
        val overlays = if (withShape) {
            val bounds = RectEMU(left = 100L * emuPerPx, top = 200L * emuPerPx, right = 250L * emuPerPx, bottom = 350L * emuPerPx)
            listOf(
                ShapeElement(
                    id = shapeId,
                    bounds = bounds,
                    zOrder = 0,
                    shapeType = ShapeType.RECTANGLE,
                    geometry = ShapeGeometry(vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))),
                    style = ShapeStyle.DEFAULT
                )
            )
        } else {
            emptyList()
        }
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(
                    widthEmu = PageNavigationGuardHarness.PAGE_WIDTH_PX.toLong() * emuPerPx,
                    heightEmu = PageNavigationGuardHarness.PAGE_HEIGHT_PX.toLong() * emuPerPx
                ),
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = overlays,
            flow = TextFlow(paragraphs = listOf(paragraph("가나", 1.0f), paragraph("다라", 1.0f), paragraph("마바", thirdLineSpacing))),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private fun host(document: Document): EditorViewModel {
        PageNavigationGuardHarness.startTestKoin(document)
        store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val vm = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        // 입력 계층 가동 프렐류드 — 페이지 안 tap 한 번(세션 활성 · 커서 이동). 사전조건 dispatch 는 이 뒤에 둔다.
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        return vm
    }

    private fun shapeViewModel(): ShapeViewModel =
        store.keys().mapNotNull { key -> store.get(key) as? ShapeViewModel }.singleOrNull()
            ?: error("ViewModelStore 안 ShapeViewModel 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")

    private fun EditorViewModel.paragraphs(): List<Paragraph> =
        (document.value.pages.first() as PermanentPage).flow.paragraphs

    private fun EditorViewModel.lineSpacings(): List<Float> = paragraphs().map { it.format.lineSpacing }

    /** 첫 문단 처음부터 둘째 문단 1번 글자까지 — 두 문단에 걸친 선택. */
    private fun EditorViewModel.selectFirstTwoParagraphs() {
        val first = Cursor(paragraphs()[0].id, 0)
        setDocument(document.value, first, Selection.collapsed(first))
        repeat(3) {
            dispatch(EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)))
        }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — anchor 는 첫 문단").that(selection.value.anchor.paragraphId).isEqualTo(paragraphs()[0].id)
        assertWithMessage("사전조건 — focus 는 둘째 문단").that(selection.value.focus.paragraphId).isEqualTo(paragraphs()[1].id)
    }

    private fun typeIntoField(text: String) {
        val field = composeTestRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performScrollTo().performClick()
        composeTestRule.waitForIdle()
        field.performTextReplacement(text)
        composeTestRule.waitForIdle()
    }

    private fun fieldText(): String =
        composeTestRule.onNodeWithTag(LineSpacingFieldTags.FIELD).fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text

    /** 페이지-local px 점 tap — 선택이 있으면 텍스트 메뉴 Popup 이 떠 root 가 여럿이라 메인 콘텐츠 root 에 주입한다. */
    private fun tapPageLocal(x: Float, y: Float) {
        val rootX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + x
        val rootY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + y
        PageNavigationGuardHarness.mainContentRootNode(composeTestRule).performTouchInput { click(Offset(rootX, rootY)) }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `tapping another paragraph commits the held edit to the selected paragraphs before moving the cursor`() {
        val vm = host(document())
        vm.selectFirstTwoParagraphs()
        typeIntoField("2.5")
        assertWithMessage("사전조건 — 미확정 편집은 아직 문서에 없다").that(vm.lineSpacings()).containsExactly(1.0f, 1.0f, 1.0f).inOrder()

        tapPageLocal(50f, BELOW_TEXT_Y)

        assertWithMessage("칸의 2.5 는 선택했던 앞 두 문단에 적용되고 tap 한 셋째 문단은 그대로다")
            .that(vm.lineSpacings()).containsExactly(2.5f, 2.5f, 1.0f).inOrder()
        assertWithMessage("tap 은 커서를 셋째 문단으로 옮긴다").that(vm.cursor.value.paragraphId).isEqualTo(vm.paragraphs()[2].id)
        assertWithMessage("칸은 커서 문단 값을 보인다").that(fieldText()).isEqualTo("1")
        // tap 은 칸 확정 뒤에도 원래대로 문서 IME 세션을 켠다 — 문서 IME 필드가 focus 를 쥐고 caret 이 보인다
        composeTestRule.onNodeWithTag(LineSpacingFieldTags.FIELD).assertIsNotFocused()
        composeTestRule.onNode(isFocused() and hasSetTextAction()).assert(isEditable())
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
    }

    @Test
    fun `tapping a paragraph whose value is out of range keeps that paragraph unchanged`() {
        val vm = host(document(thirdLineSpacing = 7.0f))
        vm.selectFirstTwoParagraphs()
        typeIntoField("2.5")

        tapPageLocal(50f, BELOW_TEXT_Y)

        assertWithMessage("앞 두 문단 2.5, tap 한 문단의 7.0 은 다시 확정되지 않는다")
            .that(vm.lineSpacings()).containsExactly(2.5f, 2.5f, 7.0f).inOrder()
        assertWithMessage("칸은 커서 문단 값을 보인다").that(fieldText()).isEqualTo("7")
    }

    @Test
    fun `tapping without a focused field changes no paragraph format`() {
        val vm = host(document())
        vm.selectFirstTwoParagraphs()

        tapPageLocal(50f, BELOW_TEXT_Y)

        assertWithMessage("칸 focus 가 없으면 tap 은 문단 서식을 바꾸지 않는다")
            .that(vm.lineSpacings()).containsExactly(1.0f, 1.0f, 1.0f).inOrder()
        assertWithMessage("tap 은 커서를 셋째 문단으로 옮긴다").that(vm.cursor.value.paragraphId).isEqualTo(vm.paragraphs()[2].id)
    }

    /** 페이지-local px 점 long-press — 메인 콘텐츠 root 에 주입한다. */
    private fun longPressPageLocal(x: Float, y: Float) {
        val rootX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + x
        val rootY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + y
        PageNavigationGuardHarness.mainContentRootNode(composeTestRule).performTouchInput { longClick(Offset(rootX, rootY)) }
        composeTestRule.waitForIdle()
    }

    /** 다중 tap 판정 창을 흘려보낸다 — 같은 점의 기준 tap 과 뒤 tap 이 더블탭 사슬로 묶이지 않고 각각 한 번의 tap 이 되게. */
    private fun breakTapChain() {
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)
    }

    @Test
    fun `a tap after the commit lands on the glyph it pointed at before the commit moved the text`() {
        val vm = host(document())
        // 기준 — 칸 편집 없이 같은 점을 tap 하면 셋째 문단의 한 글자 경계에 선다(확정 전 레이아웃의 답)
        tapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)
        val expected = vm.cursor.value
        assertWithMessage("사전조건 — 기준 tap 이 셋째 문단에 착지해야 한다").that(expected.paragraphId).isEqualTo(vm.paragraphs()[2].id)

        vm.selectFirstTwoParagraphs()
        typeIntoField("3")
        breakTapChain()
        tapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)

        assertWithMessage("칸의 3 은 선택했던 앞 두 문단에 적용된다").that(vm.lineSpacings()).containsExactly(3.0f, 3.0f, 1.0f).inOrder()
        assertWithMessage("확정으로 아래 텍스트가 밀려도 tap 은 확정 전 화면에서 누른 글자에 선다")
            .that(vm.cursor.value.paragraphId to vm.cursor.value.charOffset)
            .isEqualTo(expected.paragraphId to expected.charOffset)
    }

    @Test
    fun `a long press after the commit resolves the point it pointed at before the commit moved the text`() {
        val vm = host(document())
        // 기준 — 칸 편집 없이 같은 점을 long-press 한 결과(확정 전 레이아웃의 답). 이 하네스의 텍스트 측정에서는 줄 위 어느
        //   x 든 hit 가 줄 끝이라 글자 box 밖 — caret 배치로 귀결된다. 판별은 착지 문단으로 한다(글자 box 판정을 기준 문서로
        //   하는지는 EditorEngineImplLayoutBasisTest 가 잰다).
        longPressPageLocal(THIRD_LINE_X, THIRD_LINE_Y)
        val expected = listOf(vm.selection.value.anchor, vm.selection.value.focus).map { it.paragraphId to it.charOffset }
        val third = vm.paragraphs()[2].id
        assertWithMessage("사전조건 — 기준 long-press 가 셋째 문단에 착지해야 한다").that(expected.map { it.first }).containsExactly(third, third)

        vm.selectFirstTwoParagraphs()
        typeIntoField("3")
        longPressPageLocal(THIRD_LINE_X, THIRD_LINE_Y)

        assertWithMessage("칸의 3 은 선택했던 앞 두 문단에 적용된다").that(vm.lineSpacings()).containsExactly(3.0f, 3.0f, 1.0f).inOrder()
        assertWithMessage("확정으로 아래 텍스트가 밀려도 long-press 는 확정 전 화면에서 누른 점으로 해석된다")
            .that(listOf(vm.selection.value.anchor, vm.selection.value.focus).map { it.paragraphId to it.charOffset })
            .isEqualTo(expected)
    }

    /** 페이지-local px 점 더블탭 — 메인 콘텐츠 root 에 주입한다. */
    private fun doubleTapPageLocal(x: Float, y: Float) {
        val rootX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + x
        val rootY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + y
        PageNavigationGuardHarness.mainContentRootNode(composeTestRule).performTouchInput { doubleClick(Offset(rootX, rootY)) }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `a double tap whose first tap commits the field resolves the point it pointed at before the commit moved the text`() {
        val vm = host(document())
        // 기준 — 칸 편집 없이 같은 점을 더블탭한 결과(확정 전 레이아웃의 답)
        doubleTapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)
        val expected = listOf(vm.selection.value.anchor, vm.selection.value.focus).map { it.paragraphId to it.charOffset }
        val third = vm.paragraphs()[2].id
        assertWithMessage("사전조건 — 기준 더블탭이 셋째 문단에 착지해야 한다").that(expected.map { it.first }).containsExactly(third, third)

        vm.selectFirstTwoParagraphs()
        typeIntoField("3")
        breakTapChain()
        // 첫 tap 이 칸을 확정하고, 두 tap 사이 프레임에 화면이 확정 뒤 문서로 바뀐다 — 둘째 tap 도 첫 tap 때 본 글자를 겨눈다
        doubleTapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)

        assertWithMessage("칸의 3 은 선택했던 앞 두 문단에 적용된다").that(vm.lineSpacings()).containsExactly(3.0f, 3.0f, 1.0f).inOrder()
        assertWithMessage("첫 tap 이 칸을 확정해 아래 텍스트가 밀려도 더블탭은 확정 전 화면에서 누른 점으로 해석된다")
            .that(listOf(vm.selection.value.anchor, vm.selection.value.focus).map { it.paragraphId to it.charOffset })
            .isEqualTo(expected)
    }

    /** 페이지-local px 점 트리플탭 — 세 tap 을 더블탭 판정 창 안의 간격으로 잇는다(`doubleClick` 과 같은 간격). */
    private fun tripleTapPageLocal(x: Float, y: Float) {
        val point = Offset(
            PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + x,
            PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + y
        )
        PageNavigationGuardHarness.mainContentRootNode(composeTestRule).performTouchInput {
            val gap = (viewConfiguration.doubleTapMinTimeMillis + viewConfiguration.doubleTapTimeoutMillis) / 2
            click(point)
            advanceEventTime(gap)
            click(point)
            advanceEventTime(gap)
            click(point)
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `a triple tap whose first tap commits the field resolves every tap on the layout before the commit`() {
        val vm = host(document())
        // 기준 — 칸 편집 없이 같은 점을 트리플탭한 결과(확정 전 레이아웃의 답)
        tripleTapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)
        val expected = listOf(vm.selection.value.anchor, vm.selection.value.focus).map { it.paragraphId to it.charOffset }
        val third = vm.paragraphs()[2].id
        assertWithMessage("사전조건 — 기준 트리플탭이 셋째 문단에 착지해야 한다").that(expected.map { it.first }).containsExactly(third, third)
        assertWithMessage("사전조건 — 기준 트리플탭이 문단 단위 판정까지 간다")
            .that(vm.lastOutcome.value).isEqualTo(ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Paragraph))

        vm.selectFirstTwoParagraphs()
        typeIntoField("3")
        breakTapChain()
        // 첫 tap 이 칸을 확정한다 — 셋째 tap 도 사슬 첫 tap 때 본 글자를 겨눈다
        tripleTapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)

        assertWithMessage("칸의 3 은 선택했던 앞 두 문단에 적용된다").that(vm.lineSpacings()).containsExactly(3.0f, 3.0f, 1.0f).inOrder()
        assertWithMessage("트리플탭의 문단 단위 판정까지 간다")
            .that(vm.lastOutcome.value).isEqualTo(ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Paragraph))
        assertWithMessage("첫 tap 이 칸을 확정해 아래 텍스트가 밀려도 트리플탭은 확정 전 화면에서 누른 점으로 해석된다")
            .that(listOf(vm.selection.value.anchor, vm.selection.value.focus).map { it.paragraphId to it.charOffset })
            .isEqualTo(expected)
    }

    @Test
    fun `a tap after a margin field commit lands on the glyph it pointed at before the margin moved the text`() {
        val vm = host(document())
        // 기준 — 여백 칸 편집 없이 같은 점을 tap 한 결과(확정 전 레이아웃의 답)
        tapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)
        val expected = vm.cursor.value
        assertWithMessage("사전조건 — 기준 tap 이 셋째 문단에 착지해야 한다").that(expected.paragraphId).isEqualTo(vm.paragraphs()[2].id)
        // 커서를 첫 문단 처음으로 옮겨 둔다 — 확정 뒤 tap 이 해상되지 않아 커서를 그대로 두면 기준 tap 의 자리와 갈리게 한다
        val first = Cursor(vm.paragraphs()[0].id, 0)
        vm.setDocument(vm.document.value, first, Selection.collapsed(first))
        composeTestRule.waitForIdle()

        // LAYOUT 탭 상단 여백 칸에 큰 값을 친다(미확정) — 확정되면 본문이 아래로 밀려 같은 점이 여백이 된다
        composeTestRule.onNodeWithContentDescription("레이아웃").performClick()
        composeTestRule.waitForIdle()
        val topField = composeTestRule.onNodeWithText("상단")
        topField.performScrollTo().performClick()
        composeTestRule.waitForIdle()
        topField.performTextReplacement("60")
        composeTestRule.waitForIdle()
        breakTapChain()

        tapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)

        val page = vm.document.value.pages.first() as PermanentPage
        assertWithMessage("여백 칸의 60 mm 가 확정된다").that(page.pageSettings.margins.top).isEqualTo(TOP_MARGIN_60_MM_EMU)
        assertWithMessage("확정으로 본문이 밀려도 tap 은 확정 전 화면에서 누른 글자에 선다")
            .that(vm.cursor.value.paragraphId to vm.cursor.value.charOffset)
            .isEqualTo(expected.paragraphId to expected.charOffset)
    }

    /**
     * DRAW 탭의 "손글씨 입력 모드"(손가락 펜)를 켜고 HOME 탭으로 돌아온다 — 이후 손가락은 잉크 경로로 들어가 그리기 경로의 판정이
     * tap · long-press 를 엔진에 넘긴다. 켜졌는지 먼저 단언한다 — 켜지지 않으면 손가락은 기본 경로로 가 아래 가드가 손가락 펜
     * 경로를 재지 못한다.
     */
    private fun enableFingerPen() {
        composeTestRule.onNodeWithContentDescription("그리기").performClick()
        composeTestRule.waitForIdle()
        val toggle = composeTestRule.onNodeWithText("손글씨 입력 모드")
        toggle.performClick()
        composeTestRule.waitForIdle()
        toggle.assertIsOn()
        composeTestRule.onNodeWithContentDescription("홈").performClick()
        composeTestRule.waitForIdle()
    }

    /**
     * 시계를 손으로만 움직이는 구간 — 노드 조회의 idle 대기가 시계를 밀지 않게 한다. 자동 진행 시계에서는 손가락이 닿을 때 칸이
     * 확정된 누름의 up 직전 노드 조회가 64 ms 누름을 208 ms 로 늘려 손가락 펜 tap 판정 상한(150 ms)을 넘긴다 — 누름 · 간격
     * 시간이 정한 값을 지키게 두 구간을 이 안에서 주입한다.
     */
    private fun <T> withManualClock(block: () -> T): T {
        val clock = composeTestRule.mainClock
        val previous = clock.autoAdvance
        clock.autoAdvance = false
        try {
            return block()
        } finally {
            clock.autoAdvance = previous
        }
    }

    /** 페이지-local px 점을 [holdMillis] 동안 누르고 뗀다 — down 과 up 을 따로 주입해 그 사이에 프레임(재구성)이 돈다. */
    private fun pressPageLocal(x: Float, y: Float, holdMillis: Long) {
        val point = Offset(
            PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + x,
            PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + y
        )
        withManualClock {
            PageNavigationGuardHarness.mainContentRootNode(composeTestRule).performTouchInput { down(point) }
            composeTestRule.mainClock.advanceTimeBy(holdMillis)
            PageNavigationGuardHarness.mainContentRootNode(composeTestRule).performTouchInput { up() }
        }
        composeTestRule.waitForIdle()
    }

    /** 손가락 펜 더블탭 — 두 tap 을 더블탭 판정 창 안의 간격(`doubleClick` 과 같은 간격)으로 잇는다. */
    private fun fingerPenDoubleTapPageLocal(x: Float, y: Float) {
        var gap = 0L
        PageNavigationGuardHarness.mainContentRootNode(composeTestRule).performTouchInput {
            gap = (viewConfiguration.doubleTapMinTimeMillis + viewConfiguration.doubleTapTimeoutMillis) / 2
        }
        withManualClock {
            pressPageLocal(x, y, FINGER_TAP_HOLD_MILLIS)
            composeTestRule.mainClock.advanceTimeBy(gap)
            pressPageLocal(x, y, FINGER_TAP_HOLD_MILLIS)
        }
        composeTestRule.waitForIdle()
    }

    private fun EditorViewModel.selectionEnds(): List<Pair<ParagraphId, Int>> =
        listOf(selection.value.anchor, selection.value.focus).map { it.paragraphId to it.charOffset }

    @Test
    fun `a finger pen tap after the commit lands on the glyph it pointed at before the commit moved the text`() {
        val vm = host(document())
        enableFingerPen()
        // 기준 — 칸 편집 없이 같은 점을 손가락 펜으로 tap 한 결과(확정 전 레이아웃의 답)
        pressPageLocal(THIRD_LINE_X, THIRD_LINE_Y, FINGER_TAP_HOLD_MILLIS)
        val expected = vm.cursor.value
        assertWithMessage("사전조건 — 기준 손가락 펜 tap 이 셋째 문단에 착지해야 한다").that(expected.paragraphId).isEqualTo(vm.paragraphs()[2].id)

        breakTapChain()
        vm.selectFirstTwoParagraphs()
        typeIntoField("3")
        breakTapChain()
        pressPageLocal(THIRD_LINE_X, THIRD_LINE_Y, FINGER_TAP_HOLD_MILLIS)

        assertWithMessage("칸의 3 은 선택했던 앞 두 문단에 적용된다").that(vm.lineSpacings()).containsExactly(3.0f, 3.0f, 1.0f).inOrder()
        assertWithMessage("손가락이 닿을 때 칸이 확정돼 아래 텍스트가 밀려도 손가락 펜 tap 은 확정 전 화면에서 누른 글자에 선다")
            .that(vm.cursor.value.paragraphId to vm.cursor.value.charOffset)
            .isEqualTo(expected.paragraphId to expected.charOffset)
    }

    @Test
    fun `a finger pen long press after the commit resolves the point it pointed at before the commit moved the text`() {
        val vm = host(document())
        enableFingerPen()
        // 기준 — 칸 편집 없이 같은 점을 손가락 펜으로 long-press 한 결과(확정 전 레이아웃의 답)
        pressPageLocal(THIRD_LINE_X, THIRD_LINE_Y, longPressTimeoutMillis + 100L)
        val expected = vm.selectionEnds()
        val third = vm.paragraphs()[2].id
        assertWithMessage("사전조건 — 기준 손가락 펜 long-press 가 셋째 문단에 착지해야 한다")
            .that(expected.map { it.first }).containsExactly(third, third)

        breakTapChain()
        vm.selectFirstTwoParagraphs()
        typeIntoField("3")
        breakTapChain()
        pressPageLocal(THIRD_LINE_X, THIRD_LINE_Y, longPressTimeoutMillis + 100L)

        assertWithMessage("칸의 3 은 선택했던 앞 두 문단에 적용된다").that(vm.lineSpacings()).containsExactly(3.0f, 3.0f, 1.0f).inOrder()
        assertWithMessage("손가락이 닿을 때 칸이 확정돼 아래 텍스트가 밀려도 손가락 펜 long-press 는 확정 전 화면에서 누른 점으로 해석된다")
            .that(vm.selectionEnds()).isEqualTo(expected)
    }

    @Test
    fun `a finger pen double tap whose first tap commits the field resolves the point it pointed at before the commit moved the text`() {
        val vm = host(document())
        enableFingerPen()
        // 기준 — 칸 편집 없이 같은 점을 손가락 펜으로 더블탭한 결과(확정 전 레이아웃의 답)
        fingerPenDoubleTapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)
        val expected = vm.selectionEnds()
        val third = vm.paragraphs()[2].id
        assertWithMessage("사전조건 — 기준 손가락 펜 더블탭이 셋째 문단에 착지해야 한다")
            .that(expected.map { it.first }).containsExactly(third, third)
        assertWithMessage("사전조건 — 기준 손가락 펜 더블탭이 문장 단위 판정까지 간다")
            .that(vm.lastOutcome.value)
            .isAnyOf(
                ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Sentence),
                ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Sentence)
            )

        breakTapChain()
        vm.selectFirstTwoParagraphs()
        typeIntoField("3")
        breakTapChain()
        // 첫 tap 이 손가락이 닿을 때 칸을 확정한다 — 둘째 tap 도 첫 tap 때 본 글자를 겨눈다
        fingerPenDoubleTapPageLocal(THIRD_LINE_X, THIRD_LINE_Y)

        assertWithMessage("칸의 3 은 선택했던 앞 두 문단에 적용된다").that(vm.lineSpacings()).containsExactly(3.0f, 3.0f, 1.0f).inOrder()
        assertWithMessage("손가락 펜 더블탭의 문장 단위 판정까지 간다")
            .that(vm.lastOutcome.value)
            .isAnyOf(
                ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Sentence),
                ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Sentence)
            )
        assertWithMessage("첫 tap 이 칸을 확정해 아래 텍스트가 밀려도 손가락 펜 더블탭은 확정 전 화면에서 누른 점으로 해석된다")
            .that(vm.selectionEnds()).isEqualTo(expected)
    }

    @Test
    fun `tapping a shape commits the held edit to the selected paragraphs before the selection collapses`() {
        val vm = host(document(withShape = true))
        vm.selectFirstTwoParagraphs()
        typeIntoField("2.5")

        tapPageLocal(175f, 275f)

        assertWithMessage("도형 tap 이 텍스트 선택을 접기 전에 칸의 2.5 가 선택했던 앞 두 문단에 적용된다")
            .that(vm.lineSpacings()).containsExactly(2.5f, 2.5f, 1.0f).inOrder()
        assertWithMessage("칸 확정 뒤 도형 tap 은 원래대로 도형을 선택한다").that(shapeViewModel().selectedShapeId.value).isEqualTo(shapeId)
    }

    private companion object {
        /** 텍스트 아래 빈 곳의 페이지-local y(px) — 900 px 페이지 안, 세 문단 텍스트(줄 간격 2.5 포함)보다 아래. */
        private const val BELOW_TEXT_Y = 600f

        /** 확정 전 레이아웃(앞 두 문단 줄 간격 1.0)에서 셋째 문단(한 줄 "마바")의 줄 위에 놓이는 페이지-local 점(px). */
        private const val THIRD_LINE_X = 20f
        private const val THIRD_LINE_Y = 70f

        /** 더블탭 판정 창(ms) — 입력 계층의 다중 tap 사슬이 쓰는 `ViewConfiguration` 값. */
        private val doubleTapTimeoutMillis: Long = android.view.ViewConfiguration.getDoubleTapTimeout().toLong()

        /** long-press 시간(ms) — 입력 계층의 손가락 펜 판정이 쓰는 `ViewConfiguration` 값. */
        private val longPressTimeoutMillis: Long = android.view.ViewConfiguration.getLongPressTimeout().toLong()

        /**
         * 손가락 펜 tap 의 누름 시간(ms) — 손가락 펜 tap 판정 상한(150 ms) 안이면서 프레임(16 ms) 네 개가 돌아, 손가락이 닿을 때
         * 일어난 칸 확정이 판정 전에 화면에 반영된다.
         */
        private const val FINGER_TAP_HOLD_MILLIS = 64L

        /** 60 mm (EMU) — 1 mm = 36,000 EMU. */
        private const val TOP_MARGIN_60_MM_EMU = 2_160_000L
    }
}
