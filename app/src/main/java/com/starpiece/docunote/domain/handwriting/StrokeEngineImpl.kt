package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import java.util.UUID

/**
 * StrokeEngine 기본 구현
 *
 * 손글씨 스트로크의 생성 및 관리를 담당합니다.
 *
 * MVP Phase 2:
 * - 기본 스트로크 생성 및 관리
 * - 펜 설정 관리
 * - Paragraph 통합
 *
 * Phase 3+:
 * - 스트로크 선택/이동/삭제
 * - Undo/Redo 지원 (Command 패턴)
 * - 스트로크 최적화 (Douglas-Peucker)
 *
 * @property document 대상 문서
 */
class StrokeEngineImpl(
    private val document: Document
) : StrokeEngine {

    // 현재 그리는 중인 스트로크
    private var currentStroke: Stroke? = null

    // 스트로크가 속할 Paragraph
    private var targetParagraph: Paragraph? = null

    // 현재 펜 설정
    private var penConfig: PenConfig = PenConfig.default()

    // 그리기 상태
    private var isDrawing: Boolean = false

    override fun startStroke(x: Int, y: Int, pressure: Float, targetParagraph: Paragraph) {
        require(!isDrawing) { "Cannot start new stroke while drawing" }
        require(document.sections.any { section ->
            section.paragraphs.contains(targetParagraph)
        }) {
            "Target paragraph not found in document"
        }

        this.targetParagraph = targetParagraph
        this.isDrawing = true

        // 새 스트로크 생성
        currentStroke = Stroke(
            id = UUID.randomUUID().toString(),
            _points = mutableListOf(),
            penType = penConfig.penType,
            color = penConfig.color,
            baseWidth = penConfig.baseWidth
        ).apply {
            addPoint(createStrokePoint(x, y, pressure))
        }
    }

    override fun continueStroke(x: Int, y: Int, pressure: Float) {
        require(isDrawing) { "No stroke in progress" }
        require(currentStroke != null) { "Current stroke is null" }

        currentStroke?.addPoint(createStrokePoint(x, y, pressure))
    }

    override fun endStroke(): Stroke {
        require(isDrawing) { "No stroke in progress" }
        require(currentStroke != null) { "Current stroke is null" }

        val finishedStroke = currentStroke!!

        // 스트로크 유효성 검증
        if (!finishedStroke.validate()) {
            // 유효하지 않은 스트로크 (포인트 부족 등)
            // 상태 초기화 후 예외 발생
            currentStroke = null
            targetParagraph = null
            isDrawing = false
            throw IllegalStateException("Stroke validation failed: needs at least 2 points")
        }

        // DrawingElement 생성 및 Paragraph에 추가
        val drawingElement = finishedStroke.toDrawingElement()
        targetParagraph?.addElement(drawingElement)

        // 상태 초기화
        currentStroke = null
        targetParagraph = null
        isDrawing = false

        return finishedStroke
    }

    override fun cancelStroke() {
        currentStroke = null
        targetParagraph = null
        isDrawing = false
    }

    override fun getCurrentStroke(): Stroke? = currentStroke

    override fun getPenConfig(): PenConfig = penConfig

    override fun setPenConfig(config: PenConfig) {
        require(config.validate()) { "Invalid pen config" }
        penConfig = config
    }

    /**
     * StrokePoint 생성
     *
     * 좌표와 필압 정보로 StrokePoint를 생성합니다.
     * 필압 값은 0.0 ~ 1.0 범위로 정규화됩니다.
     *
     * @param x EMU 좌표 X
     * @param y EMU 좌표 Y
     * @param pressure 필압 값 (0.0 ~ 1.0)
     * @return StrokePoint 객체
     */
    private fun createStrokePoint(x: Int, y: Int, pressure: Float): StrokePoint {
        return StrokePoint(
            x = x,
            y = y,
            pressure = pressure.coerceIn(0.0f, 1.0f),
            timestamp = System.currentTimeMillis()
        )
    }
}
