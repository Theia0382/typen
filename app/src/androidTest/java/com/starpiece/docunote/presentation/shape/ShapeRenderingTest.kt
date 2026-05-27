package com.starpiece.docunote.presentation.shape

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ShapeRendererImpl 렌더링 통합 테스트 (DOCUNOTE-21 Stage 12)
 *
 * 실제 Android Canvas + Bitmap에 도형을 렌더링하여 기본적인 렌더링 정확성을 검증합니다.
 *
 * 테스트 전략:
 * - Bitmap(1000x1000 ARGB_8888) 생성
 * - 흰색 배경으로 초기화
 * - ShapeRendererImpl로 도형 렌더링
 * - 특정 영역의 픽셀 색상을 검사하여 렌더링 여부 확인
 *
 * DPI 설정:
 * - 테스트 DPI: 160.0f (mdpi, 1dp = 1px)
 * - EMU -> Pixel 변환: CoordinateSystem.emuToPixel() 사용
 *
 * 제약 사항:
 * - 안티앨리어싱으로 인한 경계 픽셀 불확정성 → 도형 중심부 검사
 * - Paint 풀링 특성상 이전 도형의 설정이 영향 줄 수 있음 → 각 테스트 독립 실행
 *
 * 패턴 참조: HandwritingPerformanceTest (presentation/handwriting/)
 */
@RunWith(AndroidJUnit4::class)
class ShapeRenderingTest {

    companion object {
        /** 테스트 DPI (mdpi: 1dp = 1px) */
        private const val TEST_DPI = 160.0f

        /** 테스트 비트맵 크기 (pixel) */
        private const val BITMAP_WIDTH = 1000
        private const val BITMAP_HEIGHT = 1000

        /** 흰색 배경 색상 */
        private const val BACKGROUND_COLOR = Color.WHITE

        /**
         * EMU -> Pixel 변환 유틸리티
         *
         * EMU 좌표를 테스트 DPI 기준 pixel로 변환합니다.
         * CoordinateSystem.emuToPixel()과 동일한 결과를 반환합니다.
         */
        private fun emuToPx(emu: Int): Float = CoordinateSystem.emuToPixel(emu, TEST_DPI)
    }

    private lateinit var bitmap: Bitmap
    private lateinit var canvas: Canvas
    private lateinit var renderer: ShapeRendererImpl

    @Before
    fun setUp() {
        bitmap = Bitmap.createBitmap(BITMAP_WIDTH, BITMAP_HEIGHT, Bitmap.Config.ARGB_8888)
        canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND_COLOR)
        renderer = ShapeRendererImpl(TEST_DPI)
    }

    @After
    fun tearDown() {
        renderer.cleanup()
        bitmap.recycle()
    }

    // ========================================================================
    // Test 1: RECTANGLE 렌더링 (선 + 채우기)
    // ========================================================================

    /**
     * RECTANGLE 채우기 렌더링 검증
     *
     * Given: 빨간 채우기 RECTANGLE (100000,100000) ~ (500000,500000) EMU
     * When: renderShapeElement() 호출
     * Then: 도형 중심부 픽셀이 빨간색 (채우기), 도형 외부는 흰색
     */
    @Test
    fun renderShapeElement_rectangle_withFill_drawsFilledShape() {
        // Given: RECTANGLE with red fill
        val style = ShapeStyle.DEFAULT
            .withFillColor(Color.RED)
            .withLineColor(Color.BLACK)
        val shapeElement = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 100000), PointEMU(500000, 500000))
            ),
            style = style
        )
        shapeElement.updateBounds()

        // When
        renderer.renderShapeElement(canvas, shapeElement)

        // Then: 도형 중심부에 빨간색 채우기가 존재
        val centerX = emuToPx(300000).toInt()
        val centerY = emuToPx(300000).toInt()
        val centerPixel = bitmap.getPixel(centerX, centerY)
        assertThat(Color.red(centerPixel)).isGreaterThan(200)
        assertThat(Color.green(centerPixel)).isLessThan(50)
        assertThat(Color.blue(centerPixel)).isLessThan(50)

        // 도형 외부는 흰색 유지 (먼 영역)
        val outsidePixel = bitmap.getPixel(
            emuToPx(600000).toInt().coerceIn(0, BITMAP_WIDTH - 1),
            emuToPx(600000).toInt().coerceIn(0, BITMAP_HEIGHT - 1)
        )
        assertThat(outsidePixel).isEqualTo(BACKGROUND_COLOR)
    }

    /**
     * RECTANGLE 선만 렌더링 (채우기 없음)
     *
     * Given: 채우기 없는 검정색 RECTANGLE
     * When: renderShapeElement() 호출
     * Then: 도형 중심부는 흰색(채우기 없음), 테두리 위는 검정색
     */
    @Test
    fun renderShapeElement_rectangle_noFill_drawsStrokeOnly() {
        // Given: RECTANGLE without fill (default: FillType.NONE)
        val style = ShapeStyle.DEFAULT.withLineColor(Color.BLACK).withLineWidth(4.0f)
        val shapeElement = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 100000), PointEMU(500000, 500000))
            ),
            style = style
        )
        shapeElement.updateBounds()

        // When
        renderer.renderShapeElement(canvas, shapeElement)

        // Then: 도형 중심부는 흰색 (채우기 없음)
        val centerX = emuToPx(300000).toInt()
        val centerY = emuToPx(300000).toInt()
        val centerPixel = bitmap.getPixel(centerX, centerY)
        assertThat(centerPixel).isEqualTo(BACKGROUND_COLOR)

        // 테두리 위의 점에는 검정 픽셀이 존재해야 함
        // 상단 변: y = emuToPx(100000), x = emuToPx(300000)
        val borderY = emuToPx(100000).toInt()
        val borderX = emuToPx(300000).toInt()
        val borderPixel = bitmap.getPixel(borderX, borderY)
        // 안티앨리어싱 고려: 완전한 검정이 아닐 수 있으므로 어두운 색인지 확인
        assertThat(Color.red(borderPixel) + Color.green(borderPixel) + Color.blue(borderPixel))
            .isLessThan(600) // 검정에 가까운 색 (3*255=765가 흰색)
    }

    // ========================================================================
    // Test 2: LINE 렌더링
    // ========================================================================

    /**
     * LINE 렌더링 검증
     *
     * Given: 수평 LINE (100000,300000) -> (500000,300000) EMU, 검정색
     * When: renderShapeElement() 호출
     * Then: 선 위의 픽셀이 검정색으로 변함
     */
    @Test
    fun renderShapeElement_line_drawsStroke() {
        // Given: Horizontal LINE
        val style = ShapeStyle.DEFAULT.withLineColor(Color.BLACK).withLineWidth(4.0f)
        val shapeElement = ShapeElement(
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 300000), PointEMU(500000, 300000))
            ),
            style = style
        )
        shapeElement.updateBounds()

        // When
        renderer.renderShapeElement(canvas, shapeElement)

        // Then: 선 중간 지점에 검정 픽셀 존재
        val midX = emuToPx(300000).toInt()
        val midY = emuToPx(300000).toInt()
        val midPixel = bitmap.getPixel(midX, midY)
        // 검정에 가까운 색 확인
        assertThat(Color.red(midPixel) + Color.green(midPixel) + Color.blue(midPixel))
            .isLessThan(200)

        // 선에서 먼 영역은 흰색 유지
        val farY = emuToPx(500000).toInt().coerceIn(0, BITMAP_HEIGHT - 1)
        val farPixel = bitmap.getPixel(midX, farY)
        assertThat(farPixel).isEqualTo(BACKGROUND_COLOR)
    }

    // ========================================================================
    // Test 3: ELLIPSE 렌더링
    // ========================================================================

    /**
     * ELLIPSE 채우기 렌더링 검증
     *
     * Given: 파란색 채우기 ELLIPSE (100000,100000) ~ (500000,500000) EMU
     * When: renderShapeElement() 호출
     * Then: 타원 중심에 파란색 픽셀 존재
     */
    @Test
    fun renderShapeElement_ellipse_withFill_drawsFilledOval() {
        // Given: ELLIPSE with blue fill
        val style = ShapeStyle.DEFAULT
            .withFillColor(Color.BLUE)
            .withLineColor(Color.BLACK)
        val shapeElement = ShapeElement(
            shapeType = ShapeType.ELLIPSE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 100000), PointEMU(500000, 500000))
            ),
            style = style
        )
        shapeElement.updateBounds()

        // When
        renderer.renderShapeElement(canvas, shapeElement)

        // Then: 타원 중심에 파란색 픽셀
        val centerX = emuToPx(300000).toInt()
        val centerY = emuToPx(300000).toInt()
        val centerPixel = bitmap.getPixel(centerX, centerY)
        assertThat(Color.blue(centerPixel)).isGreaterThan(200)
        assertThat(Color.red(centerPixel)).isLessThan(50)

        // 타원 외부 (꼭짓점 근처, 타원에 속하지 않는 영역)
        // 바운딩 박스의 꼭짓점은 타원 외부이므로 흰색이어야 함
        // 다만 안티앨리어싱으로 인해 경계가 모호할 수 있으므로 충분히 먼 영역 검사
        val farPixel = bitmap.getPixel(
            emuToPx(600000).toInt().coerceIn(0, BITMAP_WIDTH - 1),
            emuToPx(600000).toInt().coerceIn(0, BITMAP_HEIGHT - 1)
        )
        assertThat(farPixel).isEqualTo(BACKGROUND_COLOR)
    }

    // ========================================================================
    // Test 4: ARROW 렌더링
    // ========================================================================

    /**
     * ARROW 렌더링 검증 (선 + 화살표 머리)
     *
     * Given: 수평 ARROW (100000,300000) -> (500000,300000) EMU
     * When: renderShapeElement() 호출
     * Then: 화살표 본체 선이 렌더링됨
     */
    @Test
    fun renderShapeElement_arrow_drawsLineAndHead() {
        // Given: Horizontal ARROW
        val style = ShapeStyle.DEFAULT.withLineColor(Color.BLACK).withLineWidth(3.0f)
        val shapeElement = ShapeElement(
            shapeType = ShapeType.ARROW,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 300000), PointEMU(500000, 300000))
            ),
            style = style
        )
        shapeElement.updateBounds()

        // When
        renderer.renderShapeElement(canvas, shapeElement)

        // Then: 화살표 본체 중간에 검정 픽셀
        val midX = emuToPx(300000).toInt()
        val midY = emuToPx(300000).toInt()
        val midPixel = bitmap.getPixel(midX, midY)
        assertThat(Color.red(midPixel) + Color.green(midPixel) + Color.blue(midPixel))
            .isLessThan(200)

        // 화살표 끝점 근처에도 픽셀이 존재해야 함 (화살표 머리)
        val endX = emuToPx(500000).toInt().coerceIn(0, BITMAP_WIDTH - 1)
        val endY = emuToPx(300000).toInt()
        val endPixel = bitmap.getPixel(endX, endY)
        assertThat(Color.red(endPixel) + Color.green(endPixel) + Color.blue(endPixel))
            .isLessThan(600) // 화살표 머리로 인해 어두운 픽셀
    }

    // ========================================================================
    // Test 5: POLYGON (삼각형) 렌더링
    // ========================================================================

    /**
     * POLYGON 채우기 렌더링 검증 (삼각형)
     *
     * Given: 녹색 채우기 삼각형 (100000,100000), (500000,100000), (300000,500000)
     * When: renderShapeElement() 호출
     * Then: 삼각형 내부 중심에 녹색 픽셀 존재
     */
    @Test
    fun renderShapeElement_polygon_triangle_withFill() {
        // Given: Triangle POLYGON with green fill
        val style = ShapeStyle.DEFAULT
            .withFillColor(Color.GREEN)
            .withLineColor(Color.BLACK)
        val shapeElement = ShapeElement(
            shapeType = ShapeType.POLYGON,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(100000, 100000),
                    PointEMU(500000, 100000),
                    PointEMU(300000, 500000)
                )
            ),
            style = style
        )
        shapeElement.updateBounds()

        // When
        renderer.renderShapeElement(canvas, shapeElement)

        // Then: 삼각형 무게중심 ((100+500+300)/3, (100+100+500)/3) = (300000, 233333)
        val centroidX = emuToPx(300000).toInt()
        val centroidY = emuToPx(233333).toInt()
        val centroidPixel = bitmap.getPixel(centroidX, centroidY)
        assertThat(Color.green(centroidPixel)).isGreaterThan(200)
    }

    // ========================================================================
    // Test 6: renderAll (복수 도형 렌더링)
    // ========================================================================

    /**
     * renderAll로 복수 도형 일괄 렌더링
     *
     * Given: RECTANGLE (빨간 채우기) + ELLIPSE (파란 채우기) 두 도형
     * When: renderAll() 호출
     * Then: 각 도형 중심에 해당 색상 픽셀 존재
     */
    @Test
    fun renderAll_multipleShapes_allRendered() {
        // Given: Two shapes with different fills
        val rect = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(50000, 50000), PointEMU(200000, 200000))
            ),
            style = ShapeStyle.DEFAULT.withFillColor(Color.RED).withLineColor(Color.BLACK)
        ).also { it.updateBounds() }

        val ellipse = ShapeElement(
            shapeType = ShapeType.ELLIPSE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(300000, 300000), PointEMU(600000, 600000))
            ),
            style = ShapeStyle.DEFAULT.withFillColor(Color.BLUE).withLineColor(Color.BLACK)
        ).also { it.updateBounds() }

        // When
        renderer.renderAll(canvas, listOf(rect, ellipse))

        // Then: RECTANGLE 중심 -> 빨간색
        val rectCenterX = emuToPx(125000).toInt()
        val rectCenterY = emuToPx(125000).toInt()
        val rectPixel = bitmap.getPixel(rectCenterX, rectCenterY)
        assertThat(Color.red(rectPixel)).isGreaterThan(200)

        // ELLIPSE 중심 -> 파란색
        val ellipseCenterX = emuToPx(450000).toInt()
        val ellipseCenterY = emuToPx(450000).toInt()
        val ellipsePixel = bitmap.getPixel(ellipseCenterX, ellipseCenterY)
        assertThat(Color.blue(ellipsePixel)).isGreaterThan(200)
    }

    // ========================================================================
    // Test 7: renderLiveShape (실시간 프리뷰)
    // ========================================================================

    /**
     * renderLiveShape 실시간 프리뷰 렌더링 검증
     *
     * Given: RECTANGLE 프리뷰 (빨간 채우기)
     * When: renderLiveShape() 호출
     * Then: 프리뷰 영역에 빨간 픽셀 존재 (반투명이므로 배경색과 혼합)
     */
    @Test
    fun renderLiveShape_rectangle_preview_rendersOnCanvas() {
        // Given
        val style = ShapeStyle.DEFAULT
            .withFillColor(Color.RED)
            .withLineColor(Color.BLACK)
            .withLineWidth(3.0f)
        val start = PointEMU(100000, 100000)
        val end = PointEMU(400000, 400000)

        // When
        renderer.renderLiveShape(canvas, ShapeType.RECTANGLE, start, end, style)

        // Then: 프리뷰 중심부에 적색 계열 픽셀 (반투명 채우기로 흰색과 혼합)
        val centerX = emuToPx(250000).toInt()
        val centerY = emuToPx(250000).toInt()
        val pixel = bitmap.getPixel(centerX, centerY)
        // 반투명 빨간색 + 흰색 배경 = 연한 빨간색 (Red 채널이 높음)
        assertThat(Color.red(pixel)).isGreaterThan(128)
    }

    // ========================================================================
    // Test 8: 캐시 동작 검증
    // ========================================================================

    /**
     * Path 캐시가 올바르게 작동하는지 검증
     *
     * Given: 같은 도형을 두 번 렌더링
     * When: 첫 렌더링(캐시 미스) + 두 번째 렌더링(캐시 히트)
     * Then: 캐시 통계가 올바르게 갱신됨
     */
    @Test
    fun renderShapeElement_cacheStatistics_hitAndMiss() {
        // Given
        val shapeElement = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 100000), PointEMU(400000, 400000))
            ),
            style = ShapeStyle.DEFAULT.withLineColor(Color.BLACK)
        )
        shapeElement.updateBounds()

        // 초기 상태: 캐시 비어있음
        val initialStats = renderer.getCacheStatistics()
        assertThat(initialStats["size"] as Int).isEqualTo(0)

        // When: 첫 렌더링 (캐시 미스)
        renderer.renderShapeElement(canvas, shapeElement)

        val afterFirstRender = renderer.getCacheStatistics()
        assertThat(afterFirstRender["misses"] as Int).isEqualTo(1)
        assertThat(afterFirstRender["size"] as Int).isEqualTo(1)

        // When: 두 번째 렌더링 (캐시 히트)
        renderer.renderShapeElement(canvas, shapeElement)

        val afterSecondRender = renderer.getCacheStatistics()
        assertThat(afterSecondRender["hits"] as Int).isEqualTo(1)
        assertThat(afterSecondRender["misses"] as Int).isEqualTo(1)
    }

    /**
     * invalidateCache 후 재렌더링 시 캐시 미스
     *
     * Given: 도형 렌더링 후 캐시에 Path 존재
     * When: invalidateCache() 호출 후 재렌더링
     * Then: 캐시 미스 발생 (새 Path 생성)
     */
    @Test
    fun invalidateCache_thenRerender_causesCacheMiss() {
        // Given
        val shapeElement = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 100000), PointEMU(400000, 400000))
            ),
            style = ShapeStyle.DEFAULT.withLineColor(Color.BLACK)
        )
        shapeElement.updateBounds()

        // 첫 렌더링 (캐시 미스)
        renderer.renderShapeElement(canvas, shapeElement)

        // 두 번째 렌더링 (캐시 히트)
        renderer.renderShapeElement(canvas, shapeElement)

        val statsBeforeInvalidate = renderer.getCacheStatistics()
        assertThat(statsBeforeInvalidate["hits"] as Int).isEqualTo(1)

        // When: 캐시 무효화
        renderer.invalidateCache(shapeElement.id)

        // Then: 재렌더링 시 캐시 미스
        renderer.renderShapeElement(canvas, shapeElement)

        val statsAfterInvalidate = renderer.getCacheStatistics()
        // 미스가 1 증가 (초기 1 + 무효화 후 1 = 2)
        assertThat(statsAfterInvalidate["misses"] as Int).isEqualTo(2)
    }

    // ========================================================================
    // Test 9: 잘못된 geometry로 렌더링 시 안전 처리
    // ========================================================================

    /**
     * 유효하지 않은 geometry (꼭짓점 부족)로 렌더링 시 크래시 없이 처리
     *
     * Given: LINE 타입인데 꼭짓점이 1개뿐인 ShapeElement
     * When: renderShapeElement() 호출
     * Then: 크래시 없이 무시 (잘못된 geometry validation 실패)
     */
    @Test
    fun renderShapeElement_invalidGeometry_doesNotCrash() {
        // Given: Invalid geometry (LINE needs 2 vertices, only 1 provided)
        val shapeElement = ShapeElement(
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 100000)) // 부족한 꼭짓점
            ),
            style = ShapeStyle.DEFAULT.withLineColor(Color.BLACK)
        )
        // bounds는 빈 상태이지만 updateBounds()를 호출하여 실제 시나리오 재현
        shapeElement.updateBounds()

        // When & Then: 크래시 없이 완료
        renderer.renderShapeElement(canvas, shapeElement)

        // 캔버스가 변경되지 않았는지 확인 (빈 도형이므로)
        // 중심 픽셀은 여전히 흰색
        val centerPixel = bitmap.getPixel(BITMAP_WIDTH / 2, BITMAP_HEIGHT / 2)
        assertThat(centerPixel).isEqualTo(BACKGROUND_COLOR)
    }

    // ========================================================================
    // Test 10: 렌더 핸들 검증
    // ========================================================================

    /**
     * 편집 핸들이 렌더링되는지 검증
     *
     * Given: 선택된 RECTANGLE ShapeElement
     * When: renderHandles() 호출
     * Then: 바운딩 박스 꼭짓점에 핸들 픽셀(파란색) 존재
     */
    @Test
    fun renderHandles_rectangle_drawsHandleCircles() {
        // Given: RECTANGLE with known bounds
        val shapeElement = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(200000, 200000), PointEMU(600000, 600000))
            ),
            style = ShapeStyle.DEFAULT.withLineColor(Color.BLACK)
        )
        shapeElement.updateBounds()

        // When
        renderer.renderHandles(canvas, shapeElement)

        // Then: 좌상단 핸들 위치에 파란색 픽셀 존재
        // 핸들 위치: (200000, 200000) EMU -> pixel
        val handleX = emuToPx(200000).toInt()
        val handleY = emuToPx(200000).toInt()

        // 핸들은 원형이므로 중심 근처에 흰색(채우기) 또는 파란색(테두리) 존재
        // 핸들 반경은 8px이므로 +-8 범위 내에서 확인
        var foundBlue = false
        for (dx in -10..10) {
            for (dy in -10..10) {
                val px = (handleX + dx).coerceIn(0, BITMAP_WIDTH - 1)
                val py = (handleY + dy).coerceIn(0, BITMAP_HEIGHT - 1)
                val pixel = bitmap.getPixel(px, py)
                if (Color.blue(pixel) > 200 && Color.red(pixel) < 50 && Color.green(pixel) < 50) {
                    foundBlue = true
                    break
                }
            }
            if (foundBlue) break
        }
        assertThat(foundBlue).isTrue()

        // 우하단 핸들도 존재하는지 확인
        val handle2X = emuToPx(600000).toInt().coerceIn(0, BITMAP_WIDTH - 1)
        val handle2Y = emuToPx(600000).toInt().coerceIn(0, BITMAP_HEIGHT - 1)
        var foundBlue2 = false
        for (dx in -10..10) {
            for (dy in -10..10) {
                val px = (handle2X + dx).coerceIn(0, BITMAP_WIDTH - 1)
                val py = (handle2Y + dy).coerceIn(0, BITMAP_HEIGHT - 1)
                val pixel = bitmap.getPixel(px, py)
                if (Color.blue(pixel) > 200 && Color.red(pixel) < 50 && Color.green(pixel) < 50) {
                    foundBlue2 = true
                    break
                }
            }
            if (foundBlue2) break
        }
        assertThat(foundBlue2).isTrue()
    }

    // ========================================================================
    // Test 11: clearCache / onLowMemory 안전 동작
    // ========================================================================

    /**
     * clearCache 및 onLowMemory 호출 시 크래시 없이 처리
     *
     * Given: 도형 렌더링 후 캐시에 항목 존재
     * When: clearCache() -> 재렌더링 -> onLowMemory() -> 재렌더링
     * Then: 모든 단계에서 크래시 없이 정상 동작
     */
    @Test
    fun cacheManagement_clearAndLowMemory_safeOperation() {
        // Given
        val shapeElement = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 100000), PointEMU(400000, 400000))
            ),
            style = ShapeStyle.DEFAULT.withFillColor(Color.RED).withLineColor(Color.BLACK)
        )
        shapeElement.updateBounds()

        // 렌더링하여 캐시에 추가
        renderer.renderShapeElement(canvas, shapeElement)
        assertThat((renderer.getCacheStatistics()["size"] as Int)).isEqualTo(1)

        // When: clearCache
        renderer.clearCache()
        assertThat((renderer.getCacheStatistics()["size"] as Int)).isEqualTo(0)

        // 재렌더링: 크래시 없이 동작
        renderer.renderShapeElement(canvas, shapeElement)
        assertThat((renderer.getCacheStatistics()["size"] as Int)).isEqualTo(1)

        // When: onLowMemory
        renderer.onLowMemory()
        assertThat((renderer.getCacheStatistics()["size"] as Int)).isEqualTo(0)

        // 재렌더링: 크래시 없이 동작
        renderer.renderShapeElement(canvas, shapeElement)

        // 최종 검증: 도형이 정상 렌더링됨
        val centerX = emuToPx(250000).toInt()
        val centerY = emuToPx(250000).toInt()
        val centerPixel = bitmap.getPixel(centerX, centerY)
        assertThat(Color.red(centerPixel)).isGreaterThan(200)
    }

    // ========================================================================
    // Test 12: TEXT_BOX 렌더링 (사각형으로 렌더링)
    // ========================================================================

    /**
     * TEXT_BOX는 RECTANGLE과 동일하게 렌더링되는지 검증
     *
     * Given: 채우기 있는 TEXT_BOX
     * When: renderShapeElement() 호출
     * Then: 사각형으로 렌더링됨
     */
    @Test
    fun renderShapeElement_textBox_rendersAsRectangle() {
        // Given: TEXT_BOX with yellow fill
        val style = ShapeStyle.DEFAULT
            .withFillColor(Color.YELLOW)
            .withLineColor(Color.BLACK)
        val shapeElement = ShapeElement(
            shapeType = ShapeType.TEXT_BOX,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(100000, 100000), PointEMU(400000, 400000))
            ),
            style = style
        )
        shapeElement.updateBounds()

        // When
        renderer.renderShapeElement(canvas, shapeElement)

        // Then: 중심부에 노란색 픽셀
        val centerX = emuToPx(250000).toInt()
        val centerY = emuToPx(250000).toInt()
        val centerPixel = bitmap.getPixel(centerX, centerY)
        assertThat(Color.red(centerPixel)).isGreaterThan(200) // Yellow = R+G
        assertThat(Color.green(centerPixel)).isGreaterThan(200)
        assertThat(Color.blue(centerPixel)).isLessThan(50)
    }
}
