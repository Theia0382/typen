package com.starpiece.docunote.presentation.handwriting.rendering

import android.graphics.Paint
import android.graphics.Path
import com.starpiece.docunote.domain.document.body.StrokePointSource
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator

/**
 * 손글씨 stroke 의 Path / Paint 산출 helper.
 *
 * **실시간 preview** ([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]) 와 **영구 stroke** ([HandwritingRenderer])
 *   의 Path / Paint 산출 본문 단일 SSoT.
 *
 * # 책임 (SRP)
 *
 * 본 helper 는 다음 2 가지 책임을 가진다 — 모두 [PenType] 분기에 의존:
 *
 * 1. **buildPath** — 점 열 [StrokePointSource] + 펜 속성 → [Path] 산출. 점 열은 획 원본 · 획 LOD · 진행 중 획
 *    어느 것이든 같다(진행 중 획은 element 를 만들지 않고 점 목록을 그대로 넘긴다). PenType 분기:
 *    - PEN / HIGHLIGHTER → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간 — 부드러운 곡선)
 *    - PRESSURE_PEN → [StrokePathGenerator.generateOutlinePath] (variable-width outline — 필압 반영)
 *    - ERASER → null ([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer] 의 ERASER 분기 = drawCircle cursor 영역 — Path 산출 0)
 * 2. **configureLivePaint** — [Paint] 설정 (in-place — caller 의 reusablePaint 활용 정합).
 *    PenType 별 Paint 설정:
 *    - PEN / HIGHLIGHTER → STROKE + ROUND cap + ROUND join + [DeterministicBrush.calculateWidth]
 *      (uniform width — pressure=0f) → [CoordinateSystem.pointToPixel]
 *    - PRESSURE_PEN → FILL (variable-width outline path 안 self-contained width — Stroke.strokeWidth 활용 0)
 *    - ERASER → false return (caller 의 ERASER 분기 = drawCircle cursor 영역 — Paint 설정 0)
 *    - alpha = profile.alpha (DeterministicBrush SSoT)
 *
 * # 매 frame 신규 산출
 *
 * Path 는 매 frame 신규 산출되며 cache 하지 않는다 (KISS + YAGNI):
 *
 * - StrokePathGenerator 의 1000 points / 5ms 성능 목표 안 (120Hz 8.3ms budget 안)
 * - cache state 결선 추가 0 — Compose unidirectional data flow 정합 보존
 * - `reusablePath.reset()` + 매 frame 재빌드
 *
 * 단, [Paint] 인스턴스는 caller 가 `remember { Paint() }` 로 보존하고 본 helper 의
 * [configureLivePaint] 가 in-place reset + reconfigure 하는 path 로 GC 압력 회피.
 *
 * # 영구 ↔ 실시간 시각 동등성
 *
 * 본 helper 의 [buildPath] / [configureLivePaint] 는 [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer] (실시간) 과
 * [HandwritingRenderer.render] (영구)
 * 에서 동일 본문 활용 — 영구 ↔ 실시간 시각 동등성 보장:
 *
 * | 측면 | 실시간 | 영구 | 동등성 |
 * |------|--------|------|--------|
 * | Path 산출 | [buildPath] | [buildPath] | 동등 |
 * | Paint Style | [configureLivePaint] | [configureLivePaint] | 동등 |
 * | strokeCap/Join | ROUND/ROUND | ROUND/ROUND | 동등 |
 * | strokeWidth | calculateWidth(pressure=0f) → pointToPixel | 동일 | 동등 |
 * | color | element.color (ERASER 시 caller 가 별도 처리) | 동일 | 동등 |
 * | alpha | profile.alpha | profile.alpha | 동등 |
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
 * @see HandwritingRenderer
 * @see StrokePathGenerator
 * @see DeterministicBrush
 */
internal object BrushPathBuilder {

    /**
     * 점 열 → [Path] 산출 ([PenType] 분기).
     *
     * # PenType 분기
     *
     * - **PEN / HIGHLIGHTER** → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간 —
     *   부드러운 곡선, 균일 굵기).
     * - **PRESSURE_PEN** → [StrokePathGenerator.generateOutlinePath] (variable-width outline path
     *   — 필압 반영. path 안에 width 가 인코딩되므로 [Paint.Style.FILL] 로 렌더링해야 함).
     * - **ERASER** → null ([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer] 의 ERASER 분기 = drawCircle cursor 영역 — Path 산출 0).
     *
     * # 매 frame 신규 산출 (KISS)
     *
     * StrokePathGenerator 의 1000 points / 5ms 성능 목표 안 (120Hz 8.3ms budget 안). cache 결선 0.
     *
     * # reusePath path
     *
     * caller 가 `remember { Path() }` 로 보존한 [Path] 를 [reusePath] 로 전달하면
     * [StrokePathGenerator.generateOutlinePath] / [StrokePathGenerator.generateCenterPath] 가
     * 그 Path 를 재사용하여 GC 압력 최소화 (실시간 120Hz 정합).
     *
     * @param points 점 열 (page-local 절대 EMU) — 획 원본 · 획 LOD · 진행 중 획.
     * @param penType 펜 타입.
     * @param baseWidth 펜 기본 굵기 (Points).
     * @param strokePathGenerator [StrokePathGenerator] 인스턴스 (caller 의 dpi 의존 — `remember(dpi) { ... }` 정합).
     * @param reusePath 재사용할 [Path] 인스턴스 (caller 의 `remember { Path() }` — GC 압력 최소화).
     *   ERASER 케이스는 본 인자 활용 0.
     * @return [Path] 또는 null (ERASER 케이스).
     */
    fun buildPath(
        points: StrokePointSource,
        penType: PenType,
        baseWidth: Float,
        strokePathGenerator: StrokePathGenerator,
        reusePath: Path
    ): Path? {
        return when (penType) {
            PenType.PRESSURE_PEN -> {
                // variable-width outline path — Style.FILL 로 렌더링 (path 안 width 인코딩).
                strokePathGenerator.generateOutlinePath(points, penType, baseWidth, reusePath)
            }
            PenType.PEN, PenType.HIGHLIGHTER -> {
                // Catmull-Rom center path — Style.STROKE + ROUND cap 으로 렌더링.
                strokePathGenerator.generateCenterPath(points, penType, baseWidth, reusePath)
            }
            PenType.ERASER -> {
                // ERASER cursor drawCircle 영역 — Path 산출 0.
                null
            }
        }
    }

    /**
     * [Paint] in-place 설정.
     *
     * # PenType 별 본문
     *
     * | PenType | Style | Cap/Join | Width | Color | Alpha |
     * |---------|-------|----------|-------|-------|-------|
     * | PEN | STROKE | ROUND/ROUND | calculateWidth(pressure=0f) → pointToPixel | penConfig.color | profile.alpha (255) |
     * | PRESSURE_PEN | FILL | (불필요 — outline path FILL) | (path 안 인코딩) | penConfig.color | profile.alpha (255) |
     * | HIGHLIGHTER | STROKE | ROUND/ROUND | calculateWidth(pressure=0f) × 3.0x widthMultiplier → pointToPixel | penConfig.color | profile.alpha (128) |
     * | ERASER | (caller 가 drawCircle cursor 처리 — false return) | — | — | — | — |
     *
     * # alpha SSoT
     *
     * 잉크 alpha 의 SSoT 는 `DeterministicBrush.getProfile(penType).alpha` (handwriting Spec §5.4).
     * [PenConfig] 는 alpha 를 갖지 않는다.
     *
     * # in-place reset
     *
     * caller 의 `remember { Paint() }` 인스턴스를 [paint.reset] 후 reconfigure — GC 압력 최소화.
     * 매 frame 신규 [Paint] 인스턴스 생성 0.
     *
     * @param paint caller 의 reusable [Paint] 인스턴스 (in-place 변경).
     * @param penConfig 현재 [PenConfig] (penType / color / baseWidth 활용).
     * @param dpi 매체 dpi (Editor: `DpiConstants.densityToDpi(LocalDensity.current.density)`).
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
            // PEN / HIGHLIGHTER — Catmull-Rom center path → Style.STROKE + ROUND cap.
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

}
