package com.starpiece.docunote.presentation.ui.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.ui.input.InputHandlerManager
import com.starpiece.docunote.presentation.ui.input.InputMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

/**
 * RenderingViewModel 단위 테스트 (Phase 3 Stage 0)
 *
 * 렌더링 코디네이션 관련 기능을 테스트합니다.
 *
 * 테스트 범위:
 * - P0 테스트 (7개): Phase 3 필수 메서드
 *   1. setInputMode() - 텍스트 모드로 전환
 *   2. setInputMode() - 손글씨 모드로 전환
 *   3. setPenConfig() - 펜 설정 변경
 *   4. setStylusOnlyMode() - 활성화
 *   5. setStylusOnlyMode() - 비활성화
 *   6. getStylusOnlyMode() - 현재 상태 반환
 *   7. triggerRender() - 렌더링 버전 증가
 *
 * - P1 테스트 (5개): 초기화 및 통합
 *   8. 초기 상태 확인
 *   9. renderingPipeline 접근
 *   10. strokeEngine 접근
 *   11. 여러 triggerRender 호출 - 순차 증가
 *   12. inputMode 변경 후 상태 일관성
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RenderingViewModelTest : BaseTest() {

    private lateinit var mockRenderingPipeline: RenderingPipeline
    private lateinit var mockStrokeEngine: StrokeEngine
    private lateinit var mockInputHandlerManager: InputHandlerManager
    private lateinit var renderingViewModel: RenderingViewModel

    @Before
    fun setUp() {
        // Mock dependencies
        mockRenderingPipeline = mock()
        mockStrokeEngine = mock()
        mockInputHandlerManager = mock()

        // Create RenderingViewModel
        renderingViewModel = RenderingViewModel(
            renderingPipeline = mockRenderingPipeline,
            strokeEngine = mockStrokeEngine
        )
        renderingViewModel.setInputHandlerManager(mockInputHandlerManager)
    }

    // ===== P0 테스트 (7개): Phase 3 필수 메서드 =====

    /**
     * 테스트 1: setInputMode() - 텍스트 모드로 전환
     */
    @Test
    fun `test setInputMode should switch to TextInput mode`() = runTest {
        // When
        renderingViewModel.setInputMode(InputMode.TextInput)

        // Then
        assertEquals(InputMode.TextInput, renderingViewModel.renderingState.value.inputMode)
        verify(mockInputHandlerManager).switchMode(InputMode.TextInput)
    }

    /**
     * 테스트 2: setInputMode() - 손글씨 모드로 전환
     */
    @Test
    fun `test setInputMode should switch to HandwritingInput mode`() = runTest {
        // When
        renderingViewModel.setInputMode(InputMode.HandwritingInput)

        // Then
        assertEquals(InputMode.HandwritingInput, renderingViewModel.renderingState.value.inputMode)
        verify(mockInputHandlerManager).switchMode(InputMode.HandwritingInput)
    }

    /**
     * 테스트 3: setPenConfig() - 펜 설정 변경
     */
    @Test
    fun `test setPenConfig should update pen configuration`() = runTest {
        // Given
        val config = PenConfig(
            penType = PenType.PRESSURE_PEN,
            color = 0xFF0000FF.toInt(),
            baseWidth = 3.0f
        )

        // When
        renderingViewModel.setPenConfig(config)

        // Then
        verify(mockStrokeEngine).setPenConfig(config)
    }

    /**
     * 테스트 4: setStylusOnlyMode() - 활성화
     */
    @Test
    fun `test setStylusOnlyMode should enable stylus only mode`() = runTest {
        // When
        renderingViewModel.setStylusOnlyMode(true)

        // Then
        assertTrue(renderingViewModel.renderingState.value.stylusOnlyMode)
    }

    /**
     * 테스트 5: setStylusOnlyMode() - 비활성화
     */
    @Test
    fun `test setStylusOnlyMode should disable stylus only mode`() = runTest {
        // When
        renderingViewModel.setStylusOnlyMode(false)

        // Then
        assertFalse(renderingViewModel.renderingState.value.stylusOnlyMode)
    }

    /**
     * 테스트 6: getStylusOnlyMode() - 현재 상태 반환
     */
    @Test
    fun `test getStylusOnlyMode should return current stylus mode`() = runTest {
        // Given
        renderingViewModel.setStylusOnlyMode(false)

        // When
        val result = renderingViewModel.getStylusOnlyMode()

        // Then
        assertFalse(result)
    }

    /**
     * 테스트 7: triggerRender() - 렌더링 버전 증가
     */
    @Test
    fun `test triggerRender should increment renderVersion`() = runTest {
        // Given
        val initialVersion = renderingViewModel.renderingState.value.renderVersion

        // When
        renderingViewModel.triggerRender()

        // Then
        assertEquals(initialVersion + 1, renderingViewModel.renderingState.value.renderVersion)
    }

    // ===== P1 테스트 (5개): 초기화 및 통합 =====

    /**
     * 테스트 8: 초기 상태 확인
     */
    @Test
    fun `test RenderingViewModel should have correct initial state`() = runTest {
        // Then
        val state = renderingViewModel.renderingState.value
        assertEquals(0, state.renderVersion)
        assertEquals(InputMode.TextInput, state.inputMode)
        assertTrue(state.stylusOnlyMode)
    }

    /**
     * 테스트 9: renderingPipeline 접근
     */
    @Test
    fun `test renderingPipeline should be accessible`() = runTest {
        // Then
        assertNotNull(renderingViewModel.renderingPipeline)
        assertSame(mockRenderingPipeline, renderingViewModel.renderingPipeline)
    }

    /**
     * 테스트 10: strokeEngine 접근
     */
    @Test
    fun `test strokeEngine should be accessible`() = runTest {
        // Then
        assertNotNull(renderingViewModel.strokeEngine)
        assertSame(mockStrokeEngine, renderingViewModel.strokeEngine)
    }

    /**
     * 테스트 11: 여러 triggerRender 호출 - 순차 증가
     */
    @Test
    fun `test multiple triggerRender calls should increment renderVersion sequentially`() = runTest {
        // When
        renderingViewModel.triggerRender()
        renderingViewModel.triggerRender()
        renderingViewModel.triggerRender()

        // Then
        assertEquals(3, renderingViewModel.renderingState.value.renderVersion)
    }

    /**
     * 테스트 12: inputMode 변경 후 상태 일관성
     */
    @Test
    fun `test setInputMode should maintain state consistency`() = runTest {
        // Given
        renderingViewModel.setStylusOnlyMode(false)
        renderingViewModel.triggerRender()

        // When
        renderingViewModel.setInputMode(InputMode.HandwritingInput)

        // Then
        val state = renderingViewModel.renderingState.value
        assertEquals(InputMode.HandwritingInput, state.inputMode)
        assertFalse(state.stylusOnlyMode) // 유지
        assertEquals(1, state.renderVersion) // 유지
    }
}
