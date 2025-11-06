package com.starpiece.docunote.presentation.handwriting.compose

import android.graphics.Color
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*

/**
 * InkStrokeManager 단위 테스트
 *
 * Phase 3 Stage 3: State Holder 로직 검증
 *
 * **테스트 범위**:
 * - 스트로크 추가/삭제/전체 삭제
 * - Live Stroke 관리
 * - 스트로크 검색 및 조회
 * - 상태 초기화
 *
 * **실행 방법**:
 * ```bash
 * ./gradlew test --tests InkStrokeManagerTest
 * ```
 *
 * @see InkStrokeManager
 */
class InkStrokeManagerTest {

    private lateinit var manager: InkStrokeManager
    private lateinit var testStroke1: Stroke
    private lateinit var testStroke2: Stroke

    @Before
    fun setup() {
        manager = InkStrokeManager()

        testStroke1 = Stroke(
            id = "stroke-1",
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 2.0f
        ).apply {
            addPoint(StrokePoint(x = 0, y = 0, pressure = 1.0f))
            addPoint(StrokePoint(x = 1000000, y = 1000000, pressure = 1.0f))
        }

        testStroke2 = Stroke(
            id = "stroke-2",
            penType = PenType.PRESSURE_PEN,
            color = Color.BLUE,
            baseWidth = 3.0f
        ).apply {
            addPoint(StrokePoint(x = 500000, y = 500000, pressure = 0.5f))
            addPoint(StrokePoint(x = 1500000, y = 1500000, pressure = 1.0f))
        }
    }

    // ========================================
    // 스트로크 추가 테스트
    // ========================================

    @Test
    fun addStroke_addsStrokeToList() {
        manager.addStroke(testStroke1)

        assertEquals(1, manager.getStrokeCount())
        assertTrue(manager.hasStrokes())
        assertEquals(testStroke1, manager.strokes[0])
    }

    @Test
    fun addStroke_multipleStrokes_addsInOrder() {
        manager.addStroke(testStroke1)
        manager.addStroke(testStroke2)

        assertEquals(2, manager.getStrokeCount())
        assertEquals(testStroke1, manager.strokes[0])
        assertEquals(testStroke2, manager.strokes[1])
    }

    // ========================================
    // 스트로크 삭제 테스트
    // ========================================

    @Test
    fun removeStroke_existingStroke_removesSuccessfully() {
        manager.addStroke(testStroke1)
        manager.addStroke(testStroke2)

        val result = manager.removeStroke("stroke-1")

        assertTrue(result)
        assertEquals(1, manager.getStrokeCount())
        assertEquals(testStroke2, manager.strokes[0])
    }

    @Test
    fun removeStroke_nonExistingStroke_returnsFalse() {
        manager.addStroke(testStroke1)

        val result = manager.removeStroke("non-existing")

        assertFalse(result)
        assertEquals(1, manager.getStrokeCount())
    }

    @Test
    fun clearStrokes_removesAllStrokes() {
        manager.addStroke(testStroke1)
        manager.addStroke(testStroke2)

        manager.clearStrokes()

        assertEquals(0, manager.getStrokeCount())
        assertFalse(manager.hasStrokes())
    }

    // ========================================
    // 스트로크 조회 테스트
    // ========================================

    @Test
    fun findStroke_existingStroke_returnsStroke() {
        manager.addStroke(testStroke1)
        manager.addStroke(testStroke2)

        val found = manager.findStroke("stroke-1")

        assertNotNull(found)
        assertEquals(testStroke1, found)
    }

    @Test
    fun findStroke_nonExistingStroke_returnsNull() {
        manager.addStroke(testStroke1)

        val found = manager.findStroke("non-existing")

        assertNull(found)
    }

    @Test
    fun getAllStrokes_returnsCorrectList() {
        manager.addStroke(testStroke1)
        manager.addStroke(testStroke2)

        val allStrokes = manager.getAllStrokes()

        assertEquals(2, allStrokes.size)
        assertEquals(testStroke1, allStrokes[0])
        assertEquals(testStroke2, allStrokes[1])
    }

    // ========================================
    // 상태 조회 테스트
    // ========================================

    @Test
    fun getStrokeCount_emptyManager_returnsZero() {
        assertEquals(0, manager.getStrokeCount())
    }

    @Test
    fun getStrokeCount_withStrokes_returnsCorrectCount() {
        manager.addStroke(testStroke1)
        manager.addStroke(testStroke2)

        assertEquals(2, manager.getStrokeCount())
    }

    @Test
    fun hasStrokes_emptyManager_returnsFalse() {
        assertFalse(manager.hasStrokes())
    }

    @Test
    fun hasStrokes_withStrokes_returnsTrue() {
        manager.addStroke(testStroke1)

        assertTrue(manager.hasStrokes())
    }

    @Test
    fun isDrawing_noLiveStroke_returnsFalse() {
        assertFalse(manager.isDrawing())
    }

    // ========================================
    // 스트로크 일괄 설정 테스트
    // ========================================

    @Test
    fun loadStrokes_replacesExistingStrokes() {
        manager.addStroke(testStroke1)

        val newStrokes = listOf(testStroke2)
        manager.loadStrokes(newStrokes)

        assertEquals(1, manager.getStrokeCount())
        assertEquals(testStroke2, manager.strokes[0])
    }

    @Test
    fun loadStrokes_emptyList_clearsStrokes() {
        manager.addStroke(testStroke1)

        manager.loadStrokes(emptyList())

        assertEquals(0, manager.getStrokeCount())
        assertFalse(manager.hasStrokes())
    }

    // ========================================
    // 상태 초기화 테스트
    // ========================================

    @Test
    fun reset_clearsAllState() {
        manager.addStroke(testStroke1)
        manager.setLiveStroke(null)

        manager.reset()

        assertEquals(0, manager.getStrokeCount())
        assertFalse(manager.hasStrokes())
        assertNull(manager.liveStroke)
        assertFalse(manager.isDrawing())
    }

    // ========================================
    // 통합 시나리오 테스트
    // ========================================

    @Test
    fun scenario_normalDrawingFlow() {
        // 1. 초기 상태 확인
        assertEquals(0, manager.getStrokeCount())

        // 2. 첫 번째 스트로크 완료
        manager.addStroke(testStroke1)
        assertEquals(1, manager.getStrokeCount())

        // 3. 두 번째 스트로크 완료
        manager.addStroke(testStroke2)
        assertEquals(2, manager.getStrokeCount())

        // 4. 모든 스트로크 조회
        val allStrokes = manager.getAllStrokes()
        assertEquals(2, allStrokes.size)
    }

    @Test
    fun scenario_undoOperation() {
        manager.addStroke(testStroke1)
        manager.addStroke(testStroke2)

        // Undo: 마지막 스트로크 제거
        manager.removeStroke("stroke-2")

        assertEquals(1, manager.getStrokeCount())
        assertEquals(testStroke1, manager.strokes[0])
    }

    @Test
    fun scenario_clearAll() {
        manager.addStroke(testStroke1)
        manager.addStroke(testStroke2)

        // 모두 지우기
        manager.clearStrokes()

        assertEquals(0, manager.getStrokeCount())
        assertFalse(manager.hasStrokes())
    }

    @Test
    fun scenario_documentLoad() {
        // 문서 로드: 기존 스트로크 일괄 설정
        val loadedStrokes = listOf(testStroke1, testStroke2)
        manager.loadStrokes(loadedStrokes)

        assertEquals(2, manager.getStrokeCount())
        assertEquals(testStroke1, manager.strokes[0])
        assertEquals(testStroke2, manager.strokes[1])
    }

    @Test
    fun scenario_newDocument() {
        manager.addStroke(testStroke1)

        // 새 문서 시작: 모든 상태 초기화
        manager.reset()

        assertEquals(0, manager.getStrokeCount())
    }
}
