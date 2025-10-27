package com.starpiece.docunote.presentation.ui

import android.graphics.Rect
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * EditorActivity E2E 테스트
 *
 * 테스트 목표:
 * - 앱 시작 → 텍스트 입력 → 화면 표시 검증
 * - 텍스트 입력 → 스크롤 → Viewport 업데이트 → 렌더링 검증
 * - 연속 텍스트 입력 성능 검증 (< 100ms)
 *
 * 요구사항:
 * - Android Instrumentation Test (에뮬레이터/실제 기기 필요)
 * - ActivityScenario 사용
 * - ViewModel 및 RenderingPipeline 통합 검증
 *
 * DOCUNOTE-53 Day 3: Factory 패턴 E2E 검증
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class EditorActivityE2ETest {

    private lateinit var scenario: ActivityScenario<EditorActivity>

    @Before
    fun setUp() {
        // 각 테스트 전 Activity 시작
        scenario = ActivityScenario.launch(EditorActivity::class.java)
    }

    @After
    fun tearDown() {
        // 각 테스트 후 Activity 종료
        scenario.close()
    }

    /**
     * TC-E2E-001: 앱 시작 → 텍스트 입력 → 화면에 표시 확인
     *
     * 시나리오:
     * 1. EditorActivity 시작
     * 2. ViewModel.insertText() 호출
     * 3. Document에 텍스트가 삽입되었는지 확인
     * 4. RenderingPipeline이 초기화되었는지 확인
     * 5. Viewport가 설정되었는지 확인
     */
    @Test
    fun testTextInputAndRendering() {
        scenario.onActivity { activity ->
            // Given: 앱 실행 (onCreate()에서 초기화 완료)

            // When: 텍스트 입력
            activity.runOnUiThread {
                activity.viewModel.insertText("Hello World from E2E Test")
            }

            // 렌더링 대기 (UI 스레드 동기화)
            Thread.sleep(100)

            // Then: RenderingPipeline이 초기화되었는지 확인
            val renderingPipeline = activity.mainEditorView.renderingPipeline
            assertNotNull("RenderingPipeline should be initialized", renderingPipeline)

            // ViewportManager가 초기화되었는지 확인
            val viewport = renderingPipeline.viewportManager.getViewport()
            assertTrue("Viewport width should be > 0", viewport.width() > 0)
            assertTrue("Viewport height should be > 0", viewport.height() > 0)

            // Document에 텍스트가 삽입되었는지 확인
            val document = activity.viewModel.textEditorEngine.getDocument()
            val text = document.sections[0].paragraphs[0].getText()
            assertTrue("Text should be inserted", text.contains("Hello World"))

            // 커서 위치 확인 (텍스트 끝에 있어야 함)
            val cursor = activity.viewModel.textEditorEngine.getCursor()
            assertTrue("Cursor should be at end of text", cursor.offset > 0)
        }
    }

    /**
     * TC-E2E-002: 텍스트 입력 → 스크롤 → Viewport 업데이트 → 렌더링 정상 동작
     *
     * 시나리오:
     * 1. 긴 텍스트 입력 (50줄)
     * 2. 스크롤 시뮬레이션 (ViewportManager.setViewport())
     * 3. Viewport가 업데이트되었는지 확인
     * 4. RenderingPipeline이 정상 동작하는지 확인
     */
    @Test
    fun testScrollAndViewportUpdate() {
        scenario.onActivity { activity ->
            // Given: 앱 실행

            // When: 긴 텍스트 입력 (50줄)
            activity.runOnUiThread {
                repeat(50) { index ->
                    activity.viewModel.insertText("Line $index - This is a test line for scrolling\n")
                }

                // 스크롤 시뮬레이션 (Viewport 업데이트)
                val newViewport = Rect(0, 500, 1080, 1920)
                activity.mainEditorView.renderingPipeline.viewportManager.setViewport(newViewport)
            }

            // 렌더링 대기
            Thread.sleep(100)

            // Then: Viewport가 업데이트되었는지 확인
            val viewport = activity.mainEditorView.renderingPipeline.viewportManager.getViewport()
            assertEquals("Viewport top should be 500", 500, viewport.top)
            assertEquals("Viewport left should be 0", 0, viewport.left)
            assertEquals("Viewport right should be 1080", 1080, viewport.right)
            assertEquals("Viewport bottom should be 1920", 1920, viewport.bottom)

            // Document에 50개 단락이 생성되었는지 확인 (50줄 + 초기 1줄 = 51줄, 하지만 마지막 \n은 새 단락 생성)
            val document = activity.viewModel.textEditorEngine.getDocument()
            assertTrue("Document should have at least 50 paragraphs",
                document.sections[0].paragraphs.size >= 50)

            // RenderingPipeline이 정상 동작하는지 확인 (invalidate 호출 가능)
            activity.runOnUiThread {
                activity.mainEditorView.invalidate()
            }
            Thread.sleep(50)

            // 예외 없이 완료되면 성공
        }
    }

    /**
     * TC-E2E-003: 연속 텍스트 입력 (100자) → 성능 검증 (< 100ms)
     *
     * 시나리오:
     * 1. 100자 텍스트를 연속으로 입력
     * 2. 입력 시간 측정
     * 3. 100ms 이내에 완료되는지 확인
     *
     * 성능 목표:
     * - 100자 입력 + 렌더링 < 100ms
     * - Factory 패턴이 성능에 영향을 주지 않는지 검증
     */
    @Test
    fun testContinuousTextInputPerformance() {
        scenario.onActivity { activity ->
            // Given: 앱 실행
            val testText = "A".repeat(100) // 100자

            // When: 100자 텍스트 입력 (시간 측정)
            val startTime = System.currentTimeMillis()

            activity.runOnUiThread {
                activity.viewModel.insertText(testText)
            }

            // 렌더링 완료 대기
            Thread.sleep(50)

            val endTime = System.currentTimeMillis()
            val duration = endTime - startTime

            // Then: 100ms 이내에 완료되었는지 확인
            assertTrue(
                "Text input should complete within 100ms, but took ${duration}ms",
                duration < 100
            )

            // Document에 텍스트가 정확히 입력되었는지 확인
            val document = activity.viewModel.textEditorEngine.getDocument()
            val text = document.sections[0].paragraphs[0].getText()
            assertEquals("Text should be 100 characters", 100, text.length)

            // 커서 위치 확인
            val cursor = activity.viewModel.textEditorEngine.getCursor()
            assertEquals("Cursor should be at end of text", 100, cursor.offset)
        }
    }

    /**
     * TC-E2E-004: 앱 시작 → Factory로 RenderingPipeline 생성 → 컴포넌트 검증
     *
     * 시나리오:
     * 1. EditorActivity 시작
     * 2. Factory가 RenderingPipeline을 생성했는지 확인
     * 3. ViewportManager 단일 인스턴스 확인
     * 4. LayerManager가 초기화되었는지 확인
     */
    @Test
    fun testFactoryPipelineCreation() {
        scenario.onActivity { activity ->
            // Given: 앱 실행 (onCreate()에서 Factory.create() 호출)

            // When: RenderingPipeline 확인
            val renderingPipeline = activity.mainEditorView.renderingPipeline

            // Then: RenderingPipeline이 생성되었는지 확인
            assertNotNull("RenderingPipeline should be created by Factory", renderingPipeline)

            // ViewportManager가 초기화되었는지 확인
            val viewport = renderingPipeline.viewportManager.getViewport()
            assertNotNull("Viewport should be initialized", viewport)

            // LayerManager가 초기화되었는지 확인 (TextLayer, HandwritingLayer)
            // Reflection 사용하여 내부 LayerManager 확인
            val layerManagerField = renderingPipeline.javaClass.getDeclaredField("layerManager")
            layerManagerField.isAccessible = true
            val layerManager = layerManagerField.get(renderingPipeline)
            assertNotNull("LayerManager should be initialized", layerManager)
        }
    }

    /**
     * TC-E2E-005: 텍스트 입력 → 화면 회전 → 상태 복원 검증
     *
     * 시나리오:
     * 1. 텍스트 입력
     * 2. Activity 재생성 시뮬레이션 (Configuration change)
     * 3. Document 상태가 유지되는지 확인
     *
     * 참고:
     * - ActivityScenario.recreate()로 화면 회전 시뮬레이션
     * - ViewModel은 Configuration change 시 유지됨
     */
    @Test
    fun testConfigurationChangeStateRestoration() {
        scenario.onActivity { activity ->
            // Given: 텍스트 입력
            activity.runOnUiThread {
                activity.viewModel.insertText("Test text before rotation")
            }
            Thread.sleep(50)

            // Document에 텍스트가 입력되었는지 확인
            val textBeforeRecreate = activity.viewModel.textEditorEngine.getDocument()
                .sections[0].paragraphs[0].getText()
            assertEquals("Test text before rotation", textBeforeRecreate)
        }

        // When: Activity 재생성 (화면 회전 시뮬레이션)
        scenario.recreate()
        Thread.sleep(100)

        scenario.onActivity { activity ->
            // Then: Document 상태가 유지되는지 확인 (ViewModel 유지)
            val textAfterRecreate = activity.viewModel.textEditorEngine.getDocument()
                .sections[0].paragraphs[0].getText()
            assertEquals("Text should be preserved after rotation",
                "Test text before rotation", textAfterRecreate)

            // RenderingPipeline이 재초기화되었는지 확인
            val renderingPipeline = activity.mainEditorView.renderingPipeline
            assertNotNull("RenderingPipeline should be re-initialized after rotation",
                renderingPipeline)
        }
    }
}
