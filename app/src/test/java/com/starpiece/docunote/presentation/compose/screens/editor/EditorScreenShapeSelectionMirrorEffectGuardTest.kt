package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * G30 — 거울 effect(ADR-0115) 전용 실 [EditorScreenHost] 하네스 가드.
 *
 * [com.starpiece.docunote.presentation.compose.screens.EditorScreen] 은 `selection.isCollapsed`
 * 를 key 로 하는 `LaunchedEffect` 로 element 선택을 대칭 해제한다 — 도형/이미지가 선택된 채
 * 비-collapsed 텍스트 selection 이 성립하면 `elementControllers.deselectAll()` 을 호출해
 * element 선택을 해제하되, 그 해제 자체는 editor dispatch 를 내지 않으므로(순수 콜백) 텍스트
 * selection 은 원복되지 않는다(왕복 루프 없음).
 *
 * 254(`LaunchedEffect(selectedShapeId, selectedImageId)` — element 선택 시 텍스트 selection·메뉴를
 * 소거하는 효과)의 반대 방향과 대칭이며, 이 클래스는 그 대칭의 반대쪽(텍스트→element)만
 * 봉인한다. 실 [android.view.KeyEvent] 주입이
 * 아니라 [com.starpiece.docunote.application.viewmodel.EditorViewModel.dispatch] 직접 호출을
 * 쓰는 이유는 254 가 element 선택 중 텍스트 편집 키(Shift+→ 등)를 조상 Box 에서 삼키기
 * 때문이다(비활성 세션 키 게이팅) — 이 가드가 확인하는 것은 그 키 게이팅이 아니라 거울
 * effect 자체이므로, 도메인 dispatch 로 그 게이팅을 우회해 effect 만 직접 관측한다.
 *
 * # pre-fix RED
 *
 * 거울 effect 신설 전에는 `selectedShapeId` 가 dispatch 이후에도 shape id 로 남는다(관측:
 * `resolveSelectionHandle` 등 이 Stage 의 다른 변경과 무관하게, `LaunchedEffect(selection.isCollapsed)`
 * 블록 자체가 없던 시점에는 이 단언이 "expected: null but was: <shapeId>" 로 실패했다 — 본
 * 파일 작성 시점에 `elementControllers.deselectAll()` 호출을 임시로 주석 처리해 직접 재현·복원
 * 확인했다).
 *
 * # 인접 안전 대조 leg
 *
 * shape 선택 상태에서 **collapsed** cursor 이동([EditorCommand.MoveCursor])은 `selection.isCollapsed`
 * 값 자체를 바꾸지 않으므로(`LaunchedEffect` key 불변) 거울 effect 가 재발화하지 않고 shape
 * 선택이 유지된다 — [safeLeg_collapsedCursorMoveKeepsShapeSelected].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorScreenShapeSelectionMirrorEffectGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun resolveShapeViewModel(store: ViewModelStore): ShapeViewModel =
        store.keys().mapNotNull { key -> store.get(key) as? ShapeViewModel }.singleOrNull()
            ?: error("ViewModelStore 안 ShapeViewModel 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")

    @Test
    fun `G30 non-collapsed text selection via direct dispatch deselects shape and keeps selection`() {
        val fixture = PageNavigationGuardHarness.buildStaticDocumentWithShape()
        PageNavigationGuardHarness.startTestKoin(fixture.document)
        val host = RecordingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val shapeViewModel = resolveShapeViewModel(store)

        shapeViewModel.selectShape(fixture.shapeId)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — shape 가 선택돼야 한다")
            .that(shapeViewModel.selectedShapeId.value).isEqualTo(fixture.shapeId)
        assertWithMessage("사전조건 — 텍스트 selection 은 collapsed 로 시작해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        editorViewModel.dispatch(
            EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
        )
        composeTestRule.waitForIdle()

        assertWithMessage("거울 effect 가 shape 선택을 해제해야 한다 — 실측 selectedShapeId=${shapeViewModel.selectedShapeId.value}")
            .that(shapeViewModel.selectedShapeId.value).isNull()
        assertWithMessage("텍스트 selection 은 비-collapsed 로 유지돼야 한다(왕복 부재)")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
    }

    /**
     * 인접 안전 대조 leg — collapsed cursor 이동은 `selection.isCollapsed` 를 바꾸지 않으므로
     * 거울 effect 가 발화하지 않고 shape 선택이 유지된다(effect 가 selection 값 자체가 아니라
     * "collapsed 로 유지되는" cursor 이동에도 오발화하는 회귀라면 이 leg 가 RED 로 드러난다).
     */
    @Test
    fun `safeLeg_collapsedCursorMoveKeepsShapeSelected`() {
        val fixture = PageNavigationGuardHarness.buildStaticDocumentWithShape()
        PageNavigationGuardHarness.startTestKoin(fixture.document)
        val host = RecordingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val shapeViewModel = resolveShapeViewModel(store)

        shapeViewModel.selectShape(fixture.shapeId)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — shape 가 선택돼야 한다")
            .that(shapeViewModel.selectedShapeId.value).isEqualTo(fixture.shapeId)

        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
        )
        composeTestRule.waitForIdle()

        assertWithMessage("selection 은 collapsed 로 유지돼야 한다(사전조건 재확인)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        assertWithMessage("collapsed cursor 이동은 shape 선택을 해제하지 않아야 한다")
            .that(shapeViewModel.selectedShapeId.value).isEqualTo(fixture.shapeId)
    }
}
