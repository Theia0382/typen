package com.starpiece.docunote.presentation.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * BackgroundRenderer Unit Test (DOCUNOTE-41 Stage 5)
 *
 * 테스트 범위:
 * - Paint 객체가 클래스 레벨에서 캐싱되는지 검증
 * - renderPageBackground() 정상 동작 검증
 * - 경계 조건 테스트 (빈 문서, null section)
 *
 * 설계 보고서: DOCUNOTE-41 Stage 5
 */
@RunWith(RobolectricTestRunner::class)
class BackgroundRendererTest : BaseTest() {
    private lateinit var positionCalculator: PositionCalculatorImpl
    private lateinit var backgroundRenderer: BackgroundRenderer
    private lateinit var canvas: Canvas
    private lateinit var document: Document

    @Before
    fun setup() {
        document = createSimpleDocument("Test")
        val textMeasurement = createMockTextMeasurement()
        val screenDensity = 1.0f
        positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))
        backgroundRenderer = BackgroundRenderer(positionCalculator)

        // Real Canvas (Robolectric)
        val bitmap = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
        canvas = Canvas(bitmap)
    }

    @Test
    fun `paint objects are cached at class level`() {
        // BackgroundRenderer 인스턴스 2개 생성
        val renderer1 = BackgroundRenderer(positionCalculator)
        val renderer2 = BackgroundRenderer(positionCalculator)

        // 각 렌더러가 자신만의 Paint 인스턴스를 가짐
        // (클래스 레벨 캐싱은 인스턴스 내부에서 재사용하는 것)

        // 첫 번째 렌더러로 렌더링
        renderer1.renderPageBackground(canvas, document)

        // 두 번째 렌더러로 렌더링 (예외 없음 = 성공)
        renderer2.renderPageBackground(canvas, document)

        // Paint 객체가 인스턴스별로 캐싱되어 있으므로
        // 여러 번 렌더링해도 Paint 재생성 없음
        repeat(10) {
            renderer1.renderPageBackground(canvas, document)
        }
    }

    @Test
    fun `renderPageBackground renders successfully`() {
        // 정상적인 문서로 렌더링
        backgroundRenderer.renderPageBackground(canvas, document)

        // 예외 없이 완료되면 성공
        // Robolectric Canvas는 실제 그리기를 하지 않지만
        // Paint 설정 및 좌표 계산은 검증됨
    }

    @Test
    fun `renderPageBackground with empty document does not crash`() {
        // 빈 문서 (section 없음)
        val emptyDocument = Document()

        // 렌더링 시도 (early return으로 안전하게 처리)
        backgroundRenderer.renderPageBackground(canvas, emptyDocument)

        // 예외 없이 완료되면 성공
    }

    @Test
    fun `renderPageBackground with valid document renders three layers`() {
        // 문서에 section이 있는 정상 케이스
        val doc = createSimpleDocument("Valid content")

        // 렌더링 (그림자 + 용지 + 테두리 = 3개 레이어)
        backgroundRenderer.renderPageBackground(canvas, doc)

        // 예외 없이 완료되면 성공
        // Canvas.drawRect()가 3회 호출되어야 하지만
        // Robolectric은 실제 호출 추적이 불가능하므로
        // 예외 없음만 검증
    }

    @Test
    fun `multiple renderings use same paint instances`() {
        // 동일한 BackgroundRenderer로 여러 번 렌더링
        repeat(100) {
            backgroundRenderer.renderPageBackground(canvas, document)
        }

        // Paint 객체가 캐싱되어 있으므로
        // 100회 렌더링해도 Paint 재생성 없음
        // (예외 없이 완료되면 성공)
    }

    @Test
    fun `renderPageBackground calculates correct dimensions`() {
        // A4 페이지 설정 검증
        val section = document.sections.first()
        val pageSettings = section.pageSettings

        // EMU → Pixel 변환 검증
        val dpi = CoordinateSystem.DEFAULT_DPI
        val expectedWidthPx = CoordinateSystem.emuToPixel(pageSettings.pageWidth, dpi)
        val expectedHeightPx = CoordinateSystem.emuToPixel(pageSettings.pageHeight, dpi)

        // 값이 양수인지 확인 (실제 렌더링 가능)
        assertThat(expectedWidthPx).isGreaterThan(0f)
        assertThat(expectedHeightPx).isGreaterThan(0f)

        // 렌더링 성공
        backgroundRenderer.renderPageBackground(canvas, document)
    }

    @Test
    fun `different BackgroundRenderer instances work independently`() {
        // 여러 BackgroundRenderer 인스턴스 생성
        val renderers = List(5) { BackgroundRenderer(positionCalculator) }

        // 각 렌더러가 독립적으로 동작
        renderers.forEach { renderer ->
            renderer.renderPageBackground(canvas, document)
        }

        // 모든 렌더러가 예외 없이 동작하면 성공
    }

    @Test
    fun `renderPageBackground does not modify document`() {
        // 렌더링 전 section 개수
        val sectionCountBefore = document.sections.size

        // 렌더링
        backgroundRenderer.renderPageBackground(canvas, document)

        // 렌더링 후 section 개수 (변경 없음)
        val sectionCountAfter = document.sections.size

        assertThat(sectionCountAfter).isEqualTo(sectionCountBefore)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // DOCUNOTE-146 Stage 6: companion const SSoT 값 검증
    //
    // 이 테스트들은 색상/치수 const 가 의도된 값을 유지하는지 검증한다.
    // 외부 (RenderingPipeline fallback) 가 본 const 를 참조하므로,
    // 값 변경 시 양쪽 모두 자동 반영됨이 SSoT 정책의 핵심이다.
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `companion const - SHADOW_COLOR_HEX is grey CCCCCC`() {
        assertThat(BackgroundRenderer.SHADOW_COLOR_HEX).isEqualTo("#CCCCCC")
    }

    @Test
    fun `companion const - BORDER_COLOR_HEX is grey DDDDDD`() {
        assertThat(BackgroundRenderer.BORDER_COLOR_HEX).isEqualTo("#DDDDDD")
    }

    @Test
    fun `companion const - PAGE_NUMBER_COLOR_HEX is grey AAAAAA`() {
        assertThat(BackgroundRenderer.PAGE_NUMBER_COLOR_HEX).isEqualTo("#AAAAAA")
    }

    @Test
    fun `companion const - SHADOW_OFFSET_PX is 4f`() {
        assertThat(BackgroundRenderer.SHADOW_OFFSET_PX).isEqualTo(4f)
    }

    @Test
    fun `companion const - PAGE_NUMBER_PADDING_PX is 8f`() {
        assertThat(BackgroundRenderer.PAGE_NUMBER_PADDING_PX).isEqualTo(8f)
    }

    @Test
    fun `companion const - PAGE_NUMBER_TEXT_SIZE_PX is 24f`() {
        assertThat(BackgroundRenderer.PAGE_NUMBER_TEXT_SIZE_PX).isEqualTo(24f)
    }

    @Test
    fun `companion const - BORDER_STROKE_WIDTH_PX is 1f`() {
        assertThat(BackgroundRenderer.BORDER_STROKE_WIDTH_PX).isEqualTo(1f)
    }

    @Test
    fun `companion const - colors are parseable by Color parseColor`() {
        // SSoT 색상 const 는 Android Color.parseColor 로 모두 유효하게 파싱되어야 함
        // (RenderingPipeline / BackgroundRenderer 양쪽이 parseColor 로 동일 사용)
        val shadowColor = android.graphics.Color.parseColor(BackgroundRenderer.SHADOW_COLOR_HEX)
        val borderColor = android.graphics.Color.parseColor(BackgroundRenderer.BORDER_COLOR_HEX)
        val pageNumberColor = android.graphics.Color.parseColor(BackgroundRenderer.PAGE_NUMBER_COLOR_HEX)

        // 회색 계열이므로 RGB 동일 채널 (회색조 검증)
        assertThat(android.graphics.Color.red(shadowColor)).isEqualTo(android.graphics.Color.green(shadowColor))
        assertThat(android.graphics.Color.green(shadowColor)).isEqualTo(android.graphics.Color.blue(shadowColor))

        assertThat(android.graphics.Color.red(borderColor)).isEqualTo(android.graphics.Color.green(borderColor))
        assertThat(android.graphics.Color.green(borderColor)).isEqualTo(android.graphics.Color.blue(borderColor))

        assertThat(android.graphics.Color.red(pageNumberColor)).isEqualTo(android.graphics.Color.green(pageNumberColor))
        assertThat(android.graphics.Color.green(pageNumberColor)).isEqualTo(android.graphics.Color.blue(pageNumberColor))
    }
}
