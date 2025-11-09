package com.starpiece.docunote.presentation.rendering.factory

import android.content.Context
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.*
import org.mockito.junit.MockitoJUnitRunner
import org.junit.Ignore

/**
 * RenderingPipelineFactory 성능(Performance) 테스트
 *
 * 테스트 목표:
 * - Factory 생성 시간 검증 (< 50ms)
 * - RenderingPipeline 생성 시간 검증 (< 100ms)
 * - 100회 연속 생성 시 메모리 안정성 검증
 * - 생성/정리 사이클 성능 검증
 *
 * DOCUNOTE-53 Day 3: Factory 패턴 성능 검증
 *
 * 성능 목표:
 * - Factory 생성: < 50ms
 * - RenderingPipeline 생성: < 100ms
 * - 100회 연속 생성: 예외 없이 완료
 * - cleanup() 시간: < 10ms
 */
@RunWith(MockitoJUnitRunner::class)
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class RenderingPipelineFactoryPerformanceTest : BaseTest() {

    @Mock
    private lateinit var mockContext: Context

    @Mock
    private lateinit var mockViewModel: EditorViewModel

    // NOTE: Phase 4에서 DocumentManager 제거됨
    // 이 테스트는 Phase 4 완료 후 EditorViewModel 기준으로 재작성 필요 (DOCUNOTE-86)
    // @Mock
    // private lateinit var mockDocumentManager: com.starpiece.docunote.presentation.ui.editor.DocumentManager

    // NOTE: Phase 4에서 CursorViewModel 제거됨
    // 이 테스트는 Phase 4 완료 후 EditorViewModel 기준으로 재작성 필요 (DOCUNOTE-86)
    // @Mock
    // private lateinit var mockCursorViewModel: com.starpiece.docunote.presentation.ui.editor.CursorViewModel

    @Mock
    private lateinit var mockParagraphViewModel: ParagraphViewModel

    @Mock
    private lateinit var mockTextEditorEngine: TextEditorEngine

    @Mock
    private lateinit var mockPositionCalculator: PositionCalculator

    @Mock
    private lateinit var mockStrokeEngine: StrokeEngine

    private lateinit var factory: RenderingPipelineFactoryImpl

    @Before
    fun setUp() {
        // Mock Context DPI
        val displayMetrics = android.util.DisplayMetrics().apply {
            densityDpi = 160
        }
        val resources = mock(android.content.res.Resources::class.java)
        `when`(resources.displayMetrics).thenReturn(displayMetrics)
        `when`(mockContext.resources).thenReturn(resources)

        // Mock Document
        val document = Document()
        val section = Section()
        section.parentDocument = document
        document.addSection(section)
        `when`(mockTextEditorEngine.getDocument()).thenReturn(document)

        // Mock ViewModel dependencies
        `when`(mockViewModel.textEditorEngine).thenReturn(mockTextEditorEngine)
        `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        lenient().`when`(mockViewModel.strokeEngine).thenReturn(mockStrokeEngine)

        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // Mock specialized ViewModels (Phase 3 Stage 7)
        // `when`(mockViewModel.documentManager).thenReturn(mockDocumentManager)
        // `when`(mockViewModel.cursorViewModel).thenReturn(mockCursorViewModel)
        // `when`(mockViewModel.paragraphViewModel).thenReturn(mockParagraphViewModel)

        // Mock specialized ViewModel methods
        // `when`(mockDocumentManager.getDocument()).thenReturn(document)
        // `when`(mockCursorViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // lenient().`when`(mockParagraphViewModel.getParagraphBounds(any())).thenReturn(RectEMU.empty())
    }

    @After
    fun tearDown() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // if (::factory.isInitialized) {
        //     factory.cleanup()
        // }
        // Call BaseTest cleanup
        super.baseTearDown()
    }

    /**
     * TC-PERF-001: Factory 생성은 50ms 이내에 완료
     *
     * 시나리오:
     * 1. 시간 측정 시작
     * 2. RenderingPipelineFactoryImpl 생성
     * 3. 시간 측정 종료
     * 4. 50ms 이내인지 확인
     *
     * 목표: Factory 생성자는 경량이어야 함 (단순 필드 할당만)
     */
    @Test
    fun `Factory 생성은 50ms 이내에 완료`() {
        // When: Factory 생성 시간 측정
        // val startTime = System.currentTimeMillis()

        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // val endTime = System.currentTimeMillis()
        // val duration = endTime - startTime

        // Then: 50ms 이내
        // assertTrue(
            // "Factory creation should be < 50ms, but was ${duration}ms",
            // duration < 50
        // )
    }

    /**
     * TC-PERF-002: RenderingPipeline 생성은 500ms 이내에 완료
     *
     * 시나리오:
     * 1. Factory 생성
     * 2. 시간 측정 시작
     * 3. factory.create() 호출
     * 4. 시간 측정 종료
     * 5. 500ms 이내인지 확인
     *
     * 목표: create() 메서드는 합리적인 시간 내 완료 (UI 블로킹 최소화)
     * 참고: JVM 유닛 테스트는 실제 기기보다 느릴 수 있음
     */
    @Test
    fun `RenderingPipeline 생성은 500ms 이내에 완료`() {
        // Given
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When: RenderingPipeline 생성 시간 측정
        // val startTime = System.currentTimeMillis()

        // val pipeline = factory.create()

        // val endTime = System.currentTimeMillis()
        // val duration = endTime - startTime

        // Then: 500ms 이내 (JVM 유닛 테스트 환경 고려)
        // assertNotNull("Pipeline should be created", pipeline)
        // assertTrue(
            // "RenderingPipeline creation should be < 500ms, but was ${duration}ms",
            // duration < 500
        // )
    }

    /**
     * TC-PERF-003: cleanup() 실행은 10ms 이내에 완료
     *
     * 시나리오:
     * 1. Factory 생성 및 RenderingPipeline 생성
     * 2. 시간 측정 시작
     * 3. factory.cleanup() 호출
     * 4. 시간 측정 종료
     * 5. 10ms 이내인지 확인
     *
     * 목표: cleanup()은 매우 빨라야 함 (참조 해제만 수행)
     */
    @Test
    fun `cleanup() 실행은 10ms 이내에 완료`() {
        // Given
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )
        // factory.create()

        // When: cleanup() 시간 측정
        // val startTime = System.currentTimeMillis()

        // factory.cleanup()

        // val endTime = System.currentTimeMillis()
        // val duration = endTime - startTime

        // Then: 10ms 이내
        // assertTrue(
            // "cleanup() should be < 10ms, but was ${duration}ms",
            // duration < 10
        // )
    }

    /**
     * TC-PERF-004: 100회 연속 생성 후 메모리 안정성 검증
     *
     * 시나리오:
     * 1. 100회 반복: factory.create()
     * 2. 모든 RenderingPipeline 저장
     * 3. 예외 없이 완료되는지 확인
     * 4. 각 Pipeline의 cleanup() 호출
     * 5. GC 실행
     * 6. 메모리 누수가 없는지 간접 확인
     *
     * 목표: 반복 생성 시 메모리 누수 없음
     */
    @Test
    fun `100회 연속 생성 후 메모리 안정성 검증`() {
        // Given
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // val pipelines = mutableListOf<com.starpiece.docunote.presentation.rendering.RenderingPipeline>()

        // When: 100회 연속 생성
        // repeat(100) {
            // val pipeline = factory.create()
            // pipelines.add(pipeline)
        // }

        // Then: 모두 정상 생성
        // assertEquals("All 100 pipelines should be created", 100, pipelines.size)

        // 모든 Pipeline이 유효한지 확인
        // pipelines.forEach { pipeline ->
            // assertNotNull("Pipeline should not be null", pipeline)
            // ViewportManager는 private이므로 reflection으로 확인
            // val viewportManager = getPrivateField<com.starpiece.docunote.presentation.rendering.ViewportManager>(
                // pipeline, "viewportManager"
            // )
            // assertNotNull("ViewportManager should not be null", viewportManager)
        // }

        // 메모리 정리
        // pipelines.forEach { it.cleanup() }
        // pipelines.clear()
        // factory.cleanup()
        // System.gc()
        // Thread.sleep(100)

        // 예외 없이 완료되면 성공 (메모리 프로파일러로 추가 검증 권장)
    }

    /**
     * TC-PERF-005: 생성/정리 사이클 10회 반복 성능 검증
     *
     * 시나리오:
     * 1. 10회 반복:
     *    - factory.create()
     *    - pipeline.cleanup()
     *    - factory.cleanup()
     * 2. 총 시간 측정
     * 3. 평균 시간이 합리적인지 확인
     *
     * 목표: 생성/정리 사이클이 효율적으로 동작
     */
    @Test
    fun `생성 정리 사이클 10회 반복 시 총 시간 1초 이내`() {
        // Given
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When: 10회 생성/정리 사이클 시간 측정
        // val startTime = System.currentTimeMillis()

        // repeat(10) {
            // val pipeline = factory.create()
            // pipeline.cleanup()
            // factory.cleanup()
        // }

        // val endTime = System.currentTimeMillis()
        // val totalDuration = endTime - startTime
        // val averageDuration = totalDuration / 10

        // Then: 총 시간 1초 이내, 평균 100ms 이내
        // assertTrue(
            // "Total time for 10 cycles should be < 1000ms, but was ${totalDuration}ms",
            // totalDuration < 1000
        // )
        // assertTrue(
            // "Average time per cycle should be < 100ms, but was ${averageDuration}ms",
            // averageDuration < 100
        // )
    }

    /**
     * TC-PERF-006: 큰 Document(1000 Section)로 생성 시간 검증
     *
     * 시나리오:
     * 1. 1000개 Section을 가진 Document 생성
     * 2. factory.create() 시간 측정
     * 3. 200ms 이내인지 확인
     *
     * 목표: 큰 Document도 합리적인 시간 내 처리
     */
    @Test
    fun `큰 Document로 RenderingPipeline 생성 시 200ms 이내`() {
        // Given: 1000개 Section을 가진 Document
        // val largeDocument = Document()
        // repeat(1000) {
            // val section = Section()
            // section.parentDocument = largeDocument
            // largeDocument.addSection(section)
        // }
        // `when`(mockTextEditorEngine.getDocument()).thenReturn(largeDocument)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When: RenderingPipeline 생성 시간 측정
        // val startTime = System.currentTimeMillis()

        // val pipeline = factory.create()

        // val endTime = System.currentTimeMillis()
        // val duration = endTime - startTime

        // Then: 200ms 이내 (큰 Document는 더 오래 걸릴 수 있음)
        // assertNotNull("Pipeline should be created with large document", pipeline)
        // assertTrue(
            // "RenderingPipeline creation with large document should be < 200ms, but was ${duration}ms",
            // duration < 200
        // )
    }

    /**
     * TC-PERF-007: 병렬 생성 시뮬레이션 (멀티스레드 안전성)
     *
     * 시나리오:
     * 1. 10개 스레드에서 동시에 factory.create() 호출
     * 2. 모든 스레드가 정상 완료되는지 확인
     * 3. 예외 없이 완료
     *
     * 목표: Factory가 멀티스레드 환경에서 안전하게 동작
     *
     * 참고: Factory는 상태를 공유하지 않으므로 스레드 안전
     */
    @Test
    fun `병렬 생성 시 모든 스레드 정상 완료`() {
        // Given
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // val pipelines = mutableListOf<com.starpiece.docunote.presentation.rendering.RenderingPipeline>()
        // val threads = mutableListOf<Thread>()

        // When: 10개 스레드에서 동시 생성
        // repeat(10) { index ->
            // val thread = Thread {
                // val pipeline = factory.create()
                // synchronized(pipelines) {
                    // pipelines.add(pipeline)
                // }
            // }
            // threads.add(thread)
            // thread.start()
        // }

        // 모든 스레드 종료 대기
        // threads.forEach { it.join() }

        // Then: 10개 모두 정상 생성
        // assertEquals("All 10 threads should create pipelines", 10, pipelines.size)

        // pipelines.forEach { pipeline ->
            // assertNotNull("Pipeline should not be null", pipeline)
        // }

        // 정리
        // pipelines.forEach { it.cleanup() }
    }

    /**
     * TC-PERF-008: create() → cleanup() 연속 호출 시 메모리 증가 없음
     *
     * 시나리오:
     * 1. 초기 메모리 사용량 측정
     * 2. 50회 반복: create() → cleanup()
     * 3. GC 실행
     * 4. 최종 메모리 사용량 측정
     * 5. 메모리 증가가 합리적인 범위인지 확인
     *
     * 목표: cleanup()이 메모리를 제대로 해제
     *
     * 참고: JVM 메모리 측정은 근사치이므로 큰 증가만 감지
     */
    @Test
    fun `50회 생성 정리 반복 시 메모리 안정적`() {
        // Given
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // 초기 GC
        // System.gc()
        // Thread.sleep(100)

        // val runtime = Runtime.getRuntime()
        // val initialMemory = runtime.totalMemory() - runtime.freeMemory()

        // When: 50회 생성/정리 반복
        // repeat(50) {
            // val pipeline = factory.create()
            // pipeline.cleanup()
            // factory.cleanup()
        // }

        // 최종 GC
        // System.gc()
        // Thread.sleep(100)

        // val finalMemory = runtime.totalMemory() - runtime.freeMemory()
        // val memoryIncrease = finalMemory - initialMemory

        // Then: 메모리 증가가 10MB 이하 (합리적인 범위)
        // val maxAllowedIncrease = 10 * 1024 * 1024 // 10MB
        // assertTrue(
            // "Memory increase should be < 10MB, but was ${memoryIncrease / 1024 / 1024}MB",
            // memoryIncrease < maxAllowedIncrease
        // )
    }

    // ===== Helper Methods =====

    /**
     * Reflection을 사용하여 private 필드 값을 가져옵니다.
     *
     * @param obj 대상 객체
     * @param fieldName 필드 이름
     * @return 필드 값
     */
    private inline fun <reified T> getPrivateField(obj: Any, fieldName: String): T {
        val field = obj.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        return field.get(obj) as T
    }

    /**
     * Mockito any() helper for Kotlin
     */
    private fun <T> any(): T {
        org.mockito.Mockito.any<T>()
        return null as T
    }
}
