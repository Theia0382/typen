package com.starpiece.docunote.presentation.rendering.util

import android.graphics.DashPathEffect
import android.graphics.Paint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.shape.model.LineCap
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineInkExtent
import com.starpiece.docunote.domain.shape.model.LineJoin
import com.starpiece.docunote.domain.shape.model.LineStyle

/**
 * [LineStyle] -> [Paint] 변환 공유 유틸리티 (SSoT).
 *
 * Shape 외곽선([com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl])과
 * Image 테두리([com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl])가
 * 동일 [LineStyle] 입력에 대해 동일 Paint 구성을 얻도록 변환 로직을 단일 위치에 응집합니다.
 *
 * [CanvasTransformHelper] / [HandleRenderer] 와 동일한 공유 유틸 패키지 선례를 따릅니다.
 *
 * @see LineStyle
 * @see CoordinateSystem.pointToPixel
 */
object LinePaintConfigurator {

    /**
     * [lineStyle] 의 속성을 [paint] 에 적용합니다 — LineStyle -> Paint 변환 SSoT.
     *
     * - color: 선 색상 (ARGB Int)
     * - strokeWidth: Points -> Pixel 변환 ([CoordinateSystem.pointToPixel] — 매체 DPI 동등성.
     *   px 리터럴 진입 지점이 없는 단일 변환 지점)
     * - strokeCap / strokeJoin: [LineCap] / [LineJoin] enum 매핑
     * - strokeMiter: [LineInkExtent.MITER_LIMIT] — 배치 판정의 잉크 돌출 산식과 같은 miter 한도
     * - pathEffect: [DashPathEffect] (strokeWidth 배수 간격 — [dashIntervals] 산식,
     *   [LineDash.SOLID] 이면 null 로 해제)
     *
     * `paint.style` 과 `paint.isAntiAlias` 는 설정하지 않습니다 — 호출측 소유
     * (Shape linePaint / Image borderPaint 모두 STROKE + antiAlias 고정 초기화).
     * 본 계약 덕분에 풀링 Paint 를 per-call 재구성해도 style 재설정이 불필요합니다.
     *
     * [LineDash] -> [DashPathEffect] 변환은 Android 의존이므로 Domain([LineDash] enum)에서
     * 분리하여 Presentation Layer 본 유틸에서 처리합니다.
     *
     * @param paint 구성 대상 [Paint] (풀링 인스턴스 재사용 가능 — 위 속성 전부를 매 호출 재설정)
     * @param lineStyle 적용할 선 스타일
     * @param dpi 매체 DPI (Points -> Pixel 변환용)
     */
    fun configure(paint: Paint, lineStyle: LineStyle, dpi: Float) {
        paint.color = lineStyle.color
        paint.strokeWidth = CoordinateSystem.pointToPixel(lineStyle.width, dpi)

        paint.strokeCap = paintCap(lineStyle.capStyle)
        paint.strokeJoin = paintJoin(lineStyle.joinStyle)
        // 배치 판정의 잉크 돌출 산식과 같은 miter 한도(domain SSoT)를 쓴다.
        paint.strokeMiter = LineInkExtent.MITER_LIMIT

        paint.pathEffect = dashIntervals(lineStyle.dashPattern, paint.strokeWidth)
            ?.let { DashPathEffect(it, 0f) }
    }

    /** 선 끝 모양 → [Paint.Cap] 대응의 유일한 정의 — 도형 · 이미지 테두리 · 수식 선이 함께 쓴다. */
    fun paintCap(cap: LineCap): Paint.Cap = when (cap) {
        LineCap.BUTT -> Paint.Cap.BUTT
        LineCap.ROUND -> Paint.Cap.ROUND
        LineCap.SQUARE -> Paint.Cap.SQUARE
    }

    /** 선 연결 모양 → [Paint.Join] 대응의 유일한 정의 — 도형 · 이미지 테두리 · 수식 선이 함께 쓴다. */
    fun paintJoin(join: LineJoin): Paint.Join = when (join) {
        LineJoin.MITER -> Paint.Join.MITER
        LineJoin.ROUND -> Paint.Join.ROUND
        LineJoin.BEVEL -> Paint.Join.BEVEL
    }

    /**
     * [dashPattern] 의 [DashPathEffect] 간격 배열 산식 (strokeWidth 배수) — dash 산식 SSoT.
     *
     * [DashPathEffect] 는 생성 후 간격을 노출하지 않으므로 산식을 본 순수 함수로 분리해
     * [configure] 가 소비하고 테스트가 독립 검증할 수 있게 합니다.
     *
     * - [LineDash.SOLID]: null (pathEffect 해제)
     * - [LineDash.DASH]: `[sw * 4, sw * 2]`
     * - [LineDash.DOT]: `[sw, sw * 2]`
     * - [LineDash.DASH_DOT]: `[sw * 4, sw * 2, sw, sw * 2]`
     *
     * @param dashPattern 선 패턴
     * @param strokeWidthPx Pixel 단위 선 두께 (간격 배수의 기준)
     * @return 간격 배열. [LineDash.SOLID] 이면 null.
     */
    fun dashIntervals(dashPattern: LineDash, strokeWidthPx: Float): FloatArray? {
        val sw = strokeWidthPx
        return when (dashPattern) {
            LineDash.SOLID -> null
            LineDash.DASH -> floatArrayOf(sw * 4, sw * 2)
            LineDash.DOT -> floatArrayOf(sw, sw * 2)
            LineDash.DASH_DOT -> floatArrayOf(sw * 4, sw * 2, sw, sw * 2)
        }
    }
}
