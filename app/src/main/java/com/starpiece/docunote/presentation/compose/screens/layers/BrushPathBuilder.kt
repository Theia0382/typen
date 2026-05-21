package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Paint
import android.graphics.Path
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator

/**
 * 손글씨 stroke 의 Path / Paint / 임시 StrokeElement 산출 helper.
 *
 * # 영역 (DOCUNOTE-158 Iteration 12 Stage 1 신설)
 *
 * - **실시간 preview** ([InkPreviewLayer] — Stage 1) 와 **영구 stroke** ([com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer]
 *   — Stage 2) 의 Path / Paint 산출 본문 단일 SSoT.
 * - Pre-144 (`dced842`) [com.starpiece.docunote.presentation.compose.screens.layers] 영역의
 *   InkLayer (폐기) 의 `liveStrokeState.path` / `liveStrokeState.paint` 산출 본문 (configureLivePaint
 *   §부록 B.4 정합) 정확한 회복 경로.
 *
 * # DOCUNOTE-158 Iteration 12 Stage 1 사용자 결정 정합
 *
 * | Code | 적용 |
 * |------|------|
 * | **D_ITER12-1 = A** | RC-RT-PIPELINE — Pre-144 LiveStrokeState path 정확한 회복 |
 * | **D_ITER12-2 = A** | RC-PRESSURE — DeterministicBrush variable-width outline 정합 회복 |
 * | **D_ITER12-3 = B** | 영구 + 실시간 통합 — Stage 1 / Stage 2 동일 helper 활용 (Stage 2 영역) |
 * | **UDQ_ITER12-1 = A** | Path 매 frame 신규 산출 — KISS + Pre-144 정합 |
 * | **UDQ_ITER12-3 = A** | helper 추출 — DRY + 영구 / 실시간 단일 path |
 * | **UDQ_ITER12-7 = A** | HIGHLIGHTER cap/join — ROUND/ROUND (Pre-144 정합) |
 *
 * # 책임 (SRP)
 *
 * 본 helper 는 다음 3 가지 책임을 가진다 — 모두 [PenType] 분기에 의존:
 *
 * 1. **buildLiveStrokeElement** — `List<StrokePoint>` + [PenConfig] → 임시 [StrokeElement] 산출.
 *    [com.starpiece.docunote.application.viewmodel.HandwritingViewModel.buildStrokeElement]
 *    (영구 stroke commit 시 산출 path) 의 *시각화 전용 정합 path* — 매 frame 신규 산출
 *    (UDQ_ITER12-1 = A — KISS + Pre-144 정합). [ElementId.generate] 활용 — 영구 저장 0
 *    (시각화만 활용, endLiveStroke 시 별도 [StrokeElement] 가 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay]
 *    로 dispatch).
 * 2. **buildPath** — [StrokeElement] → [Path] 산출. PenType 분기:
 *    - PEN / HIGHLIGHTER → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간 — 부드러운 곡선)
 *    - PRESSURE_PEN → [StrokePathGenerator.generateOutlinePath] (variable-width outline — 필압 반영)
 *    - ERASER → null ([InkPreviewLayer] 의 ERASER 분기 = drawCircle cursor 영역 — Path 산출 0)
 * 3. **configureLivePaint** — [Paint] 설정 (in-place — caller 의 reusablePaint 활용 정합).
 *    Pre-144 [configureLivePaint](file://...) §부록 B.4 정합:
 *    - PEN / HIGHLIGHTER → STROKE + ROUND cap + ROUND join + [DeterministicBrush.calculateWidth]
 *      (uniform width — pressure=0f) → [CoordinateSystem.pointToPixel]
 *    - PRESSURE_PEN → FILL (variable-width outline path 안 self-contained width — Stroke.strokeWidth 활용 0)
 *    - ERASER → false return (caller 의 ERASER 분기 = drawCircle cursor 영역 — Paint 설정 0)
 *    - alpha = profile.alpha (DeterministicBrush SSoT 정합 — UDQ_ITER10-2 의 PenConfig.alpha
 *      활용 path 는 폐기되고 Pre-144 profile.alpha 활용 path 회복)
 *
 * # 매 frame 신규 산출 (UDQ_ITER12-1 = A)
 *
 * Path / 임시 StrokeElement 는 매 frame 신규 산출되며 cache 하지 않는다 (KISS + YAGNI):
 *
 * - StrokePathGenerator 의 1000 points / 5ms 성능 목표 안 (120Hz 8.3ms budget 안)
 * - cache state 결선 추가 0 — Compose unidirectional data flow 정합 보존
 * - Pre-144 onHandwritingMove §부록 A.2 정합 (`reusablePath.reset()` + 매 frame 재빌드)
 *
 * 단, [Paint] 인스턴스는 caller 가 `remember { Paint() }` 로 보존하고 본 helper 의
 * [configureLivePaint] 가 in-place reset + reconfigure 하는 path 로 GC 압력 회피.
 *
 * # 영구 ↔ 실시간 시각 동등성 (D_ITER12-3 = B + UDQ_ITER12-3 = A)
 *
 * 본 helper 의 [buildPath] / [configureLivePaint] 는 Stage 1 ([InkPreviewLayer]) 과 Stage 2
 * ([com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer.render])
 * 동일 본문 활용 — Pre-144 의 영구 ↔ 실시간 동등성 자동 회복:
 *
 * | 측면 | Stage 1 (실시간) | Stage 2 (영구) | 동등성 |
 * |------|-----------------|----------------|--------|
 * | Path 산출 | [buildPath] | [buildPath] | 동등 |
 * | Paint Style | [configureLivePaint] | [configureLivePaint] | 동등 |
 * | strokeCap/Join | ROUND/ROUND | ROUND/ROUND | 동등 |
 * | strokeWidth | calculateWidth(pressure=0f) → pointToPixel | 동일 | 동등 |
 * | color | element.color (ERASER 시 caller 가 별도 처리) | 동일 | 동등 |
 * | alpha | profile.alpha | profile.alpha | 동등 |
 *
 * @see InkPreviewLayer
 * @see com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
 * @see StrokePathGenerator
 * @see DeterministicBrush
 */
internal object BrushPathBuilder {

    /**
     * 임시 [StrokeElement] 산출 (실시간 preview 시각화 정합).
     *
     * UDQ_ITER12-1 = A 정합 — 매 frame 신규 산출 (cache 0).
     *
     * [com.starpiece.docunote.application.viewmodel.HandwritingViewModel.buildStrokeElement]
     * 의 영구 stroke commit path 와 정합 (bounds 산출 + ElementId.generate + DEFAULT_Z_ORDER).
     * 단, 본 helper 는 시각화 전용 — endLiveStroke 시 dispatch 되는 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay]
     * 의 [StrokeElement] 와 별개 인스턴스 (영구 저장 0).
     *
     * # bounds invariant (I-PE1)
     *
     * [StrokeElement] 는 `bounds.width > 0 && bounds.height > 0` invariant 를 가진다.
     * 단일 point / 수평 line / 수직 line 케이스에서는 [BOUNDS_EPSILON_EMU] padding 자동 적용.
     *
     * @param points 누적된 [StrokePoint] list (page-local EMU 좌표 + 필압).
     *   [HandwritingViewModel.MIN_VALID_POINT_COUNT] 미만 케이스에서도 본 helper 는
     *   visualization 정합 path 를 보장 ([BOUNDS_EPSILON_EMU] padding 활용).
     * @param penType 펜 타입 ([PenType]).
     * @param color ARGB Int 색상 ([PenConfig.color]).
     * @param baseWidth 기본 선 굵기 (Points 단위 — [PenConfig.baseWidth]).
     * @return 임시 [StrokeElement] (시각화 전용 — 영구 저장 0).
     */
    fun buildLiveStrokeElement(
        points: List<StrokePoint>,
        penType: PenType,
        color: Int,
        baseWidth: Float
    ): StrokeElement {
        require(points.isNotEmpty()) {
            "buildLiveStrokeElement: points must not be empty (caller should guard early-return)"
        }

        // bounds 산출 — HandwritingViewModel.buildStrokeElement 정합 (I-PE1 invariant 보장).
        // NOTE: StrokePoint.x/y는 Stage 1 시점에 Int 보존 (164 영역). RectEMU(Long) cascade로 .toLong() 변환.
        var minX = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (point in points) {
            if (point.x < minX) minX = point.x
            if (point.x > maxX) maxX = point.x
            if (point.y < minY) minY = point.y
            if (point.y > maxY) maxY = point.y
        }
        val bounds = RectEMU(
            left = minX.toLong(),
            top = minY.toLong(),
            right = (if (maxX > minX) maxX else minX + BOUNDS_EPSILON_EMU).toLong(),
            bottom = (if (maxY > minY) maxY else minY + BOUNDS_EPSILON_EMU).toLong()
        )

        return StrokeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = DEFAULT_Z_ORDER,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            points = points
        )
    }

    /**
     * [StrokeElement] → [Path] 산출 ([PenType] 분기).
     *
     * # 분기 (Pre-144 정합)
     *
     * - **PEN / HIGHLIGHTER** → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간 —
     *   부드러운 곡선, 균일 굵기).
     * - **PRESSURE_PEN** → [StrokePathGenerator.generateOutlinePath] (variable-width outline path
     *   — 필압 반영. path 안에 width 가 인코딩되므로 [Paint.Style.FILL] 로 렌더링해야 함).
     * - **ERASER** → null ([InkPreviewLayer] 의 ERASER 분기 = drawCircle cursor 영역 — Path 산출 0).
     *
     * # 매 frame 신규 산출 (UDQ_ITER12-1 = A — KISS + Pre-144 정합)
     *
     * StrokePathGenerator 의 1000 points / 5ms 성능 목표 안 (120Hz 8.3ms budget 안). cache 결선 0.
     *
     * # reusePath path
     *
     * caller 가 `remember { Path() }` 로 보존한 [Path] 를 [reusePath] 로 전달하면
     * [StrokePathGenerator.generateOutlinePath] / [StrokePathGenerator.generateCenterPath] 의
     * `reusePath` 오버로드가 활용되어 GC 압력 최소화 (실시간 120Hz 정합).
     *
     * @param strokeElement 임시 [StrokeElement] ([buildLiveStrokeElement] 산출 결과).
     * @param strokePathGenerator [StrokePathGenerator] 인스턴스 (caller 의 dpi 의존 — `remember(dpi) { ... }` 정합).
     * @param reusePath 재사용할 [Path] 인스턴스 (caller 의 `remember { Path() }` — GC 압력 최소화).
     *   ERASER 케이스는 본 인자 활용 0.
     * @return [Path] 또는 null (ERASER 케이스).
     */
    fun buildPath(
        strokeElement: StrokeElement,
        strokePathGenerator: StrokePathGenerator,
        reusePath: Path
    ): Path? {
        return when (strokeElement.penType) {
            PenType.PRESSURE_PEN -> {
                // variable-width outline path — Style.FILL 로 렌더링 (path 안 width 인코딩).
                strokePathGenerator.generateOutlinePath(strokeElement, reusePath)
            }
            PenType.PEN, PenType.HIGHLIGHTER -> {
                // Catmull-Rom center path — Style.STROKE + ROUND cap 으로 렌더링.
                strokePathGenerator.generateCenterPath(strokeElement, reusePath)
            }
            PenType.ERASER -> {
                // ERASER cursor drawCircle 영역 — Path 산출 0.
                null
            }
        }
    }

    /**
     * [Paint] in-place 설정 (Pre-144 configureLivePaint §부록 B.4 정합).
     *
     * # PenType 별 본문
     *
     * | PenType | Style | Cap/Join | Width | Color | Alpha |
     * |---------|-------|----------|-------|-------|-------|
     * | PEN | STROKE | ROUND/ROUND | calculateWidth(pressure=0f) → pointToPixel | penConfig.color | profile.alpha (255) |
     * | PRESSURE_PEN | FILL | (불필요 — outline path FILL) | (path 안 인코딩) | penConfig.color | profile.alpha (255) |
     * | HIGHLIGHTER | STROKE | ROUND/ROUND (UDQ_ITER12-7 = A — Pre-144 정합) | calculateWidth(pressure=0f) × 3.0x widthMultiplier → pointToPixel | penConfig.color | profile.alpha (128) |
     * | ERASER | (caller 가 drawCircle cursor 처리 — false return) | — | — | — | — |
     *
     * # alpha SSoT (Pre-144 정합)
     *
     * alpha = `profile.alpha` (DeterministicBrush SSoT) — UDQ_ITER10-2 = A 의 [PenConfig.alphaFloat]
     * 활용 path 는 본 Iter 12 안 폐기되고 Pre-144 [DeterministicBrush.getProfile] 의 `alpha` 필드
     * 활용 path 회복. PenConfig.alpha 도메인 모델은 보존 (시각화 path 만 변경 — DRY 위반 차단).
     *
     * # in-place reset
     *
     * caller 의 `remember { Paint() }` 인스턴스를 [paint.reset] 후 reconfigure — GC 압력 최소화.
     * 매 frame 신규 [Paint] 인스턴스 생성 0.
     *
     * @param paint caller 의 reusable [Paint] 인스턴스 (in-place 변경).
     * @param penConfig 현재 [PenConfig] (penType / color / baseWidth 활용).
     * @param dpi 매체 dpi (Editor: `LocalDensity.current.density × 160f`).
     * @return true (PEN / PRESSURE_PEN / HIGHLIGHTER — drawPath 호출 정합) /
     *   false (ERASER — caller 가 drawCircle cursor 처리 영역).
     */
    fun configureLivePaint(
        paint: Paint,
        penConfig: PenConfig,
        dpi: Float
    ): Boolean {
        if (penConfig.penType == PenType.ERASER) {
            // ERASER cursor drawCircle 영역 — caller 가 별도 처리.
            return false
        }

        val profile = DeterministicBrush.getProfile(penConfig.penType)
        paint.reset()
        paint.isAntiAlias = true
        paint.color = penConfig.color

        if (penConfig.penType.supportsVariableWidth()) {
            // PRESSURE_PEN — variable-width outline path → Style.FILL.
            //   path 안에 width 가 인코딩되므로 paint.strokeWidth 활용 0.
            paint.style = Paint.Style.FILL
            paint.alpha = profile.alpha
        } else {
            // PEN / HIGHLIGHTER — Catmull-Rom center path → Style.STROKE + ROUND cap (UDQ_ITER12-7 = A).
            paint.style = Paint.Style.STROKE
            val effectiveWidth = DeterministicBrush.calculateWidth(
                profile = profile,
                baseWidth = penConfig.baseWidth,
                pressure = 0f
            )
            paint.strokeWidth = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.alpha = profile.alpha
        }

        return true
    }

    // ===== 내부 상수 =====

    /**
     * bounds padding (EMU) — I-PE1 invariant 보장을 위한 epsilon.
     *
     * [com.starpiece.docunote.application.viewmodel.HandwritingViewModel.BOUNDS_EPSILON_EMU]
     * 와 정합 (DRY 정합 — 동일 시각화 path 의 visualization 일관성 보장).
     */
    private const val BOUNDS_EPSILON_EMU = 1

    /**
     * 임시 [StrokeElement] 의 default zOrder.
     *
     * [com.starpiece.docunote.application.viewmodel.HandwritingViewModel.DEFAULT_Z_ORDER]
     * 와 정합 (DRY 정합 — 시각화 전용 inst 이므로 zOrder 영향 없음).
     */
    private const val DEFAULT_Z_ORDER = 0
}
