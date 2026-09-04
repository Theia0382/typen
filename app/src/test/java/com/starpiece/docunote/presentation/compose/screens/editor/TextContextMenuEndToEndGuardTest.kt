package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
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
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F1 — 텍스트 context menu 의 실 [EditorScreenHost] 종단 가드.
 *
 * AC2(메뉴 표시) 의 종단 조립·오라클을 [PageNavigationGuardHarness.hostEditor] 로 실 화면
 * 호스팅 위에서 확인하고([RecordingTextClipboardHost] 로 host 액션 dispatch 를 직접 관측),
 * D8=B(텍스트/element 메뉴 상호배제) 게이트를 `E2E-X1` 케이스로 봉인한다.
 *
 * # 신호 수립 사다리 — A 로 후퇴 (B0/B 불성립, 실측 채록)
 *
 * editor Spec §24.1 의 실 제스처 경로(long-press → 실 `VIEWPORT_BOX` 태그에 `down` +
 * `mainClock.advanceTimeBy` → [EditorCommand.SelectWordAt] dispatch)로 메뉴 신호를 세우는
 * 사다리 B0, 그리고 그 좌표를 직접 `dispatch` 하는 사다리 B 를 이 클래스 저작 중 각 1회(B0)·
 * 2회(B, 글리프 `[0,1)`·`[1,2)`)씩 시도했다 — 둘 다 **직접 관측으로 불성립**을 확인했다.
 *
 * 근본 원인은 좌표 변환이 아니라 Robolectric 실측 텍스트 measurement 의 퇴화다: 실 `EditorDependencies`
 * 의 `layoutEngine.resolveSelectionBounds`(paragraph "page1", 5자)가 돌려준 전체 폭이
 * `right=28575 EMU`(dpi=160 에서 정확히 5px — 글자당 1px)였고, 그 박스의 정중앙 점을 그대로
 * `layoutEngine.hitTestText` 에 넣어도(좌표 round-trip 을 완전히 우회한 직접 호출) 매번
 * `charOffset=5`(paragraph 끝, clamp)로 귀착했다 — 글리프 `[0,1)`·`[1,2)` 두 위치 모두 동일하게
 * 관측했다. 즉 `resolveSelectionBounds` 가 보고하는 박스와 `hitTestText` 의 실제 hit 판정이
 * 이 environment 에서 서로 다른 폭 기준으로 어긋난다 — 좌표 유도측(이 테스트)의 결함이 아니라
 * 하네스가 로드하는 실 폰트 자산의 Robolectric 실측이 퇴화(문자당 1px)해 벌어지는 환경 한계다.
 *
 * Planning §2.2.2 R34 규약대로 이 불성립은 AC1 ②(long-press 기점 종단)를 승격하지 않는다 — 신호는
 * [establishSelectionMenu](사다리 A, `ExtendSelection` dispatch → selection 파생 관측)/
 * [establishCaretMenu](사다리 A, `applyOutcome` 직접 주입 — Caret 은 정의상 파생 불가)로 세운다.
 * AC1 ②는 실기기 확인으로 남는다(자동 충족 상한 23/28).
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
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class TextContextMenuEndToEndGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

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
        //   아니다(canPaste() 는 remember(textContextMenuRequest, resumeTick) 로 메뉴 신호·ON_RESUME
        //   당 1회만 평가된다).
        assertWithMessage("host.canPaste() 가 화면 조립 시점에 호출돼야 한다")
            .that(host.canPasteCalls).isAtLeast(1)
    }

    /**
     * G10 — `canPaste` 재평가가 `resumeTick`(P72) 에 실제로 의존함을 봉인한다.
     *
     * [establishSelectionMenu] 로 메뉴 신호를 세운 뒤 `composeTestRule.activityRule.scenario`
     * 를 `STARTED` → `RESUMED` 로 왕복시켜 `ON_RESUME` lifecycle 이벤트를 재현하고, 그 결과
     * `host.canPasteCalls` 가 최초 조립 이후 다시 증가하는지 관측한다. 판별력 근거 —
     * `remember(textContextMenuRequest, resumeTick)`(EditorScreen.kt) 에서 `resumeTick` 을
     * key 에서 빼면(P72 이전 형태) `canPaste` 는 메뉴 신호 인스턴스가 그대로인 이 시나리오에서
     * 재평가되지 않아 `canPasteCalls` 가 최초 조립 값에서 멈춘다.
     */
    @Test
    fun `E2E-S2-b canPaste re-evaluates on resume tick`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionMenu(editorViewModel)
        composeTestRule.waitForIdle()
        val callsAfterInitialCompose = host.canPasteCalls
        assertWithMessage("전제 — 메뉴 조립 시점에 canPaste 가 최소 1회 평가돼야 한다")
            .that(callsAfterInitialCompose).isAtLeast(1)

        composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeTestRule.waitForIdle()

        assertWithMessage(
            "resumeTick(P72) 증가로 canPaste 가 재평가돼야 한다 — 재평가가 없으면 이 값이" +
                " $callsAfterInitialCompose 에서 멈춘다"
        ).that(host.canPasteCalls).isGreaterThan(callsAfterInitialCompose)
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

    @Test
    fun `E2E-C1 caret menu shows paste only and disabled without clip`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishCaretMenu(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        // D6 — Caret 메뉴는 클립보드 상태와 무관하게 표출되나(항목 제거 아님), 항목 자체는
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

    @Test
    fun `E2E-X1-b element menu shown first then text long-press still collapses selection`() {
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

    // E2E-D1(dismiss 축 스파이크, Planning §2.2.3, 1 회 한정) — Selection 메뉴 표출 상태에서 메인 콘텐츠
    //   root(Popup 은 Robolectric 이 별도 root 로 보고해 `isRoot()` 로 구분) 하단 모서리를 tap 해
    //   `onDismissRequest` 라우팅 여부를 확인했다. **불성립을 직접 관측**했다 — 신호(`request.value`)
    //   가 `Selection` 으로 남았다(관측: `AssertionErrorWithFacts: expected: null but was: Selection`).
    //   팝업 자체 dismiss 결선은 설계상 소거 경로가 아니다(dismissOnClickOutside=false); 밖 tap
    //   소거는 D15 어댑터 경로(G7)가 봉인한다. 실측 채록은 Stage Worklog 참조.
}
