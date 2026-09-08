package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-P9 — [EditorScreen] 의 텍스트 selection 소거 결선(P17-①/②) 을 실 [EditorScreenHost] 호스팅으로
 * 확인한다.
 *
 * # 오라클 — VM 상태 관찰 (mockk spy 미사용)
 *
 * [EditorViewModel] 은 [PageNavigationGuardHarness.hostEditor] 내부에서 Koin factory 가 생성하며,
 * 외부에서 만든 인스턴스를 주입할 지점이 없다 — mockk `spyk()` 는 이미 존재하는 인스턴스를 감싼
 * **새** 참조를 만들 뿐이라 합성 트리에 대신 끼워 넣을 수 없다. 대신
 * [EditorViewModel.selection] 의 실제 값 변화로 같은 효과를 관찰한다 — "몇 번 호출됐는가" 가
 * 아니라 "결과 상태가 실제로 바뀌었는가" 를 재는 오라클이다. element 선택(`selectShape`)이나
 * InputMode 전환 그 자체는 텍스트 `_selection` 을 건드리는 다른 경로가 없으므로([ShapeViewModel]/
 * [com.starpiece.docunote.application.viewmodel.element.ElementTransformController] 는 도형
 * 전용 상태만 다룬다), collapse 관측은 본 Stage 가 새로 심은
 * `LaunchedEffect(selectedShapeId, selectedImageId)` / `LaunchedEffect(inputMode)` 결선(P17)을
 * 특정해 가리킨다.
 *
 * selection 설정은 `EditorCommand.ExtendSelection(Direction(Right, Character))` 5 회 dispatch 로
 * 재현한다(`MoveGranularity.Word` 는 방향키 경로 미지원 — `resolveRightDirectionalCursor` KDoc
 * "향후 보강 영역"; Character 단위 반복은 실제 Shift+→ 키보드 경로와 동일 production 경로다) —
 * 신호는 selection 파생이라 비-collapsed 가 되면 Selection 신호도 서지만, 본 테스트의 오라클은
 * menu 신호가 아니라 selection collapse 자체다.
 *
 * # 다루지 않는 항목 — BackHandler enabled 술어 (T-P9 (c))
 *
 * non-focusable Popup — back 은 Activity BackHandler 가 소비 — 의 back 가로채기 실 동작 검증은
 * 이 JVM/Robolectric 하네스에서 비결정적이다 —
 * 같은 결론을 [com.starpiece.docunote.presentation.compose.screens.components.SelectedElementContextMenuTest]
 * 의 SCM-4 가 "Robolectric window plumbing 에서 비결정적이라 flaky 위험이 크다" 로 이미 기록했다
 * (element context menu 의 동형 BackHandler 대상). 텍스트 메뉴 BackHandler 의 enabled 술어
 * (`activeContextMenuRequest != null || textContextMenuRequest != null`) 실 동작 확인은 같은
 * 이유로 실기기/manual 검증으로 이연한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class TextSelectionScreenWiringTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun resolveShapeViewModel(store: ViewModelStore): ShapeViewModel =
        store.keys().mapNotNull { key -> store.get(key) as? ShapeViewModel }.singleOrNull()
            ?: error("ViewModelStore 안 ShapeViewModel 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")

    /** 단일 문단("page1") + 도형 overlay 1개를 가진 1-페이지 문서 — element 선택 시나리오 전용. */
    private fun documentWithShape(shapeId: ElementId): Document {
        val emptyDocPage = Document.createEmpty().pages.first() as PermanentPage
        val paragraphFormat = emptyDocPage.flow.paragraphs.first().format
        val runFormat = emptyDocPage.flow.paragraphs.first().runs.first().format
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = paragraphFormat,
            runs = listOf(Run(id = RunId.generate(), text = "page1", format = runFormat))
        )
        val shape = ShapeElement(
            id = shapeId,
            bounds = RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 100_000L),
            zOrder = 0,
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(0L, 0L), PointEMU(100_000L, 100_000L)))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = 2_286_000L, heightEmu = 5_143_500L),
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = listOf(shape),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /**
     * cursor 를 문단 시작으로 되돌린 뒤(재호출 안전성 — 직전 collapse 가 cursor 를 focus 위치에
     * 남기므로, 되돌리지 않으면 두 번째 호출의 확장이 문단 끝을 넘어 NoOp 로 귀착한다) "page1"
     * (5자) 전체를 문자 단위로 확장한다 — 실제 Home + Shift+→ 반복과 동형.
     */
    private fun extendSelectionByWord(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
    }

    @Test
    fun `element selection collapses active text selection (P17-1)`() {
        val shapeId = ElementId.generate()
        PageNavigationGuardHarness.startTestKoin(documentWithShape(shapeId))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val shapeViewModel = resolveShapeViewModel(store)

        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 단어 selection 이 성립해야 한다(비-collapsed)")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        shapeViewModel.selectShape(shapeId)
        composeTestRule.waitForIdle()

        assertWithMessage("element 선택 성립 후 selection 이 collapse 되어야 한다(P17-①)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        // InputMode 는 이 시나리오 내내 TextInput 으로 유지되므로(모드 전환이 아니라 element
        // 선택만 발생), 이 소거는 P17-① 을 특정해 가리키는 판별 오라클이 된다 — InputMode 게이트
        // 만으로 노드가 사라지는 캐스팅(모드 전환 시나리오)과 구분된다.
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
    }

    @Test
    fun `input mode transition away from and back to TextInput collapses text selection both directions (P17-2)`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        // 방향 1 — TextInput → ShapeDrawing.
        //   "삽입" 탭 클릭을 selection 성립보다 앞에 둔다 — D14(탭 전환 자체가 collapse 를
        //   유발) 로 퇴화하지 않도록, 아래에서 재는 것은 P17-② 단독 효과다.
        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()

        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건(방향1) — 단어 selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithText("직선").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("ShapeDrawing 진입 후 selection 이 collapse 되어야 한다(P17-②, 방향1)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        // 방향 2 — ShapeDrawing 모드 중에도 텍스트 selection 은 성립할 수 있다(P8, 방향키 등
        //   dispatch 는 InputMode 와 독립) — 직접 dispatch 로 재현 후, 같은 도형 재선택
        //   (toggle-off, InsertTab 기존 결선) 으로 TextInput 복귀시켜 반대 방향을 관측한다.
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건(방향2) — ShapeDrawing 중에도 selection 이 성립해야 한다(P8)")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithText("직선").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("TextInput 복귀 후 selection 이 collapse 되어야 한다(P17-②, 방향2)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
    }
}
