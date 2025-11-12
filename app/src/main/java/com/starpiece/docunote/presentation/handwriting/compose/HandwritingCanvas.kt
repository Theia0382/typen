package com.starpiece.docunote.presentation.handwriting.compose

import android.graphics.Color
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.ink.geometry.AffineTransform
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke as InkStroke
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * 손글씨 Canvas (Compose 기반)
 *
 * Phase 3: Android Ink API 통합
 * - CanvasStrokeRenderer 사용
 * - 완성된 스트로크 렌더링
 * - 120Hz 목표
 *
 * **아키텍처**:
 * - Presentation Layer (Compose)
 * - CanvasStrokeRenderer: Ink API 제공 Renderer
 * - Brush 캐싱: remember()로 성능 최적화
 * - Ink Stroke 변환 캐싱: strokes 변경 시만 재계산
 *
 * **Note**: Phase 3 Stage 3에서는 완성된 스트로크 렌더링을 구현합니다.
 * 실시간 입력은 Stage 5에서 구현됩니다.
 *
 * **사용 예시**:
 * ```kotlin
 * val strokes by viewModel.strokes.collectAsState()
 *
 * HandwritingCanvas(
 *     strokes = strokes,
 *     currentPenType = PenType.PEN,
 *     currentColor = Color.Black.toArgb(),
 *     currentWidth = 2.0f,
 *     dpi = 160f
 * )
 * ```
 *
 * @param strokes 완성된 스트로크 (Domain model)
 * @param currentPenType 현재 펜 타입 (미사용, 향후 확장용)
 * @param currentColor 현재 색상 (미사용, 향후 확장용)
 * @param currentWidth 현재 굵기 (미사용, 향후 확장용)
 * @param dpi 화면 DPI
 * @param modifier Modifier
 *
 * @see androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
 * @see BrushFactory
 * @see InkStrokeConverter
 */
@Composable
fun HandwritingCanvas(
    strokes: List<Stroke>,
    currentPenType: PenType,
    currentColor: Int,
    currentWidth: Float,
    dpi: Float,
    modifier: Modifier = Modifier
) {
    // Performance tracking: Recomposition counter (Stage 6 optimization)
    val recompositionCount = remember { mutableStateOf(0) }
    recompositionCount.value++

    // Log recomposition frequency for performance analysis
    androidx.compose.runtime.LaunchedEffect(recompositionCount.value) {
        if (BuildConfig.DEBUG && recompositionCount.value % 10 == 0) {
            Log.d("HandwritingCanvas", "Recomposition count: ${recompositionCount.value}")
        }
    }

    // 1. CanvasStrokeRenderer 생성 (재사용)
    val renderer = remember { CanvasStrokeRenderer.create() }

    // 2. Identity AffineTransform (변환 없음)
    val identityTransform = remember { AffineTransform.IDENTITY }

    // 3. Ink Stroke 변환 (strokes 변경 시만 재계산) - Stage 6 최적화: 명시적 key 지정
    // strokes, dpi 변경 시에만 재계산하여 불필요한 변환 방지
    val inkStrokes = remember(strokes, dpi) {
        val startTime = System.currentTimeMillis()
        val result = strokes.mapNotNull { stroke ->
            try {
                val strokeBrush = BrushFactory.createBrush(
                    stroke.penType,
                    stroke.color,
                    CoordinateSystem.pointToPixel(stroke.baseWidth, dpi)
                )
                InkStrokeConverter.toInkStroke(stroke, strokeBrush, dpi)
            } catch (e: Exception) {
                // 빈 스트로크나 변환 오류 시 null 반환
                null
            }
        }
        val elapsedTime = System.currentTimeMillis() - startTime
        if (BuildConfig.DEBUG) {
            Log.d("HandwritingCanvas", "InkStroke conversion: ${result.size} strokes in ${elapsedTime}ms")
        }
        result
    }

    // 4. Canvas를 사용하여 스트로크 렌더링
    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("handwriting_canvas")  // Stage 8-1: 테스트용 Tag 추가
        ) {
            val startTime = System.nanoTime()
            val canvas = drawContext.canvas.nativeCanvas

            // 모든 완성된 스트로크를 렌더링
            inkStrokes.forEach { inkStroke ->
                renderer.draw(canvas, inkStroke, identityTransform)
            }

            val elapsedNanos = System.nanoTime() - startTime
            if (BuildConfig.DEBUG && inkStrokes.isNotEmpty()) {
                val frameTimeMs = elapsedNanos / 1_000_000f
                Log.v("HandwritingCanvas", "Render time: ${"%.2f".format(frameTimeMs)}ms for ${inkStrokes.size} strokes")
            }
        }

        // Stage 8-1: 디버그 모드에서 손글씨 모드 활성 표시
        if (BuildConfig.DEBUG) {
            Text(
                text = "손글씨 모드 활성",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .background(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

// ========================================
// Preview Functions
// ========================================

/**
 * Preview: 빈 캔버스
 *
 * 아무 스트로크도 없는 상태를 확인합니다.
 */
@Preview(name = "HandwritingCanvas - Empty", showBackground = true)
@Composable
private fun PreviewHandwritingCanvas_Empty() {
    DocunoteTheme {
        HandwritingCanvas(
            strokes = emptyList(),
            currentPenType = PenType.PEN,
            currentColor = Color.BLACK,
            currentWidth = 2.0f,
            dpi = 160f,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Preview: 단일 스트로크 (PEN)
 *
 * 일반 펜으로 그린 간단한 대각선 스트로크를 렌더링합니다.
 * 포인트: (0, 0) → (1000000 EMU, 1000000 EMU)
 */
@Preview(name = "HandwritingCanvas - Single Stroke (PEN)", showBackground = true)
@Composable
private fun PreviewHandwritingCanvas_SingleStroke() {
    val testStroke = Stroke(
        id = "preview-1",
        penType = PenType.PEN,
        color = Color.BLACK,
        baseWidth = 2.0f
    ).apply {
        // 대각선 스트로크 (0, 0) → (1000000 EMU, 1000000 EMU)
        addPoint(StrokePoint(x = 0, y = 0, pressure = 1.0f))
        addPoint(StrokePoint(x = 500000, y = 500000, pressure = 1.0f))
        addPoint(StrokePoint(x = 1000000, y = 1000000, pressure = 1.0f))
    }

    DocunoteTheme {
        HandwritingCanvas(
            strokes = listOf(testStroke),
            currentPenType = PenType.PEN,
            currentColor = Color.BLACK,
            currentWidth = 2.0f,
            dpi = 160f,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Preview: 여러 스트로크 (다양한 펜 타입)
 *
 * 3가지 펜 타입을 모두 렌더링합니다:
 * - PEN: 검은색 일반 펜
 * - PRESSURE_PEN: 파란색 필압 펜 (필압 변화)
 * - HIGHLIGHTER: 노란색 형광펜 (반투명)
 */
@Preview(name = "HandwritingCanvas - Multiple Strokes", showBackground = true)
@Composable
private fun PreviewHandwritingCanvas_MultipleStrokes() {
    val penStroke = Stroke(
        id = "preview-pen",
        penType = PenType.PEN,
        color = Color.BLACK,
        baseWidth = 2.0f
    ).apply {
        // 수평선
        addPoint(StrokePoint(x = 100000, y = 200000, pressure = 1.0f))
        addPoint(StrokePoint(x = 900000, y = 200000, pressure = 1.0f))
    }

    val pressurePenStroke = Stroke(
        id = "preview-pressure",
        penType = PenType.PRESSURE_PEN,
        color = Color.BLUE,
        baseWidth = 3.0f
    ).apply {
        // 필압 변화가 있는 곡선
        addPoint(StrokePoint(x = 100000, y = 400000, pressure = 0.3f))
        addPoint(StrokePoint(x = 300000, y = 350000, pressure = 0.7f))
        addPoint(StrokePoint(x = 500000, y = 400000, pressure = 1.0f))
        addPoint(StrokePoint(x = 700000, y = 350000, pressure = 0.5f))
        addPoint(StrokePoint(x = 900000, y = 400000, pressure = 0.2f))
    }

    val highlighterStroke = Stroke(
        id = "preview-highlighter",
        penType = PenType.HIGHLIGHTER,
        color = Color.YELLOW,
        baseWidth = 4.0f
    ).apply {
        // 수평선 (형광펜)
        addPoint(StrokePoint(x = 100000, y = 600000, pressure = 1.0f))
        addPoint(StrokePoint(x = 900000, y = 600000, pressure = 1.0f))
    }

    DocunoteTheme {
        HandwritingCanvas(
            strokes = listOf(penStroke, pressurePenStroke, highlighterStroke),
            currentPenType = PenType.PEN,
            currentColor = Color.BLACK,
            currentWidth = 2.0f,
            dpi = 160f,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Preview: 다양한 색상 (펜 타입별 색상 조합)
 *
 * Stage 3에서는 InProgressStrokes Composable 구조 검증에 집중하므로
 * 실제 스트로크 렌더링은 Stage 4에서 Canvas를 통해 구현됩니다.
 */
@Preview(name = "HandwritingCanvas - Various Colors", showBackground = true)
@Composable
private fun PreviewHandwritingCanvas_VariousColors() {
    val blackStroke = Stroke(
        id = "black",
        penType = PenType.PEN,
        color = Color.BLACK,
        baseWidth = 2.0f
    ).apply {
        addPoint(StrokePoint(x = 100000, y = 200000, pressure = 1.0f))
        addPoint(StrokePoint(x = 900000, y = 200000, pressure = 1.0f))
    }

    val redStroke = Stroke(
        id = "red",
        penType = PenType.PEN,
        color = Color.RED,
        baseWidth = 2.0f
    ).apply {
        addPoint(StrokePoint(x = 100000, y = 400000, pressure = 1.0f))
        addPoint(StrokePoint(x = 900000, y = 400000, pressure = 1.0f))
    }

    DocunoteTheme {
        HandwritingCanvas(
            strokes = listOf(blackStroke, redStroke),
            currentPenType = PenType.PEN,
            currentColor = Color.BLUE,
            currentWidth = 3.0f,
            dpi = 160f,
            modifier = Modifier.fillMaxSize()
        )
    }
}

// ========================================
// Interactive Handwriting Canvas (Phase 3 Stage 5)
// ========================================

/**
 * 손글씨 Canvas (터치 입력 지원)
 *
 * Phase 3 Stage 5: 터치 입력 → Ink Stroke 변환
 *
 * HandwritingInputHandler를 통합하여 실시간 손글씨 입력을 지원합니다.
 * 터치 이벤트를 InProgressStroke로 변환하고 실시간 렌더링을 수행합니다.
 *
 * **아키텍처**:
 * - Compose State: liveStroke (InkStroke?), strokes (List<Stroke>)
 * - HandwritingInputHandler: 터치 이벤트 → InkStroke 변환
 * - CanvasStrokeRenderer: Finished strokes + Live stroke 렌더링
 *
 * **동작 흐름**:
 * 1. 터치 다운 → onStrokeStart() → liveStroke = null
 * 2. 터치 이동 → onStrokeUpdate(inkStroke) → liveStroke = inkStroke
 * 3. 터치 업 → onStrokeEnd(stroke) → strokes += stroke, liveStroke = null
 *
 * **사용 예시**:
 * ```kotlin
 * InteractiveHandwritingCanvas(
 *     penType = PenType.PRESSURE_PEN,
 *     color = Color.BLUE,
 *     width = 3.0f
 * )
 * ```
 *
 * @param penType 펜 타입
 * @param color 색상 (ARGB)
 * @param width 기본 굵기 (Points)
 * @param modifier Modifier
 * @param onStrokeAdded 스트로크 완료 콜백 (optional)
 *
 * @see HandwritingInputHandler
 * @see androidx.ink.strokes.Stroke
 */
@Composable
fun InteractiveHandwritingCanvas(
    penType: PenType = PenType.PEN,
    color: Int = Color.BLACK,
    width: Float = 2.0f,
    modifier: Modifier = Modifier,
    onStrokeAdded: (Stroke) -> Unit = {}
) {
    // Performance tracking: Recomposition counter (Stage 6 optimization)
    val recompositionCount = remember { mutableStateOf(0) }
    recompositionCount.value++

    // Log recomposition frequency for performance analysis
    androidx.compose.runtime.LaunchedEffect(recompositionCount.value) {
        if (BuildConfig.DEBUG && recompositionCount.value % 10 == 0) {
            Log.d("InteractiveHandwritingCanvas", "Recomposition count: ${recompositionCount.value}")
        }
    }

    // DPI 계산
    val dpi = LocalDensity.current.density * 160f

    // 완성된 스트로크 리스트 (State) - Stage 6: 독립적인 State 관리
    var strokes by remember { mutableStateOf<List<Stroke>>(emptyList()) }

    // 현재 그리는 중인 스트로크 (State) - Stage 6: 독립적인 State 관리
    var liveStroke by remember { mutableStateOf<InkStroke?>(null) }

    // 현재 Brush (펜 타입에 따라 변경) - Stage 6 최적화: 명시적 key 지정
    val currentBrush = remember(penType, color, width, dpi) {
        if (BuildConfig.DEBUG) {
            Log.d("InteractiveHandwritingCanvas", "Brush created: penType=$penType, color=$color, width=$width")
        }
        BrushFactory.createBrush(
            penType,
            color,
            CoordinateSystem.pointToPixel(width, dpi)
        )
    }

    // HandwritingInputHandler 생성 - Stage 6 최적화: dpi 변경 시에만 재생성
    val inputHandler = remember(dpi) {
        if (BuildConfig.DEBUG) {
            Log.d("InteractiveHandwritingCanvas", "InputHandler created with dpi=$dpi")
        }
        HandwritingInputHandler(
            onStrokeStart = {
                // 드래그 시작 시 live stroke 초기화
                liveStroke = null
            },
            onStrokeUpdate = { inkStroke ->
                // 실시간 스트로크 업데이트
                liveStroke = inkStroke
            },
            onStrokeEnd = { stroke ->
                // 스트로크 완성 → 리스트에 추가
                strokes = strokes + stroke
                liveStroke = null
                onStrokeAdded(stroke)
            },
            getCurrentBrush = { currentBrush },
            getCurrentPenType = { penType },
            getCurrentColor = { color },
            getCurrentWidth = { width },
            dpi = dpi
        )
    }

    // CanvasStrokeRenderer 생성 (재사용)
    val renderer = remember { CanvasStrokeRenderer.create() }

    // Identity AffineTransform (변환 없음)
    val identityTransform = remember { AffineTransform.IDENTITY }

    // Finished Strokes를 Ink Stroke로 변환 (캐싱) - Stage 6 최적화: 명시적 key 지정
    val inkStrokes = remember(strokes, dpi) {
        val startTime = System.currentTimeMillis()
        val result = strokes.mapNotNull { stroke ->
            try {
                val strokeBrush = BrushFactory.createBrush(
                    stroke.penType,
                    stroke.color,
                    CoordinateSystem.pointToPixel(stroke.baseWidth, dpi)
                )
                InkStrokeConverter.toInkStroke(stroke, strokeBrush, dpi)
            } catch (e: Exception) {
                null
            }
        }
        val elapsedTime = System.currentTimeMillis() - startTime
        if (BuildConfig.DEBUG && result.isNotEmpty()) {
            Log.d("InteractiveHandwritingCanvas", "InkStroke conversion: ${result.size} strokes in ${elapsedTime}ms")
        }
        result
    }

    // Canvas 렌더링 + 터치 입력 처리
    // Stage 27: onSizeChanged 추가 - Canvas 크기 검증
    Canvas(
        modifier = modifier
            .onSizeChanged { size: IntSize ->
                if (BuildConfig.DEBUG) {
                    Log.d("InteractiveHandwritingCanvas.Size", "[Stage 27] Canvas size: width=${size.width}, height=${size.height}")
                }
            }
            .fillMaxSize()
            .then(inputHandler.createInputModifier())
    ) {
        val startTime = System.nanoTime()
        val canvas = drawContext.canvas.nativeCanvas

        // 1. 완성된 스트로크 렌더링
        inkStrokes.forEach { inkStroke ->
            renderer.draw(canvas, inkStroke, identityTransform)
        }

        // 2. 실시간 스트로크 렌더링 (있는 경우)
        liveStroke?.let { inProgress ->
            renderer.draw(canvas, inProgress, identityTransform)
        }

        val elapsedNanos = System.nanoTime() - startTime
        if (BuildConfig.DEBUG && (inkStrokes.isNotEmpty() || liveStroke != null)) {
            val frameTimeMs = elapsedNanos / 1_000_000f
            val totalStrokes = inkStrokes.size + if (liveStroke != null) 1 else 0
            Log.v("InteractiveHandwritingCanvas", "Render time: ${"%.2f".format(frameTimeMs)}ms for $totalStrokes strokes")
        }
    }
}

/**
 * Preview: 대화형 손글씨 Canvas (터치 입력 지원)
 *
 * Phase 3 Stage 5: 터치 입력을 통한 실시간 손글씨 렌더링 검증
 *
 * 주의: Compose Preview에서는 터치 이벤트를 시뮬레이션할 수 없으므로
 * 실제 디바이스/에뮬레이터에서 테스트해야 합니다.
 */
@Preview(name = "Interactive Handwriting Canvas", showBackground = true)
@Composable
private fun PreviewInteractiveHandwritingCanvas() {
    DocunoteTheme {
        InteractiveHandwritingCanvas(
            penType = PenType.PRESSURE_PEN,
            color = Color.BLUE,
            width = 3.0f,
            modifier = Modifier.fillMaxSize()
        )
    }
}
