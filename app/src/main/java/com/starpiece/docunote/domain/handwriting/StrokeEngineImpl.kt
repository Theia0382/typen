package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * [StrokeEngine] 의 표준 구현 — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 2).
 *
 * # 책임 (builder-only)
 *
 * 사용자 펜 입력 (touch down → move → up) 을 internal mutable state 에 누적하여
 * [endStroke] 에서 immutable [StrokeElement] 를 산출합니다. Document mutation 책임은
 * 보유하지 않으며 (v1 의 `Paragraph.addElement` 직접 호출 패턴 폐기), 호출자가
 * [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 Page.overlays 추가
 * 를 dispatch 합니다.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 2 — Tier B-1)
 *
 * - v1 `Stroke` (`handwriting/model/Stroke.kt`) → v2 [StrokeElement] (PageElement sealed
 *   자식 1/3) 직접 산출.
 * - v1 `Document` 인자 의존 → 폐기 (Document mutation 책임 제거 — Page.overlays 추가는
 *   EditorEngine.execute 4-step atomic transaction 으로 통합).
 * - v1 `Paragraph` 인자 의존 → 폐기 (손글씨는 v2 에서 Page.overlays 에 보유, Paragraph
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
     * # bounds 산출 정책 (I-PE1 invariant 보장)
     *
     * 누적된 point 의 (x, y) min/max 로부터 [RectEMU] 를 산출합니다. 단일 점 또는 동일
     * 좌표 점 stroke 의 경우 width / height 가 0 이 되어 [com.starpiece.docunote.domain.document.exception.DomainInvariantViolation]
     * (I-PE1) 이 발생할 수 있으므로, [BOUNDS_EPSILON_EMU] 만큼의 padding 을 자동 적용
     * 합니다 (1 EMU = 1/914400 inch — 시각적 영향 없음).
     */
    private fun buildStrokeElementFromBuffer(
        buffer: List<StrokePoint>
    ): StrokeElement {
        val xs = buffer.map { it.x }
        val ys = buffer.map { it.y }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()

        // I-PE1 보장: width / height > 0 (단일 점 / 정지 stroke padding 적용).
        // NOTE: StrokePoint.x/y는 Stage 1 시점에 Int 보존 (164 영역에서 Long 격상 예정).
        // RectEMU(Long) 시그니처 cascade로 .toLong() 변환 — 164 진행 시 자연 해소.
        val left = minX
        val top = minY
        val right = if (maxX > minX) maxX else minX + BOUNDS_EPSILON_EMU
        val bottom = if (maxY > minY) maxY else minY + BOUNDS_EPSILON_EMU

        val bounds = RectEMU(left = left, top = top, right = right, bottom = bottom)

        return StrokeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = DEFAULT_Z_ORDER,
            penType = penConfig.penType,
            color = penConfig.color,
            baseWidth = penConfig.baseWidth,
            points = buffer.toList()  // immutable snapshot
        )
    }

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

        /**
         * bounds padding (EMU) — I-PE1 invariant 보장을 위한 epsilon (Long, dnote-format-spec v2.4 §6.6.2 정합).
         */
        const val BOUNDS_EPSILON_EMU = 1L

        /**
         * 신규 [StrokeElement] 의 default zOrder — 기존 overlay 위에 그려지도록 큰 값.
         *
         * 정확한 zOrder 정렬은 호출자 (HandwritingViewModel / EditorViewModel) 가 Page
         * 안 기존 overlay 들의 max(zOrder) + 1 등으로 산정하여 [StrokeElement.zOrder]
         * 를 갱신할 수 있습니다 (immutable copy + ElementId 보존).
         */
        const val DEFAULT_Z_ORDER = 0
    }
}
