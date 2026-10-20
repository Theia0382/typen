package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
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
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import com.starpiece.docunote.testing.compose.keyDown
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * F1 — 텍스트 context menu 의 실 [EditorScreenHost] 종단 가드.
 *
 * AC2(메뉴 표시) 의 종단 조립·오라클을 [PageNavigationGuardHarness.hostEditor] 로 실 화면
 * 호스팅 위에서 확인하고([RecordingTextClipboardHost] 로 host 액션 dispatch 를 직접 관측),
 * 텍스트/element 메뉴 상호배제 게이트를 `E2E-X1` 케이스로 봉인한다. 메뉴와 무관한 키
 * 사슬 종단(E2E-S8 — 실 키 이벤트 주입 → [EditorCommand.ExtendSelection] · E2E-S12 — 실 키
 * 이벤트 주입 → Ctrl+X)도 이 클래스가 함께 지킨다.
 *
 * # 신호 수립 사다리 — A 로 후퇴 (B0/B 불성립, 실측 채록)
 *
 * editor Spec §24.1 의 실 제스처 경로(long-press → 실 `VIEWPORT_BOX` 태그에 `down` +
 * `mainClock.advanceTimeBy` → [EditorCommand.SelectWordAt] dispatch)로 메뉴 신호를 세우는
 * 사다리 B0, 그리고 그 좌표를 직접 `dispatch` 하는 사다리 B 를 이 클래스 저작 중 각 1회(B0)·
 * 2회(B, 글리프 `[0,1)`·`[1,2)`)씩 시도했다 — 둘 다 **직접 관측으로 불성립**을 확인했다.
 *
 * 이 사다리 A 후퇴는 **메뉴 신호 수립** 용도에 한정된다 — `E2E-X1-b`(element 선택 중 long-press 라우팅 확인 케이스)는
 * 사다리를 우회하지 않고 실 pointer down + `longPressTimeout` 가상시간 경과를 그대로 쓴다
 * (글자 위 갈래의 measurement 퇴화만 여전히 남는다).
 *
 * 근본 원인은 좌표 변환이 아니라 Robolectric 실측 텍스트 measurement 의 퇴화다: 실 `EditorDependencies`
 * 의 `layoutEngine.resolveSelectionBounds`(paragraph "page1", 5자)가 돌려준 전체 폭이
 * `right=63500 EMU`(정준 측정 dpi=72f 에서 글자당 12,700 EMU — LEGACY 1px/글자 산식, 5 글자 = 63,500)였고, 그 박스의 정중앙 점을 그대로
 * `layoutEngine.hitTestText` 에 넣어도(좌표 round-trip 을 완전히 우회한 직접 호출) 매번
 * `charOffset=5`(paragraph 끝, clamp)로 귀착했다 — 글리프 `[0,1)`·`[1,2)` 두 위치 모두 동일하게
 * 관측했다. 즉 `resolveSelectionBounds` 가 보고하는 박스와 `hitTestText` 의 실제 hit 판정이
 * 이 environment 에서 서로 다른 폭 기준으로 어긋난다 — 좌표 유도측(이 테스트)의 결함이 아니라
 * 하네스가 로드하는 실 폰트 자산의 Robolectric 실측이 퇴화(문자당 1px)해 벌어지는 환경 한계다.
 *
 * 이 불성립을 long-press 기점 종단의 자동 검증으로 승격하지 않는다 — 신호는
 * [establishSelectionMenu](사다리 A, `ExtendSelection` dispatch → selection 파생 관측)/
 * [establishCaretMenu](사다리 A, `applyOutcome` 직접 주입 — Caret 은 정의상 파생 불가)로 세운다.
 * long-press 기점 종단은 실기기 확인으로 남는다(자동 충족 상한 23/28).
 *
 * # Caret 갈래
 *
 * Selection 갈래와 조립·오라클 형태가 같아(KISS) 한 클래스에 둔다 — 사다리는 섞지 않는다
 * (Selection 이 도달한 A 를 Caret 도 그대로 따른다).
 *
 * # E2E-X1 — `resolveShapeViewModel`
 *
 * [PageNavigationGuardHarness] 표면에 없는 private helper — 하네스 표면을 넓히지 않고
 * [TextSelectionScreenWiringTest] 와 동형으로 자체 정의한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class TextContextMenuEndToEndGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /** G8-b′ 실 long-press 가상시간 경과분 — [TextLongPressExecuteGuardTest] 와 동형 산식. */
    private val longPressTimeoutMillis =
        android.view.ViewConfiguration.getLongPressTimeout().toLong()

    /**
     * G21~G23 프렐류드 경과분 — 활성화 tap 이 뒤따르는 핸들 grab down 과 같은 다중-tap 사슬로
     * 묶이지 않도록(제스처 엔진의 tapCount 상태) double-tap 판정 window 를 흘려보낸다.
     */
    private val doubleTapTimeoutMillis =
        android.view.ViewConfiguration.getDoubleTapTimeout().toLong()

    /**
     * E2E-T2 더블탭 사슬 창 하한 — `android.view.ViewConfiguration.getDoubleTapMinTime()` 은
     * 공개 SDK stub 에 없는 hidden API(컴파일 불가)라, compose-ui 1.7.3
     * `AndroidViewConfiguration.getDoubleTapMinTimeMillis()` 바이트코드로 직접 확인한 리터럴
     * `40`(ms)을 그대로 쓴다(재유도 아님 — 그 함수 자체가 `return 40L` 상수).
     */
    private val doubleTapMinTimeMillis = 40L

    /** [E2E-H4] — 선택 핸들 시각 크기 25dp(density 1)의 반지름. 원 중심 = anchor + (반지름, 반지름). */
    private val HANDLE_RADIUS_PX = 12.5f

    /** [E2E-H4] — 가장자리 자동 스크롤 밴드 폭 48dp(density 1). */
    private val EDGE_BAND_PX = 48f

    /** [E2E-H4] — 슬롭 초과를 보장하는 첫 이동량(하네스 touchSlop 보다 넉넉히 크다). */
    private val SLOP_EXCEED_PX = 40f

    /**
     * G8-b′ — Popup 표출 중 `onRoot()` 가 다중 root 로 모호해지는 상황의 메인 콘텐츠 root
     * 선택을 하네스에 위임한다.
     *
     * @see PageNavigationGuardHarness.mainContentRootNode
     */
    private fun ComposeTestRule.mainContentRootNode(): SemanticsNodeInteraction =
        PageNavigationGuardHarness.mainContentRootNode(this)

    private fun resolveShapeViewModel(store: ViewModelStore): ShapeViewModel =
        store.keys().mapNotNull { key -> store.get(key) as? ShapeViewModel }.singleOrNull()
            ?: error("ViewModelStore 안 ShapeViewModel 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")

    /** 단일 문단("page1", 5자) + 도형 overlay 1개 — E2E-X1 전용(D8=B 상호배제 신호 조립). */
    private fun documentWithParagraphAndShape(shapeId: ElementId): Document {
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
     * 단일 페이지 + 2 단락("page1" 5자, "second" 6자) — 전체 선택 SelectAll **활성** 검증 전용
     * (E2E-S9~S11). [establishSelectionMenu] 가 첫 문단만 처음부터 끝까지 선택하므로, 표시 페이지
     * 전체 텍스트("page1\nsecond")보다 좁아 `canSelectPageText()` 가 true 를 반환한다 —
     * [documentWithParagraphAndShape] 의 단일 문단 fixture([buildStaticDocument] 와 동형)는
     * 선택이 곧 페이지 텍스트 전체라 SelectAll 이 항상 비활성(E2E-S5)이므로 이 fixture 가 필요하다.
     */
    private fun documentWithTwoParagraphs(): Document {
        val emptyDocPage = Document.createEmpty().pages.first() as PermanentPage
        val paragraphFormat = emptyDocPage.flow.paragraphs.first().format
        val runFormat = emptyDocPage.flow.paragraphs.first().runs.first().format
        fun paragraph(text: String) = Paragraph(
            id = ParagraphId.generate(),
            format = paragraphFormat,
            runs = listOf(Run(id = RunId.generate(), text = text, format = runFormat))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = 2_286_000L, heightEmu = 5_143_500L),
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph("page1"), paragraph("second"))),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /**
     * 사다리 A — Selection 갈래. paragraph 시작으로 커서를 되돌린 뒤("page1", 5자) 문자 단위로
     * 5회 확장해([TextSelectionScreenWiringTest.extendSelectionByWord]/[TextSelectionHighlightLifecycleGuardTest]
     * 와 동형 — 실제 Home + Shift+→ 반복과 동형인 production 경로) 비-collapsed selection 을
     * 세운다. `ExtendSelection` 은 [ExecutionOutcome.Success] 로 귀결되지만,
     * [com.starpiece.docunote.application.viewmodel.text.TextContextMenuController.applyOutcome]
     * 이 outcome 과 무관하게 비-collapsed selection 자체를 [TextContextMenuRequest.Selection] 으로
     * 파생하므로 별도 주입이 불필요하다 — 주입을 남기면 이 헬퍼가 검증하는 것이 프로덕션 파생이
     * 아니라 테스트 주입이 되어, 이 클래스가 소비하는 element/텍스트 메뉴 상호배제 단언의 전건이
     * 거짓 양성이 될 수 있다. 성립 여부를 헬퍼 안에서 직접 단언해 호출자가 파생 실패를 조용히
     * 지나치지 않게 한다.
     */
    private fun establishSelectionMenu(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        assertWithMessage("ExtendSelection 5 회 후 selection 파생으로 Selection 신호가 서야 한다")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
    }

    /**
     * 사다리 A — Caret 갈래. 커서를 paragraph 시작(collapsed)에 두고
     * [com.starpiece.docunote.application.viewmodel.text.TextContextMenuController.applyOutcome]
     * 으로 `WordAbsentCaretPlaced` 를 직접 주입한다. anchor 성립 근거(EditorCanvas 의 텍스트 메뉴
     * anchor 블록 — Caret 갈래 `resolveCaretPosition`)는 같은 하네스·qualifiers 로 이미 실증됐다
     * ([CaretViewportTransitionRemountGuardTest] 의 `CARET_CANVAS` `assertExists`).
     *
     * [establishSelectionMenu] 와 달리 주입을 유지한다 — Caret 신호는 정의상 collapsed selection
     * 위에서만 서고, `WordAbsentCaretPlaced` 를 실제로 반환하는 production dispatch 경로는
     * `SelectWordAt` 뿐이라(글자 밖 long-press) 이 하네스가 조립하는 단순 문단 fixture 로는
     * 그 경로를 자연스럽게 재현할 수 없다 — Selection 갈래처럼 "이미 성립한 non-collapsed
     * selection" 을 dispatch 만으로 만들 방법이 Caret 에는 없다(collapsed 는 애초에 파생 신호가
     * 서지 않는 상태이므로).
     */
    private fun establishCaretMenu(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        editorViewModel.textContextMenu.applyOutcome(
            ExecutionOutcome.WordAbsentCaretPlaced,
            editorViewModel.selection.value
        )
    }

    @Test
    fun `E2E-S1 selection menu shows copy and paste items`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        assertWithMessage("사전조건 — selection 하이라이트가 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
    }

    @Test
    fun `E2E-S2 paste item disabled without clip while copy stays enabled`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsNotEnabled()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsEnabled()
        // 의미 — host 술어가 화면 조립 시점에 호출된다는 증거일 뿐, '항목 활성까지 도달'의 증거는
        //   아니다(canPaste() 는 remember(textContextMenuRequest) 로 메뉴 신호당 1회만 평가된다).
        assertWithMessage("host.canPaste() 가 화면 조립 시점에 호출돼야 한다")
            .that(host.canPasteCalls).isAtLeast(1)
    }

    @Test
    fun `E2E-S3 copy click dispatches to host, dismisses menu and collapses selection`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertThat(host.copyCalls).isEqualTo(1)
        assertThat(host.pasteCalls).isEqualTo(0)
        assertWithMessage("host 가 그 EditorViewModel 인스턴스를 받아야 한다")
            .that(host.lastViewModel).isSameInstanceAs(editorViewModel)
        assertWithMessage("복사 후 메뉴 신호가 소거돼야 한다(collapseSelectionIfActive hub)")
            .that(editorViewModel.textContextMenu.request.value).isNull()
        assertWithMessage("복사 후 선택도 함께 collapse 돼야 한다 — 메뉴 신호는 selection 의 파생이다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        assertWithMessage("복사 후 cursor 가 선택의 Document 순서 시작점(문단 시작)에 착지해야 한다")
            .that(editorViewModel.cursor.value)
            .isEqualTo(Cursor((editorViewModel.document.value.pages.first() as PermanentPage).flow.paragraphs.first().id, 0))
    }

    @Test
    fun `E2E-S4 paste click dispatches to host when clip present`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = true }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertThat(host.pasteCalls).isEqualTo(1)
        assertThat(host.copyCalls).isEqualTo(0)
        assertWithMessage("붙여넣기 후 메뉴 신호가 소거돼야 한다")
            .that(editorViewModel.textContextMenu.request.value).isNull()
    }

    /**
     * E2E-S5(editor Spec §24.4 항목 표) — Selection 메뉴의 5항목(잘라내기·복사·붙여넣기·전체 선택·삭제)
     * 표시와 활성 여부를 종단으로 확인한다. 잘라내기·삭제는 host 술어와 무관하게 항상 활성이고,
     * 붙여넣기는 `canPaste()`, 전체 선택은 `canSelectPageText()` 를 각각 따른다. 이 fixture
     * ([PageNavigationGuardHarness.buildStaticDocument] 1페이지, [establishSelectionMenu] 가
     * 그 유일한 5자 문단을 처음부터 끝까지 선택)는 선택이 이미 표시 페이지 텍스트 전체와 같으므로
     * 전체 선택은 **비활성**이어야 한다(editor Spec §24.4·§24.8 — 이미 전부 선택된 상태).
     */
    @Test
    fun `E2E-S5 selection menu shows five items with cut and delete always enabled`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertIsDisplayed()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertIsEnabled()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsEnabled()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertIsEnabled()
        // 붙여넣기는 host.canPaste()==false 일 때 비활성이어야 한다(잘라내기·삭제는 선택 유무와 무관하게 항상 활성).
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsNotEnabled()
        // 전체 선택은 이미 표시 페이지 텍스트 전체가 선택된 상태이므로 비활성이다(editor Spec §24.8).
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsNotEnabled()
    }

    /**
     * E2E-S6(잘라내기) — 잘라내기 tap 이 host `cut(editorViewModel)` 을 정확히 1회 호출하고, hub 의
     * `collapseSelectionIfActive()` 로 선택·메뉴 신호가 함께 소거됨을 확인한다(E2E-S3 의
     * 복사 tap 케이스와 동형 오라클).
     */
    @Test
    fun `E2E-S6 cut click dispatches to host, dismisses menu and collapses selection`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertThat(host.cutCalls).isEqualTo(1)
        assertThat(host.copyCalls).isEqualTo(0)
        assertThat(host.deleteCalls).isEqualTo(0)
        assertWithMessage("host 가 그 EditorViewModel 인스턴스를 받아야 한다")
            .that(host.lastViewModel).isSameInstanceAs(editorViewModel)
        assertWithMessage("잘라내기 후 메뉴 신호가 소거돼야 한다(collapseSelectionIfActive hub)")
            .that(editorViewModel.textContextMenu.request.value).isNull()
        assertWithMessage("잘라내기 후 선택도 함께 collapse 돼야 한다 — 메뉴 신호는 selection 의 파생이다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
    }

    /**
     * E2E-S7(선택 범위 삭제) — 삭제 tap 이 host `delete(editorViewModel)` 을 정확히 1회 호출하고,
     * E2E-S6 과 동형으로 선택·메뉴 신호가 소거됨을 확인한다.
     */
    @Test
    fun `E2E-S7 delete click dispatches to host, dismisses menu and collapses selection`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertThat(host.deleteCalls).isEqualTo(1)
        assertThat(host.cutCalls).isEqualTo(0)
        assertThat(host.copyCalls).isEqualTo(0)
        assertWithMessage("host 가 그 EditorViewModel 인스턴스를 받아야 한다")
            .that(host.lastViewModel).isSameInstanceAs(editorViewModel)
        assertWithMessage("삭제 후 메뉴 신호가 소거돼야 한다(collapseSelectionIfActive hub)")
            .that(editorViewModel.textContextMenu.request.value).isNull()
        assertWithMessage("삭제 후 선택도 함께 collapse 돼야 한다 — 메뉴 신호는 selection 의 파생이다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
    }

    /**
     * E2E-S8(참고: editor Spec §9.4·§23.5) — Shift+→ **실 키 이벤트**를 IME 기본 focus 소유자(invisible BasicTextField,
     * 첫 composition 에 자동 focus)에 주입해, 프로덕션 `onPreviewKeyEvent`(공통 조상 Box)
     * → [handleEditorPreviewKey] → [resolveBareKeyRoute](shift=true) → `onCommand` →
     * `editorViewModel.dispatch(ExtendSelection)` 사슬을 종단으로 관통한다. 이 테스트가
     * `handleEditorPreviewKey` 를 직접 호출하지 않고 실 노드에 `performKeyPress` 를 쓰는
     * 이유는 다음과 같다 — 직접 호출은 결선 자체가 아니라 그 함수의 동작만 검증하므로
     * 프로덕션 결선의 부재를 놓친다.
     *
     * IME 필드는 실 [EditorScreen] 에 testTag 가 없으므로(테스트 전용 태그를 production 에
     * 신설하지 않는다), `isFocused()` 로 "현재 focus 를 쥔 노드"를 직접 찾는다.
     * 하네스 기동 직후에는 경쟁 focus 요청자가 없어(클래스 KDoc "신호 수립 사다리" 참조 —
     * 텍스트 실측 measurement 퇴화와 무관하게, focus 자체는 `LaunchedEffect(Unit)` 이 결정론적으로
     * 점유한다) 그 노드가 유일하다.
     *
     * 첫 단언(`lastOutcome`)은 사슬 관통의 오라클이 아니다 — 초기값과 직전 사전조건 dispatch
     * (`MoveCursor(ParagraphStart)`) 도 항상 `Success` 이므로 키가 프로덕션 사슬에 전혀
     * 도달하지 못해도 통과한다. 사슬 관통을 실제로 판별하는 것은 뒤따르는 3단언
     * (`isCollapsed`/`anchor=0`/`focus=1`)이며, 첫 단언은 실패 시 진단 메시지(`lastOutcome`
     * 값)를 함께 실어 나르는 보조 관측일 뿐이다.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `E2E-S8 real shift right key extends selection through production key chain`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        // IME 세션 프렐류드(editor Spec §18.8) — 진입 직후 세션이 비활성이면 Shift+→(커서
        //   의존, bare Handle)가 조상 Box 선행 블록에서 삼켜진다(editor Spec §18.8). 페이지
        //   안 실 tap 으로 먼저 활성화한 뒤 사전조건을 dispatch한다(프렐류드 tap 이 커서를
        //   옮기므로 사전조건보다 앞이어야 한다).
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 커서가 collapsed 상태로 문단 시작에 있어야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        val imeFieldNode = composeTestRule.onNode(isFocused() and hasSetTextAction())
        imeFieldNode.performKeyPress(
            keyDown(NativeKeyEvent.KEYCODE_DPAD_RIGHT, metaState = NativeKeyEvent.META_SHIFT_ON)
        )
        composeTestRule.waitForIdle()

        val selection = editorViewModel.selection.value
        assertWithMessage("진단용 보조 관측 — 사슬 관통의 오라클은 아래 3단언이다(KDoc 참조). lastOutcome=${editorViewModel.lastOutcome.value}")
            .that(editorViewModel.lastOutcome.value).isEqualTo(ExecutionOutcome.Success)
        assertWithMessage("Shift+→ 1 회는 selection 을 collapsed 에서 비-collapsed 로 확장해야 한다")
            .that(selection.isCollapsed).isFalse()
        assertWithMessage("anchor 는 시작 위치(offset 0)에 그대로 있어야 한다")
            .that(selection.anchor.charOffset).isEqualTo(0)
        assertWithMessage("focus 는 문자 1개만큼 전진해야 한다(offset 1)")
            .that(selection.focus.charOffset).isEqualTo(1)
    }

    /**
     * [TextClipboardHost] 로컬 fake — 아래 `E2E-S12` 전용. [RecordingTextClipboardHost] 는 호출
     * 횟수만 기록하고 문서를 건드리지 않으므로(host 는 프로덕션에서 `SystemTextClipboardHost` 가 클립보드
     * 기록 뒤 별도로 `EditorCommand.DeleteSelection` 을 dispatch 한다), 그 host 만으로는 키
     * 사슬을 관통한 뒤의 선택 collapse·텍스트 소실을 관측할 수 없다. 이 fake 는 호출 기록에 더해
     * 프로덕션 host 와 동형으로 `DeleteSelection` 을 직접 dispatch 해, 사슬 종단 뒤의 문서
     * 귀결까지 한 테스트에서 관측한다.
     */
    private class CuttingTextClipboardHost : TextClipboardHost {
        var cutCalls: Int = 0
            private set

        override fun cut(editorViewModel: EditorViewModel) {
            cutCalls++
            editorViewModel.dispatch(EditorCommand.DeleteSelection)
        }

        override fun copy(editorViewModel: EditorViewModel) = Unit
        override fun paste(editorViewModel: EditorViewModel) = Unit
        override fun delete(editorViewModel: EditorViewModel) = Unit
        override fun canPaste(): Boolean = false
    }

    /**
     * E2E-S12 — Ctrl+X **실 키 이벤트**를 위 `E2E-S8`(Shift+→)과 동형으로 IME 기본 focus
     * 소유자에 주입해, 프로덕션 `onPreviewKeyEvent` → [handleEditorPreviewKey]
     * → `resolveCtrlShortcut`(Ctrl+X) → `runClipboardAction` → `onClipboardAction` 결선 → host
     * `cut(editorViewModel)` 사슬을 종단으로 관통한다. host 는 [CuttingTextClipboardHost] —
     * 순수 기록 fake 로는 host 호출 이후의 문서 귀결(선택 collapse·텍스트 소실)을 관측할 수
     * 없으므로, 기록에 실 삭제까지 더한 fake 를 쓴다.
     *
     * 사전조건으로 [establishSelectionMenu] 가 세우는 비-collapsed 선택(문단 전체)이 이 사슬의
     * 입력이다 — 이 선택은 Selection 메뉴를 함께 띄운다. 메뉴 항목(잘라내기 버튼 포함)은 문서
     * context 메뉴 골격이 키 focus 탐색에서 빼(`AnchoredContextMenuPopup`) 별도 focus 소유자로
     * 걸리지 않지만, IME 필드는 그래도 `hasSetTextAction()` 을 더해 방어적으로 가려낸다(메뉴
     * 버튼에는 `SetText` 액션이 없다 — 그 배제가 무너지는 회귀와 텍스트 필드를 섞지 않는다).
     *
     * 사슬 관통의 오라클은 `host.cutCalls == 1` 하나뿐이다 — 뒤따르는 선택 collapse·텍스트
     * 소실 2단언은 프로덕션이 아니라 [CuttingTextClipboardHost] 가 `SystemTextClipboardHost.cut`
     * 를 모사해 dispatch 한 [EditorCommand.DeleteSelection] 의 귀결(host 계약의 재현 확인)이다.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `E2E-S12 real ctrl x key cuts through production key chain`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = CuttingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        // IME 세션 프렐류드(editor Spec §18.8) — 진입 직후 세션이 비활성이라 IME 필드에
        //   SetText 액션이 없다. 페이지 안 실 tap 으로 먼저 활성화한 뒤 사전조건을 dispatch한다
        //   (프렐류드 tap 이 커서를 옮기므로 사전조건보다 앞이어야 한다).
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 선택이 비-collapsed 상태여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        val imeFieldNode = composeTestRule.onNode(isFocused() and hasSetTextAction())
        imeFieldNode.performKeyPress(
            keyDown(NativeKeyEvent.KEYCODE_X, metaState = NativeKeyEvent.META_CTRL_ON)
        )
        composeTestRule.waitForIdle()

        assertWithMessage("Ctrl+X 는 host.cut() 을 정확히 1회 호출해야 한다")
            .that(host.cutCalls).isEqualTo(1)
        assertWithMessage("잘라내기 뒤 선택은 collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        val remainingText = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first().plainText()
        assertWithMessage("잘라낸 문단 텍스트에서 선택분이 소실돼야 한다 — 실제 남은 텍스트=$remainingText")
            .that(remainingText).isEmpty()
    }

    /**
     * E2E-S13(editor Spec §24.4·§24.8) — 전체 선택 항목 tap 으로 selection 을 표시 페이지 텍스트
     * 전체로 확장한 뒤, 재표시된 메뉴에서 이어서 잘라내기 항목을 tap 하면 host `cut(editorViewModel)`
     * 이 정확히 1회 호출되고 그 범위 전체가 문서에서 소실됨을 확인한다. [CuttingTextClipboardHost] 는
     * 프로덕션 host 와 동형으로 `DeleteSelection` 을 직접 dispatch 해 문서 귀결까지 관측한다
     * ([documentWithTwoParagraphs], `E2E-S6`·`E2E-S10` 골격 결합).
     */
    @Test
    fun `E2E-S13 select all then cut removes whole page text and dismisses menu`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = CuttingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).performClick()
        composeTestRule.waitForIdle()
        assertWithMessage("전체 선택 직후 선택 범위가 표시 페이지 텍스트 전체여야 한다")
            .that(editorViewModel.selectedFragment()?.plainText()).isEqualTo("page1\nsecond")

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("잘라내기가 host.cut() 을 정확히 1회 호출해야 한다")
            .that(host.cutCalls).isEqualTo(1)
        assertWithMessage("잘라내기 후 선택은 collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        val remainingText = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.joinToString("\n") { it.plainText() }
        assertWithMessage("전체 선택 범위가 모두 소실돼야 한다 — 실제 남은 텍스트=$remainingText")
            .that(remainingText).isEmpty()
        assertWithMessage("잘라내기 후 메뉴 신호가 소거돼야 한다")
            .that(editorViewModel.textContextMenu.request.value).isNull()
    }

    /**
     * E2E-S14(editor Spec §24.8) — Ctrl+A **실 키 이벤트**를 위 `E2E-S12`(Ctrl+X)와 동형으로 IME
     * 기본 focus 소유자에 주입해, 프로덕션 `onPreviewKeyEvent` → [handleEditorPreviewKey]
     * → `resolveCtrlShortcut`(Ctrl+A) → `SelectPageText` dispatch 사슬을 종단으로 관통한다.
     * [documentWithTwoParagraphs] 로 표시 페이지 텍스트가 2 단락에 걸치게 해, 실 키 하나로 문서
     * 시작 collapsed 커서에서 페이지 전체가 선택됨을 확인한다.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `E2E-S14 real ctrl a key selects whole page through production key chain`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        composeTestRule.waitForIdle()

        // IME 세션 프렐류드(editor Spec §18.8) — 진입 직후 세션이 비활성이라 IME 필드에
        //   SetText 액션이 없다. Ctrl+A 는 커서 위치와 무관하게 표시 페이지 전체를 선택하므로
        //   프렐류드 tap 의 커서 이동은 아래 오라클에 영향이 없다.
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertWithMessage("사전조건 — 커서가 collapsed 상태여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        val imeFieldNode = composeTestRule.onNode(isFocused() and hasSetTextAction())
        imeFieldNode.performKeyPress(
            keyDown(NativeKeyEvent.KEYCODE_A, metaState = NativeKeyEvent.META_CTRL_ON)
        )
        composeTestRule.waitForIdle()

        assertWithMessage("Ctrl+A 는 selection 을 collapsed 에서 비-collapsed 로 확장해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        assertWithMessage("선택 범위는 표시 페이지 텍스트 전체 리터럴이어야 한다")
            .that(editorViewModel.selectedFragment()?.plainText()).isEqualTo("page1\nsecond")
        assertWithMessage("Ctrl+A 뒤 메뉴 신호는 Selection 으로 서야 한다")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
    }

    /**
     * E2E-S9(메뉴 항목 구성 개정 · editor Spec §24.8) — [documentWithTwoParagraphs] fixture 에서 Selection 메뉴 5항목이
     * 표시되고, 선택이 표시 페이지 텍스트 전체("page1\nsecond")보다 좁으므로(첫 문단만 선택)
     * 전체 선택 항목이 **활성**이다(E2E-S5 의 "이미 전부 선택" 케이스와 대비).
     */
    @Test
    fun `E2E-S9 selection menu shows five items with select all enabled when selection is partial`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertIsDisplayed()

        assertWithMessage("사전조건 — 선택은 첫 문단 전체일 뿐 페이지 전체가 아니어야 한다")
            .that(editorViewModel.selection.value.focus.paragraphId)
            .isNotEqualTo(editorViewModel.document.value.pages.first().let { (it as PermanentPage).flow.paragraphs.last().id })
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsEnabled()
    }

    /**
     * E2E-S10(editor Spec §24.8·§24.4) — 전체 선택 항목 tap 이 `EditorCommand.SelectPageText` 를 dispatch 해
     * selection 을 표시 페이지 텍스트 전체로 확장하고, hub 의 소거 예외(editor Spec §24.4)로 `Selection` 신호가
     * 유지됨을 확인한다(방금 세운 선택이 즉시 접히지 않는다).
     */
    @Test
    fun `E2E-S10 select all click expands selection to whole page and keeps selection signal`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("전체 선택 후 selection 이 비-collapsed 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        assertWithMessage("전체 선택 직후 메뉴 신호가 소거되지 않고 Selection 으로 유지돼야 한다(editor Spec §24.5 의 전체 선택 예외)")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
        assertWithMessage("전체 선택 범위는 페이지 텍스트 전체 리터럴이어야 한다(editor Spec §24.8 끝점 정규형 — 문단 break 제외)")
            .that(editorViewModel.selectedFragment()?.plainText()).isEqualTo("page1\nsecond")
    }

    /**
     * E2E-S11(editor Spec §24.8·§24.4) — E2E-S10 직후 전체 선택 항목이 재렌더에서 **비활성**으로 전이한다 —
     * 방금 선택한 범위가 이미 표시 페이지 텍스트 전체와 같아졌기 때문이다.
     */
    @Test
    fun `E2E-S11 select all item becomes disabled right after select all click`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsNotEnabled()
    }

    @Test
    fun `E2E-C1 caret menu paste item is disabled without clip`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishCaretMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        // Caret 메뉴는 클립보드 상태와 무관하게 표출되나(항목 제거 아님), 항목 자체는
        //   host 술어대로 비활성이다.
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsNotEnabled()
    }

    @Test
    fun `E2E-C2 caret menu paste click dispatches to host`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = true }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishCaretMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertThat(host.pasteCalls).isEqualTo(1)
        assertWithMessage("붙여넣기 후 메뉴 신호가 소거돼야 한다")
            .that(editorViewModel.textContextMenu.request.value).isNull()
    }

    /**
     * E2E-C3(메뉴 항목 구성 개정 · editor Spec §24.8) — Caret 메뉴는 [붙여넣기, 전체 선택] 2항목이며, 전체 선택 tap 이
     * `SelectPageText` 를 dispatch 해 collapsed 커서를 표시 페이지 텍스트 전체 선택으로 전이시키고
     * (Caret → Selection 신호 전이), 그 결과 Selection 메뉴로 바뀐다.
     */
    @Test
    fun `E2E-C3 caret menu shows paste and select all, tap transitions to selection menu`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishCaretMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertDoesNotExist()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("전체 선택 후 selection 이 비-collapsed 로 전이해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        assertWithMessage("Caret 메뉴가 Selection 메뉴로 전이해야 한다")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
    }

    @Test
    fun `E2E-X1 element context menu collapses text selection and clears menu signal`() {
        val shapeId = ElementId.generate()
        PageNavigationGuardHarness.startTestKoin(documentWithParagraphAndShape(shapeId))
        val host = RecordingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val shapeViewModel = resolveShapeViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 텍스트 selection 메뉴 신호가 성립해야 한다")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)

        // 선택 없이 element 메뉴 신호만 세운다 — selectedShapeId 는 null 이라 P17-① 미발화.
        // P60 이 [activeContextMenuRequest]·[textContextMenuRequest] 를 함께 key 로 잡으므로
        // element 메뉴 신호 성립만으로도 텍스트 selection·메뉴가 소거된다(순서 1).
        shapeViewModel.transformController.requestContextMenu(shapeId)
        assertWithMessage("전건 — element 메뉴 신호가 성립해야 D8=B 게이트가 렌더를 하향한다")
            .that(shapeViewModel.transformController.contextMenuRequest.value).isNotNull()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertDoesNotExist()
        assertWithMessage("P60 — element 메뉴 신호 성립이 텍스트 selection 을 collapse 해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        assertWithMessage("selection 이 collapse 되면 Selection 신호도 파생 재계산으로 소거돼야 한다")
            .that(editorViewModel.textContextMenu.request.value).isNull()
    }

    /**
     * P60 확장 키([textContextMenuRequest] 를 [EditorScreen] 의 소거 effect key 에 더한 것,
     * Iteration 4 산출) 전용 가드 — element 선택이 없는 합성 상태라 D18 라우팅과는 무관하다.
     * element 메뉴 신호를 텍스트 selection 성립 **전**에 먼저 세워, effect 가 옛 단일-key
     * (`activeContextMenuRequest` 하나)로 후퇴해도 이 순서에서는 [establishSelectionMenu] 의
     * 두 번째 `waitForIdle` 시점에 `textContextMenuRequest` 전이만 key 로 잡혀야 collapse 가
     * 성립함을 확인한다.
     */
    @Test
    fun `E2E-X1-c element menu shown first then text selection still collapses`() {
        val shapeId = ElementId.generate()
        PageNavigationGuardHarness.startTestKoin(documentWithParagraphAndShape(shapeId))
        val host = RecordingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val shapeViewModel = resolveShapeViewModel(store)

        // 역순(P73) — element 메뉴 신호를 먼저 세운다. 이 시점엔 textContextMenuRequest 가 아직
        // null 이라 P17-①·구형 단일-key P60 모두 미발화 조건이었을 상태다.
        shapeViewModel.transformController.requestContextMenu(shapeId)
        assertWithMessage("전건 — element 메뉴 신호가 먼저 서야 한다")
            .that(shapeViewModel.transformController.contextMenuRequest.value).isNotNull()
        composeTestRule.waitForIdle()

        // 이어서 텍스트 selection 을 세운다 — element 메뉴 표출 중에도 `SelectWordAt` 갈래(여기서는
        // 사다리 A 로 대체된 `ExtendSelection`)는 별개 갈래라 막히지 않는다(§2.4.3 순서 2).
        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        assertWithMessage("P60 — effect key 확장으로 어느 순서든 element 메뉴 성립이 텍스트 selection 을 collapse 해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        assertWithMessage("selection 이 collapse 되면 Selection 신호도 파생 재계산으로 소거돼야 한다")
            .that(editorViewModel.textContextMenu.request.value).isNull()
    }

    /**
     * G8-b′(D18, P82) — element 가 선택되고 그 element 메뉴 신호까지 선 상태에서, 본문 위 **실
     * long-press**(실 pointer down + `longPressTimeout` 가상시간 경과, 사다리 우회 없음)가
     * element 를 해제하고 그 자리에서 단어 선택/Caret 을 성립시키는지를 종단으로 확인한다
     * (P9 철회 — 과거 기대였던 "element 선택·메뉴 유지 + 텍스트 selection 만 collapse" 는
     * 이제 반대 결과다).
     *
     * # 좌표 — `VIEWPORT_BOX`/`CONTENT_ANCHOR` 대신 [PageNavigationGuardHarness.measureViewportRect]
     *
     * Planning 이 가정한 "`VIEWPORT_BOX` 노드 중심"(qualifiers 기반 1280×1280 전제)을 이 클래스가
     * 실제로 호스팅하는 전체 [EditorScreenHost] 트리 위에서 실측한 결과 두 사실이 갈린다.
     * (1) `VIEWPORT_BOX` 자신은 퇴화가 아니라 좌측 페이지 썸네일 패널·상단 AppBar 만큼 축소된
     * `Rect.fromLTRB(120.0, 64.0, 1040.0, 1280.0)`(920×1216px)를 보고한다 — Planning 의
     * 1280×1280 qualifiers 전제 자체가 깨진다. (2) semantics 경로를 신뢰할 수 없는 진짜 이유는
     * 그 자손 `CONTENT_ANCHOR` 의 `boundsInRoot` 가 `(0,0,0,0)` 으로 퇴화하고, `GRAPHICS_LAYER_BOX`
     * 마저 `VIEWPORT_BOX` 와 완전히 같은 rect(`Rect.fromLTRB(120.0, 64.0, 1040.0, 1280.0)`)를
     * 보고해(초기 center 미적용 상태처럼 보임) 페이지 원점을 semantics 로 읽을 방법이 없다는
     * 점이다(1차 근거 — 재현: `DiagTest` 스파이크, 미커밋).
     * 대신 [GrowthPageTapCursorGuardTest]/[DocumentGrowthPanGuardTest] 가 이미 이 문제를 우회해
     * 확립한 지점 — 페이지 썸네일 패널·ToolbarPanel 탭 노드로 역산하는
     * [PageNavigationGuardHarness.measureViewportRect] 를 fit 전제 확인에 재사용하되, `down` 지점
     * 앵커는 두 축 모두 실측 페이지 원점([PageNavigationGuardHarness.contentAnchorRootX]/
     * [PageNavigationGuardHarness.contentAnchorRootY])으로 잡는다 — 1 페이지 fixture 는 두 축 다
     * center-pivot 이라 페이지 사각형 좌변의 root X 는 380(`offsetX = (400 − 920)/2 = −260` →
     * `120 + 260 = 380`)으로 viewport 좌변(120)과 다르고, 상변의 root Y 도 222(`offsetY =
     * (900 − 1216)/2 = −158` → `64 + 158 = 222`)로 viewport 상변(64)과 다르다(top-pinned 아님). 이 fixture 의
     * page(400×900px, dpi=160)는 [PageNavigationGuardHarness.PAGE_WIDTH_PX]/`PAGE_HEIGHT_PX` 와
     * 정확히 같은 치수다. `down` 지점은 페이지 원점에서 (200,200)px — shape(`0..100_000 EMU`
     * ≈ `0..17.5px`)와 겹치지 않고 page 범위(0..400 × 0..900) 안에 확실히 든다.
     *
     * # 오라클 — outcome 집합
     *
     * Robolectric 텍스트 measurement 퇴화(R52, 클래스 KDoc "신호 수립 사다리" 절)로 `hitTestText`
     * 가 어느 glyph 를 겨눠도 `charOffset` 이 문단 끝으로 clamp 되는 등 정확한 outcome 을 미리
     * 못박을 수 없으므로, 오라클은 특정 outcome 을 강제하지 않고 **page hit 성공을 뜻하는 outcome
     * 집합**(`WordAbsentCaretPlaced`/`WordSelected`) 위에서 분기해 각각의 메뉴 종류를 확인한다 —
     * 좌표가 어긋나 step 2 가 `Empty` 로 떨어지면(Timeout no-op) `lastOutcome` 이 이 집합 밖에
     * 남아 그 실측값이 실패 메시지에 실린다("D18 미구현"과 "좌표 불일치"를 구별).
     */
    @Test
    fun `E2E-X1-b real long-press on selected shape with menu deselects and selects word or caret (D18, G8-b′)`() {
        val shapeId = ElementId.generate()
        PageNavigationGuardHarness.startTestKoin(documentWithParagraphAndShape(shapeId))
        val host = RecordingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val shapeViewModel = resolveShapeViewModel(store)

        shapeViewModel.selectShape(shapeId)
        shapeViewModel.transformController.requestContextMenu(shapeId)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — shape 가 선택돼야 한다")
            .that(shapeViewModel.selectedShapeId.value).isEqualTo(shapeId)
        assertWithMessage("사전조건 — element 메뉴 신호가 성립해야 한다")
            .that(shapeViewModel.transformController.contextMenuRequest.value).isNotNull()

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val downPoint = Offset(
            PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + 200f,
            PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 200f
        )
        composeTestRule.mainContentRootNode().performTouchInput {
            down(downPoint)
        }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()
        // up() 위생 — long-press 유지 드래그에서 Timeout 이 WordSelected 귀결이면 손을 떼지 않는 한 드래그
        // arm 이 남는다(이 하네스는 실 텍스트 측정이라 WordAbsentCaretPlaced 로 귀결되는 편이나,
        // 관측 집합에 WordSelected 도 열려 있어 arm 잔류를 안전하게 정리한다).
        composeTestRule.mainContentRootNode().performTouchInput { up() }
        composeTestRule.waitForIdle()

        val lastOutcome = editorViewModel.lastOutcome.value
        assertWithMessage(
            "long-press 가 page hit 성공으로 SelectWordAt 을 엔진까지 통과시켜야 한다 — 실측 lastOutcome=$lastOutcome"
        ).that(lastOutcome).isAnyOf(ExecutionOutcome.WordAbsentCaretPlaced, ExecutionOutcome.WordSelected)

        assertWithMessage("element 선택 중 long-press 는 element 선택을 해제해야 한다")
            .that(shapeViewModel.selectedShapeId.value).isNull()
        assertWithMessage("deselect() 가 element 메뉴 신호도 함께 소거해야 한다(단일 소유자)")
            .that(shapeViewModel.transformController.contextMenuRequest.value).isNull()

        when (lastOutcome) {
            ExecutionOutcome.WordAbsentCaretPlaced ->
                assertWithMessage("글자 없는 page 안 지점 — Caret 메뉴가 승계돼야 한다(D2=C, P92)")
                    .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Caret)
            ExecutionOutcome.WordSelected ->
                assertWithMessage("글자 위 — 단어 선택 메뉴가 성립해야 한다(P60 무간섭 — element 신호가 먼저 null)")
                    .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
            else -> error("unreachable — 위 isAnyOf 단언이 먼저 실패한다")
        }
    }

    /**
     * G-back(D25=A) — 메뉴 표출 중 back 입력이 [EditorScreen] 의 `BackHandler`(T1)를 거쳐
     * selection collapse + 메뉴 신호 소거를 성립시키는지 확인한다.
     * `activity.onBackPressedDispatcher.onBackPressed()` 직접 호출은 `BackHandler` 가 등록하는
     * 그 dispatcher 를 그대로 구동하므로, 시스템 window 의 실 back 키 이벤트 라우팅이 필요한
     * [TextSelectionScreenWiringTest] 의 배제 사유(Robolectric window plumbing 비결정성)와는
     * 다른 경로다.
     */
    @Test
    fun `G-back back press while menu shown collapses selection and clears request`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.waitForIdle()

        assertWithMessage(
            "BackHandler 가 back 을 소비해야 한다(finish 로 떨어지면 ON_PAUSE 관측자가 같은 상태를 만든다)"
        ).that(composeTestRule.activity.isFinishing).isFalse()
        assertWithMessage("back 이 selection 을 collapse 해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        assertWithMessage("back 이 메뉴 신호를 소거해야 한다")
            .that(editorViewModel.textContextMenu.request.value).isNull()
    }

    // E2E-D1(dismiss 축 스파이크, 1 회 한정) — Selection 메뉴 표출 상태에서 메인 콘텐츠
    //   root(Popup 은 Robolectric 이 별도 root 로 보고해 `isRoot()` 로 구분) 하단 모서리를 tap 해
    //   `onDismissRequest` 라우팅 여부를 확인했다. **불성립을 직접 관측**했다 — 신호(`request.value`)
    //   가 `Selection` 으로 남았다(관측: `AssertionErrorWithFacts: expected: null but was: Selection`).
    //   팝업 자체 dismiss 결선은 설계상 소거 경로가 아니다(dismissOnClickOutside=false); 밖 tap
    //   소거는 입력 어댑터 경로의 몫이다.

    /**
     * G21 — E2E-H1(실 호스팅, 세로 오라클). [documentWithTwoParagraphs] 위에서 사다리 A 로
     * p1 전체("page1", `[0,5)`)를 선택한 뒤, 실 [com.starpiece.docunote.presentation.compose.screens.layers.SelectionHandleLayer]
     * end 핸들 원 중심을 실 좌표로 down 하고 한 줄 높이만큼 아래로 드래그해 선택을
     * p2("second")까지 문단 전이시킨다 — 어댑터 결선(`SelectionHandleGrab`/`SelectionDragTo`)
     * 자체는 [com.starpiece.docunote.presentation.compose.screens.layers.SelectionHandleDragAdapterTest]
     * 가 이미 봉인했고, 이 테스트는 실 [EditorScreen] 호스팅에서 그 결선이 실제로 도달함(hit
     * 판정 → 어댑터 dispatch → VM 반영 → 하이라이트/메뉴 재렌더 → 클립보드 host)을 종단으로
     * 확인한다.
     *
     * # 좌표 유도(오라클이 아니다 — 실 프로덕션 [com.starpiece.docunote.domain.layout.LayoutEngine]
     * 로 "핸들이 실제로 그려질 위치"를 구하는 준비 단계다)
     *
     * [PageNavigationGuardHarness.startTestKoin] 이 조립한 production Koin 그래프에서
     * `LayoutEngine`/`AndroidTextMeasurement`/`ILineBreaker` 를 `ViewModelModule` 과 동일한
     * 인자로 재해상(factory — 매 `get()` 신규 인스턴스지만 순수 함수라 [editorViewModel] 이
     * 내부에 쥔 인스턴스와 산출이 같다)해 [documentWithTwoParagraphs] 의 두 문단 selection
     * bounds 를 직접 질의한 1 회성 실측이다(임시 프로브, 이 KDoc 에 관측값만 남긴다):
     * ```
     * p1[0,5) rect = RectEMU(left=0, top=0, right=63500, bottom=177800)       // 5 글자 × 12,700 EMU(정준 72f, LEGACY 1px/글자)
     * p2[0,6) rect = RectEMU(left=0, top=177800, right=76200, bottom=355600)  // 6 글자 × 12,700 EMU, 한 줄 아래
     * contentAnchorRoot = (380, 222)                                          // fitScale=1.0(아래 재확인)
     * ```
     * [com.starpiece.docunote.presentation.compose.screens.model.selectionHandleAnchors] ·
     * [com.starpiece.docunote.presentation.compose.screens.model.selectionHandleCircleCenter]
     * (size=25px, density=1.0)를 그대로 적용하면 end 핸들 원 중심(content px) =
     * `(63500/5715+12.5, 177800/5715+12.5)` = `(23.611, 43.61)`, root 좌표 =
     * `contentAnchorRoot + 그 값` = `(403.611, 265.61)`. 한 줄 높이 = `177800/5715` = `31.11px`
     * (p1 rect 의 top/bottom 차 — p2 rect 가 그 정확히 두 배 아래에서 시작함으로 재검증됨).
     * 드래그의 실제 hit-test 목표점은 어댑터의 grab-offset 보정(`focusRef` 기준, 원 중심
     * 기준이 아니다 — [SelectionHandleDragAdapterTest] KDoc)을 거치므로 한 줄만큼의 이동이
     * p2 행 중앙 부근에 안착한다(p1 행 중앙 → p2 행 중앙, 대칭 산식).
     *
     * # pre-fix RED
     *
     * `resolveHit` 에 핸들 hit 판정(step1.5)이 없는 구현에서는 이 down 좌표가 `Text` 로
     * 해상되고 이후 이동이 `Panning`(viewport pan)으로 처리됐다 — selection 이 `[0,5)`에
     * 불변으로 남고 `TransformState` 만 바뀐다. `resolveHit` 의 `resolveSelectionHandle` 호출
     * (step1.5)을 임시 비활성화한 프로브로 E2E-H1·H2·H3 세 케이스가 함께 RED 로 떨어짐을
     * 실측·복원했다(어댑터 단위의 같은 결선은 [SelectionHandleDragAdapterTest] KDoc 이 별도로
     * pre-fix RED 를 실측했다).
     *
     * # 인접 안전 대조 leg
     *
     * 핸들에서 100px 이상 떨어진 순수 페이지 본문을 down 하면 여전히 pan 으로 해상돼 selection
     * 이 불변이다 — [selectionHandleDrag_awayFromHandle_pansInsteadOfExtendingSelection].
     *
     * # 클립보드 오라클 순서
     *
     * `editorViewModel.selectedFragment()?.plainText()` 단언은 COPY 클릭 **이전**에 둔다 — [EditorScreen] 의
     * `onTextContextMenuAction` 은 `onCopyAction()` 직후 조건 없이
     * `editorViewModel.collapseSelectionIfActive()` 를 호출하므로([E2E-S3] 가 이미 확인),
     * 클릭 이후에는 selection 이 이미 collapse 되어 `selectedFragment()` 가 null 로 축퇴한다.
     * 드래그가 실제로 두 문단 텍스트 전체를 선택했는지는 클릭 전 시점에만 의미 있는 오라클이다.
     */
    @Test
    fun `E2E-H1 end handle drag one line down crosses into next paragraph and copies both`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)

        // 문단 id 는 [PageNavigationGuardHarness.hostEditor] 가 실 [EditorScreenHost] 조립을
        //   완주(로딩 코루틴 반영)한 뒤 [editorViewModel.document] 에서 읽는다 — `resolveEditorViewModel`
        //   직후는 로딩 placeholder 문서를 볼 수 있어(레이스), 그 시점에 캡처한 id 는 실제
        //   dispatch 가 반영하는 문서의 id 와 어긋난다(최초 시도에서 직접 관측).
        val page = editorViewModel.document.value.pages.first() as PermanentPage
        val p1Id = page.flow.paragraphs[0].id
        val p2Id = page.flow.paragraphs[1].id

        // 프렐류드 tap(y=100, 두 문단 행 아래 빈 영역)이 커서를 임의 문단에 착지시킬 수 있어
        //   [MoveDirection.ParagraphStart] 대신 [MoveDirection.DocumentStart] 로 항상 p1 시작에서
        //   출발한다(관측: tap 착지 문단에 따라 ParagraphStart 가 p2 시작으로도 귀착했다).
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.DocumentStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — p1 전체가 선택돼야 한다")
            .that(editorViewModel.selection.value)
            .isEqualTo(Selection(anchor = Cursor(p1Id, 0), focus = Cursor(p1Id, 5)))

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val contentAnchorX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val contentAnchorY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val endHandleCenter = Offset(contentAnchorX + 23.611f, contentAnchorY + 43.61f)
        val lineHeightPx = 31.11f

        // grabOffset 은 down 위치 자체를 기준으로 고정된다([TextSelectionGestureSession.downPx],
        //   editor Spec §24.9) — grab 이 어느 이동 프레임에서 성립하든 target
        //   은 항상 `focusRef + (이 down 이후 누적 이동량)` 이 되므로, slop 초과와 목표 이동을
        //   한 번의 이동에 함께 실어도 된다.
        composeTestRule.mainContentRootNode().performTouchInput {
            down(endHandleCenter)
            moveBy(Offset(0f, lineHeightPx))
            up()
        }
        composeTestRule.waitForIdle()

        val selection = editorViewModel.selection.value
        assertWithMessage("anchor 는 p1 시작에 그대로 있어야 한다 — 실측 selection=$selection")
            .that(selection.anchor).isEqualTo(Cursor(p1Id, 0))
        assertWithMessage("focus 는 문단 전이로 p2 로 넘어가야 한다 — 실측 selection=$selection")
            .that(selection.focus.paragraphId).isEqualTo(p2Id)
        assertWithMessage("드래그 사슬이 Success 로 종단해야 한다")
            .that(editorViewModel.lastOutcome.value).isEqualTo(ExecutionOutcome.Success)
        assertWithMessage("비-collapsed selection 파생으로 Selection 신호가 서야 한다")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
        assertWithMessage("확장된 선택이 두 문단 텍스트 전체를 포괄해야 한다(줄바꿈 포함)")
            .that(editorViewModel.selectedFragment()?.plainText()).isEqualTo("page1\nsecond")

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertThat(host.copyCalls).isEqualTo(1)
        assertWithMessage("host 가 그 EditorViewModel 인스턴스를 받아야 한다")
            .that(host.lastViewModel).isSameInstanceAs(editorViewModel)
    }

    /**
     * [E2E-H1] 인접 안전 대조 leg — 핸들에서 100px 이상 떨어진 페이지 본문을 down 하면
     * 여전히 pan 으로 해상되어 selection 이 불변이다(핸들 hit 판정이 오탐 없이 좁게 걸림을
     * 확인한다 — hit 판정이 어디서든 걸리는 회귀라면 이 leg 가 RED 로 드러난다).
     */
    @Test
    fun `selectionHandleDrag_awayFromHandle_pansInsteadOfExtendingSelection`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)
        // [E2E-H1] 과 동형 사유(DocumentStart) — 프렐류드 tap 착지 문단과 무관하게 p1 에서
        //   출발해야 "before" 가 결정론적이다.
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.DocumentStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        composeTestRule.waitForIdle()
        val before = editorViewModel.selection.value

        val contentAnchorX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val contentAnchorY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        // end 핸들(content px 23.611,43.6)에서 (100,100) 만큼 떨어진 순수 본문 지점.
        val awayPoint = Offset(contentAnchorX + 123.611f, contentAnchorY + 143.6f)

        composeTestRule.mainContentRootNode().performTouchInput {
            down(awayPoint)
            moveBy(Offset(0f, 31.11f))
            up()
        }
        composeTestRule.waitForIdle()

        assertWithMessage("핸들 밖 down 은 pan 으로 해상돼 selection 이 불변이어야 한다")
            .that(editorViewModel.selection.value).isEqualTo(before)
    }

    /**
     * G26 — ADR-0114 8항(editor Spec §24.4 게이트 8항, [EditorCanvas] `!currentSelectionDragActive`)
     * 종단. [documentWithTwoParagraphs] 위에서 [E2E-H1] 과 동일하게 p1 전체를 선택해 메뉴가
     * 표출된 상태를 확립한 뒤, end 핸들을 잡아 끄는 동안(release 전) 메뉴가 사라지고 release
     * 뒤에는 새 범위로 다시 표출됨을 확인한다 — 정상 release 경로(`PointerUp` →
     * `SelectionDragEnd` → [endSelectionDrag]) 의 신호 하강과 메뉴 복귀를 실 호스팅으로 검증한다.
     * try/finally 취소 경로(모드 전환으로 코루틴이 취소될 때 finally 가 신호를 내리는 것)는
     * [SelectionHandleDragAdapterTest] 의 모드 전환 취소 leg 가 담당한다.
     *
     * 변이 근거 — [EditorCanvas] 메뉴 게이트의 `&& !currentSelectionDragActive` 항을 제거하면
     * 드래그 중 프레임에도 COPY_ITEM 이 표출돼 `assertDoesNotExist` 가 RED 다.
     */
    @Test
    fun `G26 text context menu hides while a handle drag is in progress and reappears on release`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)

        val page = editorViewModel.document.value.pages.first() as PermanentPage
        val p1Id = page.flow.paragraphs[0].id

        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.DocumentStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — p1 전체가 선택돼야 한다")
            .that(editorViewModel.selection.value)
            .isEqualTo(Selection(anchor = Cursor(p1Id, 0), focus = Cursor(p1Id, 5)))
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM)
            .assertIsDisplayed()

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val contentAnchorX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val contentAnchorY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val endHandleCenter = Offset(contentAnchorX + 23.611f, contentAnchorY + 43.61f)
        val lineHeightPx = 31.11f

        composeTestRule.mainContentRootNode().performTouchInput {
            down(endHandleCenter)
            moveBy(Offset(0f, lineHeightPx))
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM)
            .assertDoesNotExist()

        composeTestRule.mainContentRootNode().performTouchInput {
            up()
        }
        composeTestRule.waitForIdle()

        assertWithMessage("release 뒤 selection 이 여전히 비-collapsed 여야 메뉴 복귀를 판별할 수 있다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM)
            .assertIsDisplayed()
    }

    /**
     * G22 — E2E-H2(시작 핸들, 역할 교환). [documentWithTwoParagraphs] 위에서 p2 전체
     * (`[0,6)`)를 선택한 뒤 start 핸들을 한 줄 위로 드래그해 p1 으로 넘긴다. start 핸들을
     * grab 하면 [EditorCommand.AlignSelectionFocus](Start)가 anchor/focus 를 교환한다 —
     * 원래 anchor(=p2,0, 이미 "start" 위치)를 잡았으므로 원래 focus(p2,6)가 새 anchor 로
     * 고정되고, 원래 anchor(p2,0)가 새 focus 로 드래그 대상이 된다(역할 정렬 명령 자체의 계약).
     * 드래그 종료
     * 뒤 실 Shift+→ 로 focus 를 1 문자 더 전진시켜 anchor 가 그대로 고정돼 있음을
     * 재확인한다([E2E-S8] 과 동형 키 사슬).
     *
     * # 좌표 유도 — [E2E-H1] KDoc 의 관측을 그대로 이어쓴다.
     * ```
     * p2[0,6) rect = RectEMU(left=0, top=177800, right=76200, bottom=355600)  // 6 글자 × 12,700 EMU(정준 72f, LEGACY 1px/글자)
     * ```
     * start 핸들 원 중심(content px) = `(0/5715-12.5, 355600/5715+12.5)` = `(-12.5, 74.72)`,
     * root = `(367.5, 296.72)`. grabOffset 이 down 위치 자체를 기준으로 고정되므로([E2E-H1]
     * KDoc) [E2E-H1] 과 동형으로 down 뒤 단일 이동만으로 목표 순증분을 싣는다.
     *
     * grab 오프셋 보정 목표 좌표는 `startFocusRef + (0, -한 줄 높이)` = 실 `LayoutEngine.hitTestText`
     * 프로브(x=0)로 `y=88900`(p1 행 중앙 부근)이 `(paragraphIndex=0, charOffset=0)`으로
     * 해상됨을 확인했다 — x=0 은 좌측 경계라 [E2E-H1]의 x=63500(문자 폭 전체, 정준 72f 측정) clamp 와 달리
     * 모호함 없이 문단 시작으로 해상된다.
     */
    @Test
    fun `E2E-H2 start handle drag one line up crosses into previous paragraph and swaps roles`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)

        val page = editorViewModel.document.value.pages.first() as PermanentPage
        val p1Id = page.flow.paragraphs[0].id
        val p2Id = page.flow.paragraphs[1].id

        // p2 시작으로 커서를 옮긴다 — DocumentEnd(p2 끝) → ParagraphEnd 소유 문단의 시작.
        //   프렐류드 tap 착지 문단과 무관하게 항상 p2 에서 결정론적으로 출발한다([E2E-H1] 과
        //   동형 사유).
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.DocumentEnd, MoveGranularity.Character))
        )
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(6) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — p2 전체가 선택돼야 한다")
            .that(editorViewModel.selection.value)
            .isEqualTo(Selection(anchor = Cursor(p2Id, 0), focus = Cursor(p2Id, 6)))

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val contentAnchorX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val contentAnchorY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val startHandleCenter = Offset(contentAnchorX - 12.5f, contentAnchorY + 74.72f)
        val lineHeightPx = 31.11f

        composeTestRule.mainContentRootNode().performTouchInput {
            down(startHandleCenter)
            moveBy(Offset(0f, -lineHeightPx))
            up()
        }
        composeTestRule.waitForIdle()

        val afterDrag = editorViewModel.selection.value
        assertWithMessage("anchor 는 원래 focus(p2,6)로 교환돼야 한다 — 실측 selection=$afterDrag")
            .that(afterDrag.anchor).isEqualTo(Cursor(p2Id, 6))
        assertWithMessage("focus 는 문단 전이로 p1 로 넘어가야 한다 — 실측 selection=$afterDrag")
            .that(afterDrag.focus.paragraphId).isEqualTo(p1Id)
        assertWithMessage("드래그 사슬이 Success 로 종단해야 한다")
            .that(editorViewModel.lastOutcome.value).isEqualTo(ExecutionOutcome.Success)

        val imeFieldNode = composeTestRule.onNode(isFocused() and hasSetTextAction())
        imeFieldNode.performKeyPress(
            keyDown(NativeKeyEvent.KEYCODE_DPAD_RIGHT, metaState = NativeKeyEvent.META_SHIFT_ON)
        )
        composeTestRule.waitForIdle()

        val afterShift = editorViewModel.selection.value
        assertWithMessage("Shift+→ 뒤에도 anchor 는 그대로 고정돼 있어야 한다 — 실측 selection=$afterShift")
            .that(afterShift.anchor).isEqualTo(Cursor(p2Id, 6))
        assertWithMessage("Shift+→ 는 focus 를 같은 문단 안에서 1 문자 전진시켜야 한다")
            .that(afterShift.focus).isEqualTo(Cursor(p1Id, afterDrag.focus.charOffset + 1))
    }

    /**
     * G23 — E2E-H3(교차, 핸들 교차를 허용하는 정책). [documentWithTwoParagraphs] 위에서 p2
     * 전체(`[0,6)`)를 선택한 뒤 **end** 핸들을 위로 두 줄만큼 드래그해 p1 으로 넘긴다. end
     * 핸들은 이미 focus 위치라 [EditorCommand.AlignSelectionFocus](End)가 no-op("이미 focus"
     * 분기)이고 anchor(p2,0)는 그대로 고정된 채 focus 가 anchor **보다 앞선 문단**으로
     * 건너간다 — anchor/focus 교환 없이 focus < anchor(Document 순서)가 되는, 핸들 교차를
     * 허용하는 정책의 케이스다(G22 의 "핸들 자체의 역할 교환"과 다른 축).
     *
     * 두 줄 이동(한 줄이 아니라)은 목표 지점을 p1 행 중앙보다 위로 확실히 밀어 올려, 교차가
     * "행 경계 바로 근처"의 우연이 아니라 분명하게 반대편 문단에 안착함을 보인다. 이동은
     * 실 손가락 드래그처럼 여러 작은 `moveBy` 프레임으로 나눈다 — `hitTestText` 는 페이지
     * 밖(음수 y)이면 **clamp 가 아니라 null** 을 반환함을 직접 확인했고(프로브 실측),
     * `executeSelectionDragFrame` 은 `hit == null` 프레임에서 dispatch 를 생략할 뿐 이전
     * selection 을 되돌리지 않으므로, 한 번에 두 줄을 다 넘기지 않고 프레임을 잘게 쪼개면
     * "p1 안에 안착한 마지막 유효 프레임"에서 자연히 멈춘다(마지막 한두 프레임은 게이트
     * 밖으로 넘어가 no-op 이지만 그 직전 프레임이 이미 p1 에 안착시켰다).
     */
    @Test
    fun `E2E-H3 end handle drag two lines up crosses past anchor into previous paragraph`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)

        val page = editorViewModel.document.value.pages.first() as PermanentPage
        val p1Id = page.flow.paragraphs[0].id
        val p2Id = page.flow.paragraphs[1].id

        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.DocumentEnd, MoveGranularity.Character))
        )
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(6) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — p2 전체가 선택돼야 한다")
            .that(editorViewModel.selection.value)
            .isEqualTo(Selection(anchor = Cursor(p2Id, 0), focus = Cursor(p2Id, 6)))

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val contentAnchorX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val contentAnchorY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val endHandleCenter = Offset(contentAnchorX + 25.833f, contentAnchorY + 74.72f)
        // 두 줄(62.22px)을 7 개 소프레임(각 8.89px)으로 나눠 실 드래그의 연속 이동을
        //   흉내낸다 — down 이후 누적 -62.23px 에 도달하는 동안 중간 프레임들이 p1 안에
        //   안착시키고, 마지막 한두 프레임만 게이트 밖(음수 y)으로 넘어가 no-op 된다(위 KDoc
        //   실측 근거 — grabOffset 은 down 위치 기준으로 고정되므로 slop 초과분을 별도
        //   프레임으로 뗄 필요가 없다).
        composeTestRule.mainContentRootNode().performTouchInput {
            down(endHandleCenter)
            repeat(7) { moveBy(Offset(0f, -8.89f)) }
            up()
        }
        composeTestRule.waitForIdle()

        val selection = editorViewModel.selection.value
        assertWithMessage("anchor 는 p2 시작에 교환 없이 그대로 있어야 한다(핸들 교차 허용) — 실측 selection=$selection")
            .that(selection.anchor).isEqualTo(Cursor(p2Id, 0))
        assertWithMessage("focus 는 anchor 보다 앞선 p1 으로 건너가야 한다 — 실측 selection=$selection")
            .that(selection.focus.paragraphId).isEqualTo(p1Id)
        assertWithMessage("교차 후에도 selection 은 비-collapsed 여야 한다")
            .that(selection.isCollapsed).isFalse()
        assertWithMessage("드래그 사슬이 Success 로 종단해야 한다")
            .that(editorViewModel.lastOutcome.value).isEqualTo(ExecutionOutcome.Success)
        assertWithMessage("교차 드래그가 끝난 뒤 텍스트 메뉴 신호가 null 로 영구화되지 않아야 한다(up 뒤 Selection)")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
    }

    /**
     * E2E-H4 — 가장자리 자동 스크롤의 실 호스팅 종단. end 핸들을 잡아 뷰포트 하단 밴드
     * 안에 정지시키면 tick 마다 뷰포트가 pan 되고 정지 손가락 아래로 선택이 계속 자란다
     * (renderer Spec §22, ADR-0117). 어댑터 단위 결선(tick 래퍼·Δt 적분·armed-by-exit·문서 끝
     * clamp)은 [TextSelectionEdgeScrollGuardTest] 가 mock VM 위에서 봉인했고, 이 leg 은 실
     * [EditorScreen] 조립에서 그 결선이 실제 [EditorCanvas] 의 transform write 와 실 VM 의
     * 문단 전이까지 도달함을 확인한다.
     *
     * # 조립 — [PageNavigationGuardHarness.buildOverflowingDocument]
     *
     * 60 단락 단일 PermanentPage(+ 오버플로 자식) 위에서 세 번째 단락 전체를 선택하고 실
     * LayoutEngine 재질의로 end 핸들 원 중심(마지막 rect 우하단 + 12.5px)을 구한다 — 핸들은
     * 뷰포트 상단 근처(밴드 밖)라 grab 프레임에서 곧바로 armed 된다. 첫 이동은 수평 40px
     * (슬롭 초과·문단 끝 clamp 라 선택 불변)이고, 그 뒤 포인터를 뷰포트 바닥에서 10px 위로
     * 옮겨 밴드에 진입시킨다(진입 프레임은 스텝 0·타이머 기동).
     *
     * # 가상 시계 규약(클래스 KDoc 의 환경 함정 ②)
     *
     * tick write 는 [EditorCanvas] 의 recomposition 을 만들므로 autoAdvance 상태의 `waitForIdle`
     * 은 문서 끝 clamp 까지 tick 을 계속 굴릴 수 있다. 그래서 밴드 진입 **전에**
     * `mainClock.autoAdvance = false` 로 전환하고, `advanceTimeBy(80)` 으로 tick 을 정확히
     * 10 회 굴린 뒤 `up()` 으로 드래그를 끝내고 나서야 autoAdvance 를 되돌려 프레임을 흘린다
     * (`up()` 은 이벤트 시각을 전진시키지 않아 추가 tick 이 없다 — compose-ui-test 1.7.3
     * `InputDispatcher.enqueueTouchUp` 은 `advanceEventTime` 을 거치지 않는다).
     *
     * # 리터럴 오라클(수기 — `TextSelectionEdgeScroll` 심볼로 산출하지 않는다)
     *
     * 밴드 48px, 바닥까지 10px: penetration = 38/48 = 0.7917, 속도 = 300 + 1200 × 0.7917 =
     * 1250 px/s(density 1), tick 당 dt 8ms(하네스가 `LocalUptimeClock` 에 `mainClock` 을 provide
     * 하므로 tick 의 Δt 시각과 이벤트 시각이 같은 가상 축 — 타임아웃이 정확히 8ms 간격으로
     * 재개된다) → 10px, 10 tick = **100px**. 세로 오라클(문단 단위)은
     * tick 뒤 focus 문단 index 가 밴드 진입 프레임의 focus 문단 index 보다 뒤임이다(같은
     * PermanentPage 의 뒤 단락 — 정지 손가락에서 선택이 자란다).
     *
     * # 인접 안전 대조(같은 테스트 안)
     *
     * 밴드 밖 정지 상태에서 같은 `advanceTimeBy(80)` 을 먼저 굴려 `edgeScroll` 스텝 0 ·
     * rootY 불변을 확인한다 — tick 은 밴드 안에서만 돈다.
     *
     * # pre-fix RED(두 축 모두 실측)
     *
     * - tick 래퍼 부재(`shouldTick` 을 항상 false 로 되돌린 프로브): `edgeScroll` 로그 0 → "tick 이
     *   정확히 10 회" 단언 RED(`expected 10 but was 0`).
     * - write 미도달(`applyViewportAction` 호출만 건너뛴 프로브): tick 은 10 회 돌지만 rootY 가
     *   진입 위치 그대로 → "진입 rootY − 100" 리터럴 단언 RED. 복원 뒤 GREEN.
     */
    @Test
    fun `E2E-H4 end handle held in the bottom edge band auto-scrolls the viewport and keeps extending the selection`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildOverflowingDocument())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)

        val loaded = editorViewModel.document.value
        val page0 = loaded.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocument 가 오버플로 자식을 만들지 못했다(자식 수=${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()
        // 진입 배치 = 첫 page 세로 중앙: scale 1 에서 offsetY = (900 − viewportH)/2 → rootY = viewportTop − offsetY.
        val rootYEntry = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val expectedEntryRootY =
            viewportRect.top - (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f
        assertWithMessage("전제 — 초기 배치가 첫 page 세로 중앙이 아니다(rootY=$rootYEntry, 기대=$expectedEntryRootY)")
            .that(rootYEntry.toDouble()).isWithin(1.0).of(expectedEntryRootY.toDouble())

        val startIndex = 2
        val paragraph = page0.flow.paragraphs[startIndex]
        val length = paragraph.textLength()
        val anchorCursor = Cursor(paragraph.id, 0)
        val focusCursor = Cursor(paragraph.id, length)
        editorViewModel.setDocument(loaded, focusCursor, Selection(anchor = anchorCursor, focus = focusCursor))
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 세 번째 단락 전체가 선택돼야 한다")
            .that(editorViewModel.selection.value)
            .isEqualTo(Selection(anchor = anchorCursor, focus = focusCursor))
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()

        // end 핸들 원 중심 — 실 LayoutEngine 재질의(좌표 유도, 오라클 아님).
        val fragments = scopedLayoutEngine().resolveSelectionBounds(loaded, paragraph.id, 0, paragraph.id, length)
        assertWithMessage("전제 — 단락 전체 선택의 fragment 가 정확히 1개여야 한다(실측=$fragments)")
            .that(fragments).hasSize(1)
        assertWithMessage("전제 — 세 번째 단락은 PermanentPage 본체에 있어야 한다(pageTop 0)")
            .that(fragments.single().pageId).isEqualTo(page0.id)
        val lastRect = fragments.single().rects.last()
        val pageLeftX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val endHandleCenter = Offset(
            x = pageLeftX + emuToPx(lastRect.right) + HANDLE_RADIUS_PX,
            y = rootYEntry + emuToPx(lastRect.bottom) + HANDLE_RADIUS_PX
        )
        assertWithMessage("전제 — 핸들 원 중심이 상단 밴드 밖이어야 grab 프레임에서 armed 된다(center.y=${endHandleCenter.y})")
            .that(endHandleCenter.y - viewportRect.top).isGreaterThan(EDGE_BAND_PX)

        val mainRoot = composeTestRule.mainContentRootNode()
        mainRoot.performTouchInput {
            down(endHandleCenter)
            moveBy(Offset(SLOP_EXCEED_PX, 0f)) // 슬롭 초과 → grab(밴드 밖 → armed), 문단 끝 clamp 라 선택 불변.
        }
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — end 핸들 grab 이 정확히 1회 성립해야 한다")
            .that(inputLayerLogs().count { it.startsWith("selLifecycle trigger=handleDrag phase=grab") }).isEqualTo(1)
        assertWithMessage("전제 — 문단 끝 clamp 라 첫 이동 뒤에도 선택이 불변이어야 한다")
            .that(editorViewModel.selection.value).isEqualTo(Selection(anchor = anchorCursor, focus = focusCursor))
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()

        // ── 대조: 밴드 밖 정지 — 같은 80ms 를 굴려도 tick 이 없다.
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(80L)
        assertWithMessage("대조 — 밴드 밖 정지에서는 edgeScroll 스텝이 없어야 한다")
            .that(inputLayerLogs().count { it.startsWith("edgeScroll ") }).isEqualTo(0)

        // ── 밴드 진입(바닥에서 10px) — 이 프레임은 스텝 0(타이머 기동).
        val bandPointer = Offset(endHandleCenter.x + SLOP_EXCEED_PX, viewportRect.bottom - 10f)
        mainRoot.performTouchInput { moveTo(bandPointer) }
        assertWithMessage("전제 — 밴드 진입 프레임 자체는 스텝을 내지 않는다")
            .that(inputLayerLogs().count { it.startsWith("edgeScroll ") }).isEqualTo(0)
        val focusAtEntry = editorViewModel.selection.value.focus
        val indexAtEntry = page0.flow.paragraphs.indexOfFirst { it.id == focusAtEntry.paragraphId }
        assertWithMessage("전제 — 밴드 진입 프레임의 focus 는 포인터 행(시작 단락보다 뒤)에 있어야 한다(index=$indexAtEntry)")
            .that(indexAtEntry).isGreaterThan(startIndex)

        // ── tick 10 회(8ms × 10) → release → 프레임을 흘려 write 를 관측한다.
        composeTestRule.mainClock.advanceTimeBy(80L)
        val tickLogs = inputLayerLogs().filter { it.startsWith("edgeScroll ") }
        mainRoot.performTouchInput { up() }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertWithMessage("80ms 동안 tick 이 정확히 10 회 돌아야 한다(실측 로그=$tickLogs)")
            .that(tickLogs).hasSize(10)
        val rootYAfter = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        assertWithMessage(
            "E2E-H4 — 10 회 tick 뒤 뷰포트가 100px(1250px/s × 8ms × 10) 아래로 pan 돼야 한다. rootY 전=" +
                "$rootYEntry, 후=$rootYAfter"
        ).that(rootYAfter.toDouble()).isWithin(1.0).of((rootYEntry - 100f).toDouble())

        val selection = editorViewModel.selection.value
        val indexAfterTicks = page0.flow.paragraphs.indexOfFirst { it.id == selection.focus.paragraphId }
        assertWithMessage("anchor 는 시작 단락 시작에 그대로 있어야 한다 — 실측 selection=$selection")
            .that(selection.anchor).isEqualTo(anchorCursor)
        assertWithMessage(
            "정지 손가락에서 선택이 계속 자라야 한다 — tick 뒤 focus 문단 index($indexAfterTicks) 가 밴드 진입 프레임" +
                "($indexAtEntry) 보다 뒤여야 한다"
        ).that(indexAfterTicks).isGreaterThan(indexAtEntry)
        assertWithMessage("교차·clamp 없이 비-collapsed 로 남아야 한다").that(selection.isCollapsed).isFalse()
        assertWithMessage("드래그 사슬이 Success 로 종단해야 한다")
            .that(editorViewModel.lastOutcome.value).isEqualTo(ExecutionOutcome.Success)
        assertWithMessage("release 뒤 에는 새 범위로 Selection 신호가 서야 한다")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
    }

    /** [E2E-H4] — 하네스 Koin scope 의 실 [LayoutEngine](핸들 좌표 유도 전용, 오라클 산출에 쓰지 않는다). */
    private fun scopedLayoutEngine(): LayoutEngine {
        val scope = GlobalContext.get().getScopeOrNull("editor-${PageNavigationGuardHarness.ITEM_ID}")
            ?: error("전제 — editor scope(editor-${PageNavigationGuardHarness.ITEM_ID}) 를 찾지 못했다")
        return scope.get<EditorDependencies>().layoutEngine
    }

    /** [E2E-H4] — 하네스 dpi(160) 의 EMU→px 환산([PageNavigationGuardHarness.EMU_PER_PX]). */
    private fun emuToPx(emu: Long): Float = emu / PageNavigationGuardHarness.EMU_PER_PX.toFloat()

    /** [E2E-H4] — 어댑터의 `EditorInputLayer` 태그 로그 메시지(ShadowLog). */
    private fun inputLayerLogs(): List<String> = ShadowLog.getLogsForTag("EditorInputLayer").map { it.msg }

    /**
     * E2E-T2 — 더블탭 escalation 의 실 호스팅 종단. 같은 지점을 `click` 으로 두 번 두드리되
     * 사슬 창 안(`doubleTapMinTimeMillis + 10`)의 간격을 둔다 — 둘째 tap 이
     * `GestureContext.tapCount == 2` 로 baking 되어 `TextMultiTap` 이 `SelectTextUnitAt(Sentence)`
     * 를 dispatch 한다.
     *
     * # 오라클 — outcome 집합(글리프 폭 퇴화 수용, [E2E-X1-b] 동형)
     *
     * 클래스 KDoc "신호 수립 사다리" 절의 실측대로 이 environment 의 텍스트 measurement 는
     * 정확한 glyph hit 을 보장하지 않으므로, `TextUnitSelected(Sentence)` /
     * `TextUnitAbsentCaretPlaced(Sentence)` 어느 쪽이 나와도 통과시킨다 — 판별력은 "더블탭이
     * `SelectWordAt`/`MoveCursor` 가 아니라 `Sentence` 단위 경로로 라우팅됐는가"에 있다.
     *
     * # 두 훅 호출 순서의 행위 증거
     *
     * 실 [EditorScreenHost] 는 `onTextSelectionDispatching`/`onTextSelectionDispatched` 콜백을
     * 테스트에 노출하지 않는다(그 결선은 [com.starpiece.docunote.presentation.compose.screens.layers.TextMultiTapRoutingTest]
     * 가 mockk 로 직접 관측한다). 이 실 호스팅 leg 은 그 결선이 실제로 완주함을 IME 세션
     * 활성(`onTextSelectionDispatched` 가 `imeSession.activate` 를 호출해야 도달)으로 간접
     * 확인한다 — `TextLongPress` 와 같은 두 훅을 재사용하는 설계라 세션 활성이
     * 관측되면 `onTextSelectionDispatching`(composing finalize) → dispatch →
     * `onTextSelectionDispatched`(buffer reset·세션 활성) 순서가 깨지지 않았다는 뜻이다.
     *
     * # pre-fix RED
     *
     * escalation 이 결선되지 않아 두 번째 tap 도 `ctx.tapCount == 1` 로 baking 되는 구현에서는
     * `TextTap` 만 산출했다 — `lastOutcome` 이 `Success`(MoveCursor) 로 남아 `isAnyOf` 단언이
     * 실패했다(관측: `expected one of ... but was: Success`). 결선 복원 후 GREEN 전환을 확인했다.
     */
    @Test
    fun `E2E-T2 double tap on the same point routes to sentence selection not a second move cursor`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 100f

        composeTestRule.mainContentRootNode().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.mainClock.advanceTimeBy(doubleTapMinTimeMillis + 10)
        composeTestRule.mainContentRootNode().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.waitForIdle()

        val outcome = editorViewModel.lastOutcome.value
        assertWithMessage(
            "더블탭이 Sentence 단위 경로로 라우팅돼야 한다 — 실측 outcome=$outcome"
        ).that(outcome).isAnyOf(
            ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Sentence),
            ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Sentence)
        )
        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule,
            "더블탭의 onTextSelectionDispatched 가 IME 세션을 활성화해야 한다"
        )
    }

    /**
     * [E2E-T2] 대조 leg — 사슬 창 밖(`doubleTapTimeoutMillis + 1`)의 둘째 tap 은 여전히 단일
     * tap(`MoveCursor`, `Success`)이다.
     */
    @Test
    fun `second tap beyond the chain window on the same point stays a single tap`() {
        PageNavigationGuardHarness.startTestKoin(documentWithTwoParagraphs())
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 100f

        composeTestRule.mainContentRootNode().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)
        composeTestRule.mainContentRootNode().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.waitForIdle()

        assertWithMessage("창 밖 둘째 tap 은 단일 tap(Success) 이어야 한다")
            .that(editorViewModel.lastOutcome.value).isEqualTo(ExecutionOutcome.Success)
    }
}
