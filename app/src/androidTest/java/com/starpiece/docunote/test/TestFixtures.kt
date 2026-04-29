package com.starpiece.docunote.test

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.StrokeEngineImpl
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.application.viewmodel.RenderingViewModel

/**
 * TestFixtures - Recomposition 테스트를 위한 객체 생성 헬퍼
 *
 * DOCUNOTE-86 Stage 6에서 사용됩니다.
 *
 * 문제:
 * - Clean Architecture의 복잡한 의존성 체인
 * - 순환 의존성 (PositionCalculator ↔ TextMeasurement)
 *
 * 해결:
 * - 단계적 객체 생성으로 순환 의존성 해결
 * - 테스트 전용 헬퍼 함수 제공
 * - 재사용 가능한 TestFixture 패턴
 *
 * 사용 예:
 * ```kotlin
 * val fixtures = TestFixtures.create()
 * val renderingViewModel = fixtures.createRenderingViewModel(document)
 * val positionCalculator = fixtures.createPositionCalculator(document)
 * ```
 */
object TestFixtures {

    /**
     * Context 조회
     *
     * Instrumentation 테스트 전용 Context를 반환합니다.
     *
     * @return Android Context
     */
    fun getContext(): Context {
        return InstrumentationRegistry.getInstrumentation().targetContext
    }

    /**
     * PositionCalculator 생성
     *
     * AndroidTextMeasurement과 PositionCalculator의 순환 의존성을 해결합니다.
     *
     * 생성 순서:
     * 1. Mock TextMeasurement 생성 (간단한 구현)
     * 2. PositionCalculator 생성 (Mock TextMeasurement 사용)
     * 3. PaintPool 생성 (PositionCalculator 사용)
     * 4. 실제 AndroidTextMeasurement 생성
     * 5. 최종 PositionCalculator 재생성 (실제 TextMeasurement 사용)
     *
     * @param document 문서 객체
     * @return PositionCalculator 인스턴스
     */
    fun createPositionCalculator(document: Document): PositionCalculator {
        val context = getContext()
        val screenDensity = context.resources.displayMetrics.density

        // Step 1: Mock TextMeasurement (테스트 전용 간단 구현)
        val mockTextMeasurement = MockTextMeasurement()

        // Step 2: 임시 PositionCalculator (Mock TextMeasurement 사용)
        val tempPositionCalculator = PositionCalculatorImpl(
            document = document,
            screenDensity = screenDensity,
            textMeasurement = mockTextMeasurement
        )

        // Step 3: DPI 계산 및 PaintPool 생성 (DOCUNOTE-142 Stage 4: FontResolver 주입)
        val dpi = screenDensity * 160f
        val fontResolver = FontResolver(context.assets)
        val paintPool = PaintPool(dpi, fontResolver)

        // Step 4: 실제 AndroidTextMeasurement 생성
        val textMeasurement = AndroidTextMeasurement(paintPool)

        // Step 5: 최종 PositionCalculator 생성 (실제 textMeasurement 사용)
        return PositionCalculatorImpl(
            document = document,
            screenDensity = screenDensity,
            textMeasurement = textMeasurement
        )
    }

    /**
     * RenderingViewModel 생성
     *
     * Stage 6 테스트에서 TextLayer.renderingViewModel 파라미터에 전달할 수 있는
     * 완전한 RenderingViewModel 인스턴스를 생성합니다.
     *
     * 생성 순서:
     * 1. PositionCalculator 생성 (순환 의존성 해결)
     * 2. PaintPool 생성
     * 3. TextRenderer 생성
     * 4. RenderingPipeline 생성
     * 5. StrokeEngine 생성
     * 6. RenderingViewModel 생성
     *
     * @param document 문서 객체
     * @return RenderingViewModel 인스턴스
     */
    fun createRenderingViewModel(document: Document): RenderingViewModel {
        // Step 1: PositionCalculator 생성 (순환 의존성 해결 포함)
        val positionCalculator = createPositionCalculator(document)

        // Step 2: DPI 계산 및 PaintPool 생성 (DOCUNOTE-142 Stage 4: FontResolver 주입)
        val context = getContext()
        val dpi = context.resources.displayMetrics.density * 160f
        val fontResolver = FontResolver(context.assets)
        val paintPool = PaintPool(dpi, fontResolver)

        // Step 3: TextRenderer 생성
        val textRenderer = com.starpiece.docunote.presentation.rendering.TextRenderer(dpi, paintPool)

        // Step 4: RenderingPipeline 생성
        val renderingPipeline = RenderingPipeline(
            positionCalculator = positionCalculator,
            textRenderer = textRenderer
        )

        // Step 5: StrokeEngine 생성
        val strokeEngine: StrokeEngine = StrokeEngineImpl(document = document)

        // Step 6: RenderingViewModel 생성
        return RenderingViewModel(
            renderingPipeline = renderingPipeline,
            strokeEngine = strokeEngine
        )
    }

    /**
     * PaintPool 생성
     *
     * SelectionLayerTest에서 사용할 PaintPool을 생성합니다.
     *
     * @param document 문서 객체
     * @return PaintPool 인스턴스
     */
    fun createPaintPool(document: Document): PaintPool {
        val context = getContext()
        val dpi = context.resources.displayMetrics.density * 160f
        // DOCUNOTE-142 Stage 4: FontResolver 주입
        val fontResolver = FontResolver(context.assets)
        return PaintPool(dpi, fontResolver)
    }
}

/**
 * Mock TextMeasurement 구현 (테스트 전용)
 *
 * 순환 의존성 해결을 위한 간단한 Mock 구현입니다.
 * 실제 텍스트 측정은 하지 않고 기본 값만 반환합니다.
 */
private class MockTextMeasurement : com.starpiece.docunote.domain.layout.ITextMeasurement {
    override fun measureTextWidth(
        format: com.starpiece.docunote.domain.document.model.TextFormat,
        text: String,
        start: Int,
        end: Int
    ): Float {
        // 간단한 추정: 한 글자당 10px
        return (end - start) * 10f
    }

    override fun measureTextWidth(
        format: com.starpiece.docunote.domain.document.model.TextFormat,
        text: String
    ): Float {
        // 간단한 추정: 한 글자당 10px
        return text.length * 10f
    }

    override fun getTextHeight(
        format: com.starpiece.docunote.domain.document.model.TextFormat
    ): Float {
        // 간단한 추정: 폰트 크기 기반 (절반 포인트 단위 → 픽셀)
        return format.fontSize.toFloat() * 0.5f * 1.2f  // 1.2배 line height
    }
}
