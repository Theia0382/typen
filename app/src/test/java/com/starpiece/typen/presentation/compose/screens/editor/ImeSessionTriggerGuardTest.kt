package com.starpiece.typen.presentation.compose.screens.editor

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ImageViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.typen.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.typen.presentation.compose.screens.layers.SelectionLayerTestTags
import com.starpiece.typen.presentation.compose.toolbar.LayoutTabTestTags
import com.starpiece.typen.presentation.compose.toolbar.tapPaletteScrimOutsideCard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt

/**
 * IME 세션 활성 축(editor Spec §18.8 전이 표) 비텍스트 트리거·long-press 활성
 * 실호스팅 가드 — 도형 도구 선택(즉시)·element/손글씨/지우개 release·페이지 밖 tap 이
 * 세션을 비활성화하고, long-press 로 `SelectWordAt` 이 dispatch 되면 결과와 무관하게
 * 세션이 활성화됨을 `EditorScreenHost` 실호스팅으로 봉인한다. claim 필드(여백mm) 진입은
 * 활성 세션을 비활성화하는 트리거다(EDITABLE_FIELD_CLAIM) — 비활성 사전에서는 상태를
 * 바꾸지 않는 회귀 대조 leg 다. Popup 앵커·툴바 탭 전환은 세션 상태를 바꾸지 않는
 * 회귀 대조 leg 다.
 *
 * # 오라클
 *
 * [assertSessionActive]/[assertSessionInactive] 는 focus 를 쥔 텍스트 필드가 정확히 1개임을 먼저
 * 고정한 뒤 그 노드의 `SetText` 액션 유무로 세션을 판정한다 — focus 소유자가 사라져도 참이 되는
 * "SetText 노드 없음" 형태의 vacuous 오라클을 피해, focus 상실 회귀와 세션 미종료를 구분한다.
 *
 * @see PageNavigationGuardHarness
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class ImeSessionTriggerGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** [PageNavigationGuardHarness.mainContentRootNode] 위임 — Popup 표출 중 `onRoot()` 모호성 회피. */
    private fun ComposeTestRule.mainContentRootNode(): SemanticsNodeInteraction =
        PageNavigationGuardHarness.mainContentRootNode(this)

    private fun resolveShapeViewModel(store: ViewModelStore): ShapeViewModel =
        store.keys().mapNotNull { key -> store.get(key) as? ShapeViewModel }.singleOrNull()
            ?: error("ViewModelStore 안 ShapeViewModel 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")

    private fun resolveHandwritingViewModel(store: ViewModelStore): HandwritingViewModel =
        store.keys().mapNotNull { key -> store.get(key) as? HandwritingViewModel }.singleOrNull()
            ?: error("ViewModelStore 안 HandwritingViewModel 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")

    private fun resolveImageViewModel(store: ViewModelStore): ImageViewModel =
        store.keys().mapNotNull { key -> store.get(key) as? ImageViewModel }.singleOrNull()
            ?: error("ViewModelStore 안 ImageViewModel 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")

    /** [PageNavigationGuardHarness.focusedTextFieldNode] 위임 — 세션 오라클은 하네스가 단일 진실 공급원이다(복제는 false-green 통로). */
    private fun focusedTextFieldNode(message: String): SemanticsNode =
        PageNavigationGuardHarness.focusedTextFieldNode(composeTestRule, message)

    /** [PageNavigationGuardHarness.assertSessionActive] 위임 — 세션 오라클은 하네스가 단일 진실 공급원이다(복제는 false-green 통로). */
    private fun assertSessionActive(message: String) =
        PageNavigationGuardHarness.assertSessionActive(composeTestRule, message)

    /** [PageNavigationGuardHarness.assertSessionInactive] 위임 — 세션 오라클은 하네스가 단일 진실 공급원이다(복제는 false-green 통로). */
    private fun assertSessionInactive(message: String) =
        PageNavigationGuardHarness.assertSessionInactive(composeTestRule, message)

    /**
     * [PageNavigationGuardHarness.activateImeSessionByPageTap] 과 같은 좌표를 [mainContentRootNode]
     * 로 주입한다 — 텍스트 필드의 cursor handle Popup 이 `isRoot()` 노드를 하나 더 띄워(21×25px,
     * 첫 문자 입력 전까지 유지 — 실측) `onRoot()`(하네스 원본이 쓰는 형태)가 모호해질 수 있는
     * 호출부를 위한 공용 선택자다. 색상 팔레트 모달 창(전체 화면 크기)이 열린 동안에는 이
     * 헬퍼를 쓰지 않는다 — 면적 최대 선택이 동률로 무너지므로, 그런 호출부는 모달 창을
     * 먼저 닫은 뒤에 이 헬퍼를 쓴다.
     */
    private fun tapDocumentDisambiguatingPopupRoot() {
        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 100f
        composeTestRule.mainContentRootNode().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.waitForIdle()
    }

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

    // ================================================================================
    // T15(a) — 도형 도구 선택(즉시, SHAPE_TOOL) + 토글 해제 leg(비트리거)
    // ================================================================================

    @Test
    fun `T15a shapeTool selection deactivates session immediately, toggle-off leaves it inactive`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15a) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()

        val shapeRadioButtons =
            composeTestRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        shapeRadioButtons.onFirst().performClick()
        composeTestRule.waitForIdle()

        assertSessionInactive("T15a — 도형 도구 선택 직후 세션이 비활성이어야 한다(SHAPE_TOOL)")
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()

        // 같은 도구 재선택(toggle off, ShapeDrawing → TextInput 복귀) — 세션은 계속 비활성이다
        // (비트리거 회귀 대조 leg — 활성화하는 트리거가 없으므로 전환 자체는 세션에 무관하다).
        shapeRadioButtons.onFirst().performClick()
        composeTestRule.waitForIdle()
        assertSessionInactive("T15a — 도구 토글 해제 뒤에도 세션은 비활성이어야 한다(토글 해제는 비트리거)")
    }

    // ================================================================================
    // T15(b) — element grab(진행 중 유지) → release(ELEMENT_RELEASE) → 페이지 밖 tap(①′ 좌우 회색)
    // ================================================================================

    @Test
    fun `T15b element grab keeps session active mid-drag, release deactivates it, outside tap then deselects while inactive`() {
        val fixture = PageNavigationGuardHarness.buildStaticDocumentWithShape()
        PageNavigationGuardHarness.startTestKoin(fixture.document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val shapeViewModel = resolveShapeViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15b) — 프렐류드 뒤 세션이 활성이어야 한다")

        val pageLeftX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val pageTopY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val downX = pageLeftX + fixture.elementCenterPageLocalPx.x
        val downY = pageTopY + fixture.elementCenterPageLocalPx.y

        // 분할 주입 — down + moveBy(슬롭 초과) + waitForIdle 로 중간 프레임을 확보해 grab
        // 진행 중(release 전) 세션 유지를 관측한 뒤, 별도 호출로 up 을 주입한다.
        composeTestRule.onRoot().performTouchInput { down(Offset(downX, downY)) }
        composeTestRule.onRoot().performTouchInput { moveBy(Offset(60f, 60f)) }
        composeTestRule.waitForIdle()

        assertSessionActive("T15b — element grab 진행 중(release 전)에는 세션이 활성 상태로 유지돼야 한다")
        assertWithMessage("전제 — element grab 진행 중 도형이 선택돼야 한다")
            .that(shapeViewModel.selectedShapeId.value).isEqualTo(fixture.shapeId)

        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertSessionInactive("T15b — element release 직후 세션이 비활성이어야 한다(ELEMENT_RELEASE)")
        assertWithMessage("전제 — release 뒤에도 element 선택은 유지돼야 한다(SELECTED 로 복귀, 해제 아님)")
            .that(shapeViewModel.selectedShapeId.value).isEqualTo(fixture.shapeId)

        // ①′ 갈래 — 선택된 element 가 있는 채로 페이지 사각형 밖(우 회색) tap 하면 선택이
        //   해제되고, 세션은 계속 비활성이다(`GestureActionRouter` 의 deselect).
        val touchX = pageLeftX + PageNavigationGuardHarness.PAGE_WIDTH_PX + 30f
        val touchY = pageTopY + 100f
        composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.waitForIdle()

        assertWithMessage("T15b — 페이지 밖 tap 이 선택된 element 를 해제해야 한다")
            .that(shapeViewModel.selectedShapeId.value).isNull()
        assertSessionInactive("T15b — 페이지 밖 tap 뒤에도 세션은 비활성이어야 한다")
    }

    // ================================================================================
    // T15(b′) — image element grab(진행 중 유지) → release(ELEMENT_RELEASE) — 트리거 술어의
    //   `selectedImageId` 갈래(shape 갈래 T15b 와 대칭)
    // ================================================================================

    @Test
    fun `T15b-image image element grab keeps session active mid-drag, release deactivates it`() {
        val fixture = PageNavigationGuardHarness.buildStaticDocumentWithImage()
        PageNavigationGuardHarness.startTestKoin(fixture.document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val imageViewModel = resolveImageViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15b-image) — 프렐류드 뒤 세션이 활성이어야 한다")

        val pageLeftX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val pageTopY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val downX = pageLeftX + fixture.elementCenterPageLocalPx.x
        val downY = pageTopY + fixture.elementCenterPageLocalPx.y

        composeTestRule.onRoot().performTouchInput { down(Offset(downX, downY)) }
        composeTestRule.onRoot().performTouchInput { moveBy(Offset(60f, 60f)) }
        composeTestRule.waitForIdle()

        assertSessionActive("T15b-image — image grab 진행 중(release 전)에는 세션이 활성 상태로 유지돼야 한다")
        assertWithMessage("전제 — image grab 진행 중 이미지가 선택돼야 한다")
            .that(imageViewModel.selectedImageId.value).isEqualTo(fixture.imageId)

        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertSessionInactive("T15b-image — image release 직후 세션이 비활성이어야 한다(ELEMENT_RELEASE)")
        assertWithMessage("전제 — release 뒤에도 image 선택은 유지돼야 한다(SELECTED 로 복귀, 해제 아님)")
            .that(imageViewModel.selectedImageId.value).isEqualTo(fixture.imageId)
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
    }

    // ================================================================================
    // T15(c) — 펜 스트로크 진행 중 유지 → release(STROKE_RELEASE)
    // ================================================================================

    @Test
    fun `T15c pen stroke keeps session active mid-draw, release deactivates it (STROKE_RELEASE)`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val handwritingViewModel = resolveHandwritingViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15c) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.onNodeWithContentDescription("그리기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("손글씨 입력 모드").performClick()
        composeTestRule.waitForIdle()

        val touchX =
            PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 100f

        composeTestRule.onRoot().performTouchInput { down(Offset(touchX, touchY)) }
        composeTestRule.onRoot().performTouchInput { moveBy(Offset(30f, 0f)) }
        composeTestRule.waitForIdle()

        assertSessionActive("T15c — 스트로크 진행 중(release 전)에는 세션이 활성 상태로 유지돼야 한다")
        assertWithMessage("전제 — 스트로크가 진행 중이어야 한다")
            .that(handwritingViewModel.liveStroke.value).isNotNull()

        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertSessionInactive("T15c — 스트로크 release 직후 세션이 비활성이어야 한다(STROKE_RELEASE)")
    }

    // ================================================================================
    // T15(d) — 지우개 drag 진행 중 유지 → release(ERASER_RELEASE)
    // ================================================================================

    @Test
    fun `T15d eraser drag keeps session active mid-erase, release deactivates it (ERASER_RELEASE)`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val handwritingViewModel = resolveHandwritingViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15d) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.onNodeWithContentDescription("그리기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("손글씨 입력 모드").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("지우개").performClick()
        composeTestRule.waitForIdle()

        val touchX =
            PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 100f

        composeTestRule.onRoot().performTouchInput { down(Offset(touchX, touchY)) }
        composeTestRule.onRoot().performTouchInput { moveBy(Offset(30f, 0f)) }
        composeTestRule.waitForIdle()

        assertSessionActive("T15d — 지우개 drag 진행 중(release 전)에는 세션이 활성 상태로 유지돼야 한다")
        assertWithMessage("전제 — eraserCursor 가 활성이어야 한다")
            .that(handwritingViewModel.eraserCursor.value).isNotNull()

        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertSessionInactive("T15d — 지우개 release 직후 세션이 비활성이어야 한다(ERASER_RELEASE)")
    }

    // ================================================================================
    // T15(h) — 거둔 획 · 커서는 놓음이 아니다 / 한 프레임 안에 놓인 획도 놓음이다
    //   손가락 펜 켬의 손가락 판정이 tap · long-press 로 나 그리던 것을 거두면(withdraw) 세션과 선택은 그대로다 — 같은
    //   gesture 의 tap · long-press 가 켠 세션 · 만든 선택을 비활성 effect 가 다시 거두지 않는다. 놓음(end · cancel ·
    //   clear)은 composition 이 그 사이를 보지 못해도(시작과 놓음이 한 프레임) 세션을 끈다.
    // ================================================================================

    @Test
    fun `T15h withdrawn stroke and eraser cursor keep session and selection, same-frame release still deactivates`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val handwritingViewModel = resolveHandwritingViewModel(store)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val pageId = document.pages.first().id
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.runOnIdle { extendSelectionByWord(editorViewModel) }
        composeTestRule.waitForIdle()
        assertSessionActive("사전조건(T15h) — 프렐류드 뒤 세션이 활성이어야 한다")
        assertWithMessage("사전조건(T15h) — 선택이 펼쳐져 있어야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        // 획 거둠 — 진행 중 획이 composition 에 보인 뒤 거둔다.
        composeTestRule.runOnIdle { handwritingViewModel.startLiveStroke(pageId, StrokePoint(Emu(1_000L), Emu(1_000L), 1f)) }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { handwritingViewModel.withdrawLiveStroke() }
        composeTestRule.waitForIdle()
        assertSessionActive("T15h — 거둔 획은 놓음이 아니어서 세션이 활성으로 남아야 한다")
        assertWithMessage("T15h — 거둔 획은 선택을 접지 않아야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        // 지우개 커서 거둠.
        composeTestRule.runOnIdle { handwritingViewModel.updateEraserCursor(pageId, PointEMU(Emu(1_000L), Emu(1_000L)), Emu(101_600L)) }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { handwritingViewModel.withdrawEraserCursor() }
        composeTestRule.waitForIdle()
        assertSessionActive("T15h — 거둔 지우개 커서는 소멸이 아니어서 세션이 활성으로 남아야 한다")
        assertWithMessage("T15h — 거둔 지우개 커서는 선택을 접지 않아야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        // 대조 — 시작과 손 뗌이 한 프레임(사이에 composition 없음)인 점 하나짜리 획(펜 점찍기 — 점이 모자라 폐기)도 놓음이다.
        composeTestRule.runOnIdle {
            handwritingViewModel.startLiveStroke(pageId, StrokePoint(Emu(1_000L), Emu(1_000L), 1f))
            handwritingViewModel.endLiveStroke(PenType.PEN, color = 0, baseWidth = Pt(2f))
        }
        composeTestRule.waitForIdle()
        assertSessionInactive("T15h — 한 프레임 안에 시작 · 손 뗌된 점 하나짜리 획도 놓음이라 세션이 비활성이어야 한다(STROKE_RELEASE)")
    }

    @Test
    fun `T15i same-frame eraser cursor show and clear deactivates session (ERASER_RELEASE)`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val handwritingViewModel = resolveHandwritingViewModel(store)
        val pageId = document.pages.first().id
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15i) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.runOnIdle {
            handwritingViewModel.updateEraserCursor(pageId, PointEMU(Emu(1_000L), Emu(1_000L)), Emu(101_600L))
            handwritingViewModel.clearEraserCursor()
        }
        composeTestRule.waitForIdle()

        assertSessionInactive("T15i — 한 프레임 안에 보였다 사라진 지우개 커서도 소멸이라 세션이 비활성이어야 한다(ERASER_RELEASE)")
    }

    // ================================================================================
    // T15(e) — claim 필드(여백mm) 진입은 활성 세션을 비활성화한다(EDITABLE_FIELD_CLAIM)
    // ================================================================================

    @Test
    fun `T15e claim field entry deactivates active session, leaves inactive session unchanged`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        // 비활성 사전 — 왕복 뒤에도 비활성이어야 한다(회귀 대조 leg).
        performClaimRoundTrip()
        assertSessionInactive("T15e(비활성 사전) — claim 왕복 뒤 세션은 여전히 비활성이어야 한다")

        // 활성 사전 — claim 획득 순간(editor Spec §18.8 Active→Inactive 표) 세션이 비활성화되고, Done 뒤 reclaim 으로 focus 만
        // 문서 필드로 돌아온다(K1 재상승 증거는 실기기 검증 항목, 이 오라클 밖).
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15e 활성) — 프렐류드 뒤 세션이 활성이어야 한다")
        performClaimRoundTrip()
        assertSessionInactive("T15e(활성 사전) — claim 획득 순간 세션이 비활성화되어야 한다(EDITABLE_FIELD_CLAIM)")
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        composeTestRule.onNodeWithText("좌측").assertIsNotFocused()
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
    }

    private fun performClaimRoundTrip() {
        composeTestRule.onNodeWithContentDescription("레이아웃").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("좌측").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("좌측").assertIsFocused()

        val enterKeyDown = NativeKeyEvent(NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_ENTER)
        composeTestRule.onNodeWithText("좌측").performKeyPress(KeyEvent(enterKeyDown))
        composeTestRule.waitForIdle()
    }

    // ================================================================================
    // T52 — 여백 mm 필드 claim 도 편집형 claim 균일 규칙대로 선택을 보존한다(HEX 한정이 아니다)
    // ================================================================================

    /**
     * T51 · T52 · T54 공용 프렐류드 — LAYOUT 탭을 열고 선택("page1")을 세운 뒤 여백 mm 필드
     * ("좌측")에 들어가 claim 을 건다(claim 채널이 필드 종류를 가리지 않아 균일 적용). mm 필드
     * claim 진입 뒤에도 선택이 range 로 유지됨을 여기서 확정해, 각 시나리오가 그 전제 위에서
     * 자신의 조작만 잇는다. 탭 전환이 선택을 접으므로 선택은 탭 전환 뒤에 세운다.
     */
    private fun establishSelectionThenClaimMarginField(editorViewModel: EditorViewModel) {
        composeTestRule.onNodeWithContentDescription("레이아웃").performClick()
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 비-collapsed selection(\"page1\")이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithText("좌측").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("① RED 축 — mm 필드 claim 진입 뒤 선택이 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "mm 필드 claim 중에도 문서 세션은 비활성이어야 한다"
        )
        composeTestRule.onNodeWithText("좌측").assertIsFocused()
    }

    /**
     * T52 — LAYOUT 탭이 열린 채 본문을 선택한 뒤 여백 mm 필드에 들어가도(claim 채널이 필드
     * 종류를 가리지 않아 균일 적용), 그 선택이 접히지 않고 남는다. Enter 로 값을 커밋해
     * claim 을 벗어나면(blur) 그 순간 접힌다.
     */
    @Test
    fun `T52 여백 mm 필드 claim 도 편집형 claim 균일 규칙대로 선택을 보존한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionThenClaimMarginField(editorViewModel)

        val enterKeyDown = NativeKeyEvent(NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_ENTER)
        composeTestRule.onNodeWithText("좌측").performKeyPress(KeyEvent(enterKeyDown))
        composeTestRule.waitForIdle()

        assertWithMessage("T52 — mm 필드 claim 해제(Enter 커밋) 뒤 선택이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
        assertSessionInactive("T52 — Enter 커밋 뒤 세션은 비활성인 채여야 한다(재상승 없음)")
    }

    /**
     * T51 — 세션 활성 전이 지연 focus effect 와 claim 선택 보존의 순서 회귀 leg. mm 필드 claim
     * 중(선택 A 보존) 다른 단어를 long-press 하면 `SelectWordAt` 이 그 결과 selection 으로 세션을
     * Active 로 전이시킨다 — 접힘 해제 관측 분기는 Active 게이트로 침묵해 새 선택(B)을 지킨다.
     * `WordAbsentCaretPlaced` 갈래는 판별력이 없어 outcome 만 로그·분기 기록한다(T16a KDoc 참조).
     *
     * 색상 팔레트 모달 창(전체 화면 크기)이 아니라 mm 필드를 생산자로 쓴다 — 팔레트 모달 창은
     * `mainContentRootNode` 의 면적 최대 root 선택을 동률로 무너뜨리므로, 창이 열리지
     * 않는 mm 필드 claim 경로만 이 좌표 기반 long-press leg 의 판정면이 될 수 있다.
     */
    @Test
    fun `T51 mm 필드 claim 중 다른 단어 long-press는 세션 활성 전이 순서에서 그 선택을 지킨다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionThenClaimMarginField(editorViewModel)

        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + 10f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 10f
        composeTestRule.mainContentRootNode().performTouchInput { down(Offset(touchX, touchY)) }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()

        val lastOutcome = editorViewModel.lastOutcome.value
        assertWithMessage(
            "T51 — long-press 가 page hit 성공으로 SelectWordAt 을 엔진까지 통과시켜야 한다" +
                "(실측 outcome=$lastOutcome)"
        ).that(lastOutcome).isAnyOf(ExecutionOutcome.WordSelected, ExecutionOutcome.WordAbsentCaretPlaced)
        assertSessionActive("T51 — long-press 뒤 세션이 Active 로 전이해야 한다(outcome=$lastOutcome)")
        composeTestRule.onNodeWithText("좌측").assertIsNotFocused()
        composeTestRule.onAllNodes(isFocused() and SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            .assertCountEquals(1)
        when (lastOutcome) {
            ExecutionOutcome.WordSelected -> {
                println("T51 branch=WordSelected outcome=$lastOutcome")
                assertWithMessage(
                    "T51 — WordSelected 갈래는 해제 분기가 Active 게이트로 침묵해 선택 B 를 지켜야 한다"
                ).that(editorViewModel.selection.value.isCollapsed).isFalse()
            }
            ExecutionOutcome.WordAbsentCaretPlaced -> {
                println("T51 branch=WordAbsentCaretPlaced outcome=$lastOutcome")
                composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
            }
            else -> error("unreachable — 위 isAnyOf 단언이 먼저 실패한다")
        }

        composeTestRule.mainContentRootNode().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /**
     * T54 — 혼합 상태(claim 중 range 선택 + 텍스트 컨텍스트 메뉴) 에서 메뉴 "복사" 항목을
     * 눌러도 mm 필드 focus 를 빼앗지 않는다. 복사는 선택("page1")을 그대로 host 로 넘기고,
     * `collapseSelectionIfActive()` 허브가 선택·메뉴를 접는다.
     */
    @Test
    fun `T54 혼합 상태 메뉴 복사는 선택을 접고 mm 필드 focus를 유지한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionThenClaimMarginField(editorViewModel)
        assertWithMessage("사전조건(T54) — mm 필드 claim 중에도 선택 텍스트가 \"page1\" 이어야 한다")
            .that(editorViewModel.selectedFragment()?.plainText()).isEqualTo("page1")

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertThat(host.copyCalls).isEqualTo(1)
        assertWithMessage("T54 — host 가 그 EditorViewModel 인스턴스를 받아야 한다")
            .that(host.lastViewModel).isSameInstanceAs(editorViewModel)
        assertWithMessage("T54 — 복사 뒤 선택이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "T54 — 복사 뒤에도 문서 세션은 비활성이어야 한다(mm 필드 focus 유지)"
        )
        composeTestRule.onNodeWithText("좌측").assertIsFocused()
    }

    // ================================================================================
    // T15(f) — Popup 앵커(PAGE_SIZE_ANCHOR) 열기·닫기 왕복은 세션 상태를 바꾸지 않는다(회귀 대조군)
    // ================================================================================

    @Test
    fun `T15f PAGE_SIZE_ANCHOR popup open-dismiss round trip does not change session state`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15f) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.onNodeWithContentDescription("레이아웃").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4").performClick()
        composeTestRule.waitForIdle()

        assertSessionActive("T15f — Popup 열기·닫기 왕복 뒤에도 세션은 활성이어야 한다(focus 복귀 포함)")
    }

    // ================================================================================
    // T48 — 색상 팔레트 모달 창을 scrim 으로 닫고 문서를 다시 tap 하면 세션이 Active 로
    //   전이하고 caret focus 가 되돌아온다(모달 창 닫힘 뒤 재-tap 회귀 leg)
    // ================================================================================

    /**
     * T48 — HEX 필드가 focus 를 쥔 모달 창을 scrim 탭으로 닫고 문서를 tap 하면, 세션이 Active
     * 로 전이하고 문서 IME 캐리어가 focus 를 가진다. focus 를 쥔 `EditableText` 노드는 항상
     * 정확히 1개다(재획득·모달 창 focus 이중 보유 없음). 모달 창(전체 화면 크기)이 열린 채로는
     * `mainContentRootNode` 의 면적 최대 root 선택이 동률로 무너지므로, 문서 조작은 반드시
     * 창을 닫은 뒤에 둔다.
     *
     * pre-fix·post-fix 모두 GREEN(vacuous) — Robolectric 은 프레임워크 IME 재바인딩의 배치
     * 접힘(hide 유무)을 재현하지 않으므로 이 leg 의 판정면이 아니다. 프레임워크 배치 접힘의
     * 정본은 실기기 판정(`startInputInner` IS_TEXT_EDITOR 반복 · `HIDE_SOFT_INPUT_BY_INSETS_API`
     * 0)이며, 이 leg 는 focus · 세션 종단의 회귀 방지 전용이다.
     */
    @Test
    fun `T48 모달 창을 scrim으로 닫고 문서를 tap 하면 세션이 Active 로 전이하고 caret focus 가 되돌아온다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").performClick()
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "사전조건(T48) — 모달 창 진입 순간 문서 세션이 비활성이어야 한다"
        )
        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsFocused()

        composeTestRule.tapPaletteScrimOutsideCard()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").assertDoesNotExist()
        assertSessionInactive("T48 — 닫힌 직후에도 세션은 비활성인 채여야 한다")

        // 닫힌 뒤라 root 가 하나뿐이다 — 문서 재-tap.
        tapDocumentDisambiguatingPopupRoot()

        assertSessionActive("T48 — 문서 tap 뒤 세션이 Active 로 전이해야 한다")
        val carrier = PageNavigationGuardHarness.documentImeCarrierNode(composeTestRule)
        assertWithMessage("T48 — 문서 IME 캐리어가 focus 를 가져야 한다")
            .that(isFocused().matches(carrier)).isTrue()
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
    }

    // ================================================================================
    // T15(g) — 툴바 탭 전환만으로는 세션이 비활성화되지 않는다(회귀 대조군)
    // ================================================================================

    @Test
    fun `T15g toolbar tab switching alone does not change session state`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T15g) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.onNodeWithContentDescription("그리기").performClick()
        composeTestRule.waitForIdle()
        assertSessionActive("T15g — '그리기' 탭 전환만으로는 세션이 비활성화되지 않아야 한다")

        composeTestRule.onNodeWithContentDescription("레이아웃").performClick()
        composeTestRule.waitForIdle()
        assertSessionActive("T15g — '레이아웃' 탭 전환만으로는 세션이 비활성화되지 않아야 한다")
    }

    // ================================================================================
    // T16 — long-press 로 SelectWordAt 이 dispatch 되면 결과와 무관하게 세션이 활성화된다
    // ================================================================================

    /**
     * Robolectric 텍스트 measurement 퇴화([TextContextMenuEndToEndGuardTest] E2E-X1-b 와
     * 동형 사유)로 어느 glyph 를 겨눠도 `charOffset` 이 clamp 될 수 있어 outcome 을 미리 못박을
     * 수 없다 — page hit 성공을 뜻하는 두 outcome(`WordSelected`/`WordAbsentCaretPlaced`) 위에서
     * 분기해 각각의 오라클(SELECTION_CANVAS/CARET_CANVAS)을 확인한다. 좌표가 어긋나 `Empty`
     * (Timeout no-op)로 떨어지면 이 집합 밖이라 `isAnyOf` 단언이 실측값과 함께 먼저 실패한다.
     */
    @Test
    fun `T16a long-press near paragraph start activates session regardless of word-hit outcome`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + 10f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 10f
        composeTestRule.onRoot().performTouchInput { down(Offset(touchX, touchY)) }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()

        assertLongPressActivatesSessionForEitherOutcome(editorViewModel, "T16a")

        // WordSelected 갈래는 텍스트 context 메뉴 Popup 이 떠 root 가 2개가 될 수 있다 — T21b 와
        //   동형 사유로 mainContentRootNode() 를 쓴다.
        composeTestRule.mainContentRootNode().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `T16b long-press near paragraph end activates session regardless of word-hit outcome`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX * 0.9f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 10f
        composeTestRule.onRoot().performTouchInput { down(Offset(touchX, touchY)) }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()

        assertLongPressActivatesSessionForEitherOutcome(editorViewModel, "T16b")

        // WordSelected 갈래는 텍스트 context 메뉴 Popup 이 떠 root 가 2개가 될 수 있다 — T21b 와
        //   동형 사유로 mainContentRootNode() 를 쓴다.
        composeTestRule.mainContentRootNode().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    private fun assertLongPressActivatesSessionForEitherOutcome(editorViewModel: EditorViewModel, legLabel: String) {
        val lastOutcome = editorViewModel.lastOutcome.value
        assertWithMessage(
            "$legLabel — long-press 가 page hit 성공으로 SelectWordAt 을 엔진까지 통과시켜야 한다" +
                "(실측 outcome=$lastOutcome)"
        ).that(lastOutcome).isAnyOf(ExecutionOutcome.WordSelected, ExecutionOutcome.WordAbsentCaretPlaced)

        assertSessionActive("$legLabel — long-press 뒤 세션이 활성이어야 한다(outcome=$lastOutcome)")
        when (lastOutcome) {
            ExecutionOutcome.WordSelected ->
                composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
            ExecutionOutcome.WordAbsentCaretPlaced ->
                composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
            else -> error("unreachable — 위 isAnyOf 단언이 먼저 실패한다")
        }
    }

    // ================================================================================
    // T21 — 불변식: 편집형 claim 획득을 제외한 모든 Active→Inactive 트리거 뒤 selection 은
    //   collapsed 다(비-collapsed 선先 세팅) — claim 획득의 선택 보존은 T50 계열 소관.
    // ================================================================================

    @Test
    fun `T21a shapeTool trigger collapses active selection`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 비-collapsed selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .onFirst().performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("T21a — 도형 도구 트리거 뒤 selection 이 collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
    }

    @Test
    fun `T21b element release trigger collapses active selection`() {
        val fixture = PageNavigationGuardHarness.buildStaticDocumentWithShape()
        PageNavigationGuardHarness.startTestKoin(fixture.document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 비-collapsed selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        val pageLeftX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val pageTopY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val downX = pageLeftX + fixture.elementCenterPageLocalPx.x
        val downY = pageTopY + fixture.elementCenterPageLocalPx.y
        // 비-collapsed selection 이 성립한 상태라 텍스트 context 메뉴 Popup 이 떠 root 노드가
        //   2개(메인 콘텐츠 root + Popup root)가 된다 — mainContentRootNode() 로 면적 최대
        //   root 를 특정한다(PageNavigationGuardHarness KDoc "면적 최대 root" 근거).
        composeTestRule.mainContentRootNode().performTouchInput { down(Offset(downX, downY)) }
        composeTestRule.mainContentRootNode().performTouchInput { moveBy(Offset(60f, 60f)) }
        composeTestRule.waitForIdle()
        composeTestRule.mainContentRootNode().performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertWithMessage("T21b — element release 트리거 뒤 selection 이 collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
    }

    @Test
    fun `T21c tapOutsidePage trigger collapses active selection`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 비-collapsed selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX + 30f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 100f
        // 비-collapsed selection 이 성립한 상태라 텍스트 context 메뉴 Popup 이 떠 root 노드가
        //   2개다 — mainContentRootNode() 로 면적 최대 root 를 특정한다(T21b 와 동형 사유).
        composeTestRule.mainContentRootNode().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.waitForIdle()

        assertWithMessage("T21c — 페이지 밖 tap 트리거 뒤 selection 이 collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
    }

    // ================================================================================
    // T27 — ON_PAUSE 는 활성 세션을 비활성화한다(APP_PAUSE, editor Spec §18.8 Active→Inactive 표)
    // ================================================================================

    @Test
    fun `T27a ON_PAUSE deactivates active session`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val owner = ImeSessionPauseTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, lifecycleOwner = owner)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertSessionActive("사전조건(T27a) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeTestRule.waitForIdle()

        assertSessionInactive("T27a — ON_PAUSE 뒤 세션이 비활성이어야 한다(APP_PAUSE)")
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        // 선택 접기는 이 관측자 고유 결과가 아니라 호스트의 기존 ON_PAUSE 효과
        // ([TextSelectionPauseCollapseEffect])와 공유하는 결과다 — 관측자가 없어도 성립하므로
        // 판별력은 위 assertSessionInactive·CARET_CANVAS 부재가 담당한다. 두 경로가 같은
        // 이벤트에서 모순된 결과를 내지 않음을 고정하는 정합 단언으로만 남긴다.
        assertWithMessage("T27a — ON_PAUSE 뒤 selection 이 collapsed 여야 한다(호스트 효과와 공유 결과)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
    }

    /**
     * `ON_RESUME` 만으로는 세션을 비활성화하지 않는다(회귀 대조 leg). owner 를 [Lifecycle.State.STARTED]
     * 로 세워 `addObserver` up-sync 만으로는 `ON_RESUME` 이 발화하지 않게 한 뒤,
     * `handleLifecycleEvent(ON_RESUME)` 로 실제 `STARTED → RESUMED` 전이를 일으켜 판별력을
     * 확보한다([TextSelectionPauseCollapseEffectTest] 동형 기법 — owner 를 처음부터 RESUMED 로
     * 세우면 이 전이가 state==next 조기 return 으로 no-op 이 되어 판별력이 없다).
     */
    @Test
    fun `T27b ON_RESUME does not deactivate active session`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val owner = ImeSessionPauseTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.STARTED }
        PageNavigationGuardHarness.hostEditor(composeTestRule, lifecycleOwner = owner)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T27b) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("T27b — STARTED→RESUMED 실 전이가 일어나야 한다(판별력 확보)")
            .that(owner.registry.currentState).isEqualTo(Lifecycle.State.RESUMED)
        assertSessionActive("T27b — ON_RESUME 뒤에도 세션이 활성이어야 한다(회귀 대조)")
    }

    /**
     * 앱 이탈로 꺼진 세션은 복귀(`ON_RESUME`)해도 되살아나지 않는다 — "복귀 복원 없음" 축의
     * 직접 판정면이다. [T27b] 는 활성 사전에서 `ON_RESUME` 이 끄지 않음을 재고, 이 leg 는
     * 비활성 사전(=ON_PAUSE 로 꺼진 뒤)에서 `ON_RESUME` 이 켜지 않음을 잰다. 두 극성을 모두
     * 세워야 "ON_RESUME 는 세션 축을 건드리지 않는다" 가 닫힌다(editor Spec §18.8).
     */
    @Test
    fun `T27d ON_RESUME after ON_PAUSE keeps the session inactive`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val owner = ImeSessionPauseTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        PageNavigationGuardHarness.hostEditor(composeTestRule, lifecycleOwner = owner)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertSessionActive("사전조건(T27d) — 프렐류드 뒤 세션이 활성이어야 한다")

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeTestRule.waitForIdle()
        assertSessionInactive("사전조건(T27d) — ON_PAUSE 로 세션이 비활성이어야 한다")

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("T27d — STARTED→RESUMED 실 전이가 일어나야 한다(판별력 확보)")
            .that(owner.registry.currentState).isEqualTo(Lifecycle.State.RESUMED)
        assertSessionInactive("T27d — 복귀(ON_RESUME) 뒤에도 세션은 비활성으로 남아야 한다(복원 없음)")
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
    }

    /** `lifecycleOwner` 주입 + 초기 composition 진입만으로는 세션 상태가 바뀌지 않는다(회귀 대조 leg). */
    @Test
    fun `T27c lifecycleOwner entry alone does not change session state`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val owner = ImeSessionPauseTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        PageNavigationGuardHarness.hostEditor(composeTestRule, lifecycleOwner = owner)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        assertSessionActive("T27c — lifecycleOwner 주입 + 진입만으로는 세션 상태가 바뀌지 않아야 한다")
    }

    private companion object {
        /** 실 long-press 가상시간 경과분 — [CaretFollowScrollGuardTest] 의 종단 가드와 동형 산식. */
        private val longPressTimeoutMillis: Long =
            android.view.ViewConfiguration.getLongPressTimeout().toLong()
    }
}

/** [LifecycleRegistry] 를 테스트가 직접 구동하는 최소 [LifecycleOwner] — T27 ON_PAUSE/ON_RESUME 전이 leg 전용. */
private class ImeSessionPauseTestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}
