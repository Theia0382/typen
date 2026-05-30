package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.StrokePoint

/**
 * [StrokeEngine] 의 표준 구현 — Page-First Domain Model.
 *
 * # 책임 (builder-only)
 *
 * 사용자 펜 입력 (touch down → move → up) 을 internal mutable state 에 누적하여
 * [endStroke] 에서 immutable [StrokeElement] 를 산출합니다. Document mutation 책임은
 * 보유하지 않으며 (legacy `Paragraph.addElement` 직접 호출 패턴 폐기), 호출자가
 * [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 Page.overlays 추가
 * 를 dispatch 합니다.
 *
 * # 도메인 모델
 *
 * - legacy `Stroke` (`handwriting/model/Stroke.kt`) → [StrokeElement] (PageElement sealed
 *   자식 1/3) 직접 산출.
 * - legacy `Document` 인자 의존 → 폐기 (Document mutation 책임 제거 — Page.overlays 추가는
 *   EditorEngine.execute 4-step atomic transaction 으로 통합).
 * - legacy `Paragraph` 인자 의존 → 폐기 (손글씨는 현재 Page.overlays 에 보유, Paragraph
 *   계층과 분리 — Page-First 정합).
 *
 * @property penConfigInitial 엔진 시작 시점의 [PenConfig] (이후 [setPenConfig] 로 변경 가능).
 */
class StrokeEngineImpl(
    penConfigInitial: PenConfig = PenConfig.default()
) : StrokeEngine {

    /**
     * 진행 중인 stroke 의 누적 point list (mutable internal state).
     *
     * [endStroke] 에서 immutable [StrokeElement] 산출 시 본 list 로부터 새 [List]
     * 인스턴스를 생성하여 [StrokeElement.points] 에 보유시킵니다 (immutable 보장).
     */
    private var pointBuffer: MutableList<StrokePoint>? = null

    /**
     * 현재 펜 설정.
     */
    private var penConfig: PenConfig = penConfigInitial

    /**
     * 그리기 진행 중 여부 (state machine 안전성).
     */
    private var isDrawing: Boolean = false

    override fun startStroke(x: Long, y: Long, pressure: Float) {
        require(!isDrawing) { "Cannot start new stroke while drawing" }

        isDrawing = true
        pointBuffer = mutableListOf<StrokePoint>().apply {
            add(createStrokePoint(x, y, pressure))
        }
    }

    override fun continueStroke(x: Long, y: Long, pressure: Float) {
        require(isDrawing) { "No stroke in progress" }
        val buffer = pointBuffer
        require(buffer != null) { "Point buffer is null" }

        buffer.add(createStrokePoint(x, y, pressure))
    }

    override fun endStroke(): StrokeElement {
        require(isDrawing) { "No stroke in progress" }
        val buffer = pointBuffer
        require(buffer != null) { "Point buffer is null" }

        if (buffer.size < MIN_VALID_POINT_COUNT) {
            // 유효하지 않은 stroke (point 부족) — 상태 초기화 후 예외.
            pointBuffer = null
            isDrawing = false
            throw IllegalStateException(
                "Stroke validation failed: needs at least $MIN_VALID_POINT_COUNT points " +
                    "(got ${buffer.size})"
            )
        }

        // immutable [StrokeElement] 산출 — point list 의 deep snapshot.
        val finishedElement = buildStrokeElementFromBuffer(buffer)

        // 상태 초기화
        pointBuffer = null
        isDrawing = false

        return finishedElement
    }

    override fun cancelStroke() {
        pointBuffer = null
        isDrawing = false
    }

    override fun getCurrentStroke(): StrokeElement? {
        val buffer = pointBuffer ?: return null
        if (buffer.size < MIN_VALID_POINT_COUNT) return null
        // 진행 중 stroke 의 intermediate snapshot — live preview 용.
        return buildStrokeElementFromBuffer(buffer)
    }

    override fun getPenConfig(): PenConfig = penConfig

    override fun setPenConfig(config: PenConfig) {
        require(config.validate()) { "Invalid pen config" }
        penConfig = config
    }

    /**
     * point buffer 로부터 immutable [StrokeElement] 인스턴스를 산출합니다.
     *
     * [StrokeElement.Companion.create] factory 에 위임 (SSoT).
     */
    private fun buildStrokeElementFromBuffer(
        buffer: List<StrokePoint>
    ): StrokeElement = StrokeElement.create(
        points = buffer.toList(),
        penType = penConfig.penType,
        color = penConfig.color,
        baseWidth = penConfig.baseWidth
    )

    /**
     * StrokePoint 생성 — 좌표와 필압 정보로 새 [StrokePoint] 를 산출합니다.
     *
     * @param x page-local EMU 좌표 X (Long, dnote-format-spec v2.4 §6.6.2 정합).
     * @param y page-local EMU 좌표 Y (Long).
     * @param pressure 필압 값 (0.0 ~ 1.0, 자동 clamp).
     */
    private fun createStrokePoint(x: Long, y: Long, pressure: Float): StrokePoint {
        return StrokePoint(
            x = x,
            y = y,
            pressure = pressure.coerceIn(0.0f, 1.0f),
            timestamp = System.currentTimeMillis()
        )
    }

    private companion object {
        /**
         * 최소 유효 point 개수 — Catmull-Rom 보간이 의미를 가지는 최소치.
         */
        const val MIN_VALID_POINT_COUNT = 2
    }
}
