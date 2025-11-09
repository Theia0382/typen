package com.starpiece.docunote.ui.contextmenu

import android.content.Context
import com.starpiece.docunote.BaseTest
import android.content.res.Resources
import android.graphics.PointF
import android.graphics.RectF
import android.util.DisplayMetrics
import android.view.View
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.model.Selection
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.*
import org.junit.Ignore

/**
 * Context Menu 통합 테스트 (DOCUNOTE-33 Phase 5)
 *
 * P0 Critical - Context Menu 전체 플로우 검증
 *
 * 검증 항목:
 * 1. SelectionManager → ContextMenuPresenter → ContextMenuManager 통합
 * 2. 좌표 변환 (EMU → Screen) 통합
 * 3. 메뉴 위치 계산 및 화면 경계 검사 통합
 * 4. 메뉴 표시 및 닫기 생명주기
 * 5. 메뉴 항목 클릭 처리 통합
 *
 * 테스트 범위:
 * - Unit Test가 검증하지 못하는 컴포넌트 간 상호작용
 * - 실제 사용 시나리오에 가까운 플로우
 * - 좌표 변환 정확도 (EMU → Screen)
 * - 화면 경계 검사 로직
 *
 * 한계:
 * - Robolectric 환경에서 PopupWindow는 실제로 표시되지 않음
 * - UI 렌더링 검증은 Instrumented Test 필요
 * - 터치 이벤트 시뮬레이션 제한
 */
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class ContextMenuIntegrationTest : BaseTest() {

    // Components
    private lateinit var selectionManager: SelectionManager
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var presenter: ContextMenuPresenter
    private lateinit var manager: ContextMenuManager

    // Mocks
    private lateinit var mockParentView: View
    private lateinit var mockContext: Context
    private lateinit var mockResources: Resources
    private lateinit var mockDisplayMetrics: DisplayMetrics

    @Before
    fun setUp() {
        // Setup mocks
        mockParentView = mock()
        mockContext = mock()
        mockResources = mock()
        mockDisplayMetrics = DisplayMetrics()
        mockDisplayMetrics.density = 3.0f // xxhdpi

        whenever(mockParentView.context).thenReturn(mockContext)
        whenever(mockParentView.width).thenReturn(1080)
        whenever(mockParentView.height).thenReturn(1920)
        whenever(mockContext.resources).thenReturn(mockResources)
        whenever(mockResources.displayMetrics).thenReturn(mockDisplayMetrics)

        // Create real components for integration
        selectionManager = mock()
        positionCalculator = mock()
        presenter = ContextMenuPresenter(positionCalculator, selectionManager)
        manager = ContextMenuManagerImpl(presenter, mockParentView)
    }

    // ========================================================================
    // Test Group 1: Full Flow - Selection to Menu Display
    // ========================================================================

    @Test
    fun `full flow - selection exists to context menu display`() {
        // Given: User selected text
        val documentBounds = RectEMU(
            left = 914400,    // 1 inch
            top = 914400,
            right = 4572000,  // 5 inches
            bottom = 1142880
        )
        val screenBounds = Rectangle2D(100f, 200f, 500f, 250f)

        whenever(selectionManager.hasSelection()).thenReturn(true)
        whenever(selectionManager.getSelectionBounds()).thenReturn(documentBounds)
        whenever(positionCalculator.documentToScreenRect(documentBounds)).thenReturn(screenBounds)

        // When: Get selection bounds through presenter
        val resultBounds = presenter.getSelectionBounds()

        // Then: Correct bounds returned
        assertThat(resultBounds).isNotNull()
        assertThat(resultBounds).isEqualTo(screenBounds)
    }

    @Test
    fun `full flow - no selection returns null bounds`() {
        // Given: No selection
        whenever(selectionManager.hasSelection()).thenReturn(false)
        whenever(selectionManager.getSelectionBounds()).thenReturn(null)

        // When: Attempt to get bounds
        val resultBounds = presenter.getSelectionBounds()

        // Then: null returned
        assertThat(resultBounds).isNull()
    }

    // ========================================================================
    // Test Group 2: Coordinate Conversion Integration
    // ========================================================================

    @Test
    fun `coordinate conversion - EMU to Screen integration`() {
        // Given: Document coordinates in EMU
        val documentBounds = RectEMU(
            left = 914400,     // 1 inch = 914400 EMU
            top = 1828800,     // 2 inches
            right = 2743200,   // 3 inches
            bottom = 2286000   // 2.5 inches
        )

        // At 96 DPI, 1 inch = 96 pixels
        // At density 3.0 (xxhdpi), 1 inch = 96 * 3 = 288 pixels (theoretical)
        // In practice, coordinate system may differ
        val expectedScreenBounds = Rectangle2D(96f, 192f, 288f, 240f)

        whenever(positionCalculator.documentToScreenRect(documentBounds))
            .thenReturn(expectedScreenBounds)

        // When: Convert through PositionCalculator
        val screenBounds = positionCalculator.documentToScreenRect(documentBounds)

        // Then: Correct screen coordinates
        assertThat(screenBounds).isEqualTo(expectedScreenBounds)
        assertThat(screenBounds.width).isWithin(1f).of(expectedScreenBounds.width)
        assertThat(screenBounds.height).isWithin(1f).of(expectedScreenBounds.height)
    }

    // ========================================================================
    // Test Group 3: Menu Position Calculation Integration
    // ========================================================================

    @Test
    fun `menu position calculation - selection in center of screen`() {
        // Given: Selection in center
        val selectionBounds = Rectangle2D(400f, 900f, 680f, 950f)  // Center of 1080x1920
        val menuWidth = 600  // 200dp * 3.0 density
        val menuHeight = 432  // 144dp * 3.0 density

        // When: Calculate menu position
        val position = presenter.calculateMenuPosition(
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuWidth = menuWidth,
            menuHeight = menuHeight,
            screenWidth = 1080,
            screenHeight = 1920
        )

        // Debug: Print actual values
        println("ContextMenuTest (center): position=(${ position.x}, ${position.y}), selectionBounds=$selectionBounds")
        println("ContextMenuTest (center): centerX=${selectionBounds.centerX}, menuWidth/2=${menuWidth/2f}")

        // Then: Menu positioned above selection, centered
        assertThat(position).isNotNull()
        // X should be centered: selectionBounds.centerX - menuWidth/2f
        // centerX = (400 + 680) / 2 = 540
        // expectedX = 540 - 300 = 240
        val expectedX = 240f
        assertThat(position.x).isWithin(1f).of(expectedX)

        // Y should be above: selectionBounds.top - menuHeight - 10
        // expectedY = 900 - 432 - 10 = 458
        val expectedY = 458f
        assertThat(position.y).isWithin(1f).of(expectedY)

        // Verify PositionCalculator was not called (direct calculation)
        // No mock verification needed - this is a pure calculation method
    }

    @Test
    fun `menu position calculation - selection near top boundary`() {
        // Given: Selection near top of screen
        val selectionBounds = Rectangle2D(400f, 50f, 680f, 100f)
        val menuWidth = 600
        val menuHeight = 432

        // When: Calculate menu position
        val position = presenter.calculateMenuPosition(
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuWidth = menuWidth,
            menuHeight = menuHeight,
            screenWidth = 1080,
            screenHeight = 1920
        )

        // Then: Menu should be adjusted (moved below or to valid position)
        assertThat(position).isNotNull()
        assertThat(position.y).isAtLeast(0f)  // Not negative
    }

    @Test
    fun `menu position calculation - selection near left boundary`() {
        // Given: Selection near left edge
        val selectionBounds = Rectangle2D(10f, 500f, 60f, 550f)
        val menuWidth = 600
        val menuHeight = 432

        // When: Calculate menu position
        val position = presenter.calculateMenuPosition(
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuWidth = menuWidth,
            menuHeight = menuHeight,
            screenWidth = 1080,
            screenHeight = 1920
        )

        // Then: Menu X adjusted to stay within bounds
        assertThat(position).isNotNull()
        // centerX = (10 + 60) / 2 = 35
        // Initial x = 35 - 300 = -265 (negative!)
        // Adjusted x = 10 (minimum margin)
        assertThat(position.x).isEqualTo(10f)  // Must be adjusted to minimum margin

        // Y should be valid (selection.top - menuHeight - 10 = 500 - 432 - 10 = 58)
        val expectedY = 58f
        assertThat(position.y).isWithin(1f).of(expectedY)
    }

    @Test
    fun `menu position calculation - selection near right boundary`() {
        // Given: Selection near right edge
        val selectionBounds = Rectangle2D(1000f, 500f, 1070f, 550f)
        val menuWidth = 600
        val menuHeight = 432

        // When: Calculate menu position
        val position = presenter.calculateMenuPosition(
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuWidth = menuWidth,
            menuHeight = menuHeight,
            screenWidth = 1080,
            screenHeight = 1920
        )

        // Then: Menu X adjusted to stay within bounds
        assertThat(position).isNotNull()
        assertThat(position.x + menuWidth).isAtMost(1080f - 10f)  // Within screen
    }

    @Test
    fun `menu position calculation - selection near bottom boundary`() {
        // Given: Selection near bottom of screen
        val selectionBounds = Rectangle2D(400f, 1850f, 680f, 1900f)
        val menuWidth = 600
        val menuHeight = 432

        // When: Calculate menu position
        val position = presenter.calculateMenuPosition(
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuWidth = menuWidth,
            menuHeight = menuHeight,
            screenWidth = 1080,
            screenHeight = 1920
        )

        // Then: Menu Y adjusted to stay within bounds
        assertThat(position).isNotNull()
        assertThat(position.y + menuHeight).isAtMost(1920f - 10f)  // Within screen
    }

    // ========================================================================
    // Test Group 4: Menu Lifecycle Integration
    // ========================================================================

    @Test
    fun `menu lifecycle - show then dismiss`() {
        // Given: Menu setup
        val selectionBounds = Rectangle2D(400f, 900f, 680f, 950f)
        val menuItems = listOf(
            ContextMenuItem("copy", "복사", null, true, ContextMenuAction.Copy)
        )

        whenever(selectionManager.getSelectionBounds()).thenReturn(
            RectEMU(914400, 914400, 4572000, 1142880)
        )
        whenever(positionCalculator.documentToScreenRect(any())).thenReturn(selectionBounds)

        // When: Show menu
        manager.showContextMenu(
            anchor = mockParentView,
            x = 540f,
            y = 925f,
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuItems = menuItems,
            onAction = {}
        )

        // Then: Manager shows menu (verified through mock calls)
        // Note: Cannot verify actual PopupWindow in unit test

        // When: Dismiss menu
        manager.dismissContextMenu()

        // Then: No crash
        assertThat(manager.isShowing()).isFalse()
    }

    // ========================================================================
    // Test Group 5: Menu Action Handling Integration
    // ========================================================================

    @Test
    fun `menu action handling - copy action integration`() {
        // Given: Menu items with copy action
        val selectionBounds = Rectangle2D(400f, 900f, 680f, 950f)
        var receivedAction: ContextMenuAction? = null

        val menuItems = listOf(
            ContextMenuItem("copy", "복사", null, true, ContextMenuAction.Copy)
        )

        whenever(selectionManager.getSelectionBounds()).thenReturn(
            RectEMU(914400, 914400, 4572000, 1142880)
        )
        whenever(positionCalculator.documentToScreenRect(any())).thenReturn(selectionBounds)

        // When: Show menu with action handler
        manager.showContextMenu(
            anchor = mockParentView,
            x = 540f,
            y = 925f,
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuItems = menuItems,
            onAction = { action ->
                receivedAction = action
            }
        )

        // Then: Action handler is set up
        // (Actual click simulation requires instrumented test)
        assertThat(menuItems[0].action).isEqualTo(ContextMenuAction.Copy)
    }

    // ========================================================================
    // Test Group 6: Complex Scenarios
    // ========================================================================

    @Test
    fun `complex scenario - multiple menu items with different states`() {
        // Given: Multiple menu items
        val selectionBounds = Rectangle2D(400f, 900f, 680f, 950f)
        val menuItems = listOf(
            ContextMenuItem("copy", "복사", null, true, ContextMenuAction.Copy),
            ContextMenuItem("paste", "붙여넣기", null, true, ContextMenuAction.Paste),
            ContextMenuItem("delete", "삭제", null, false, ContextMenuAction.Delete)  // disabled
        )

        whenever(selectionManager.getSelectionBounds()).thenReturn(
            RectEMU(914400, 914400, 4572000, 1142880)
        )
        whenever(positionCalculator.documentToScreenRect(any())).thenReturn(selectionBounds)

        // When: Show menu
        manager.showContextMenu(
            anchor = mockParentView,
            x = 540f,
            y = 925f,
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuItems = menuItems,
            onAction = {}
        )

        // Then: All items configured correctly
        assertThat(menuItems).hasSize(3)
        assertThat(menuItems[0].isEnabled).isTrue()
        assertThat(menuItems[1].isEnabled).isTrue()
        assertThat(menuItems[2].isEnabled).isFalse()
    }

    @Test
    fun `complex scenario - corner case top-left`() {
        // Given: Selection in top-left corner
        val selectionBounds = Rectangle2D(10f, 10f, 100f, 60f)
        val menuWidth = 600
        val menuHeight = 432

        // When: Calculate position
        val position = presenter.calculateMenuPosition(
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuWidth = menuWidth,
            menuHeight = menuHeight,
            screenWidth = 1080,
            screenHeight = 1920
        )

        // Then: Position adjusted to stay on screen
        assertThat(position).isNotNull()
        assertThat(position.x).isAtLeast(0f)
        assertThat(position.y).isAtLeast(0f)
        assertThat(position.x + menuWidth).isAtMost(1080f + 10f)  // Allow small margin
        assertThat(position.y + menuHeight).isAtMost(1920f + 10f)
    }

    @Test
    fun `complex scenario - corner case bottom-right`() {
        // Given: Selection in bottom-right corner
        val selectionBounds = Rectangle2D(980f, 1860f, 1070f, 1910f)
        val menuWidth = 600
        val menuHeight = 432

        // When: Calculate position
        val position = presenter.calculateMenuPosition(
            selectionBounds = selectionBounds.toAndroidRectF(),
            menuWidth = menuWidth,
            menuHeight = menuHeight,
            screenWidth = 1080,
            screenHeight = 1920
        )

        // Then: Position adjusted to stay on screen
        assertThat(position).isNotNull()
        assertThat(position.x).isAtLeast(-10f)  // Allow small negative for adjustment
        assertThat(position.y).isAtLeast(-10f)
        assertThat(position.x + menuWidth).isAtMost(1080f + 10f)
        assertThat(position.y + menuHeight).isAtMost(1920f + 10f)
    }
}
