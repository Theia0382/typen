package com.starpiece.docunote.presentation.handwriting.compose

import android.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.ink.geometry.AffineTransform
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke as InkStroke
import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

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
 * 손글씨 Canvas (터치 입력 지원, 지우개 포함)
 *
 * Phase 3 Stage 5: 터치 입력 → Ink Stroke 변환
 * Phase 5 Stage 34: State Hoisting 적용
 * Phase 5 Stage 40: Hotfix - 이중 렌더링 제거 (liveStroke만 렌더링)
 * Phase 5 Stage 51: 지우개 모드 입력 처리 및 커서 렌더링
 *
 * HandwritingInputHandler를 통합하여 실시간 손글씨 입력을 지원합니다.
 * 터치 이벤트를 InProgressStroke로 변환하고 실시간 렌더링을 수행합니다.
 * 지우개 모드에서는 터치를 추적하고 지우개 커서를 표시합니다.
 *
 * **아키텍처 (SRP 복원)**:
 * - 책임: 터치 입력 + 실시간 프리뷰만 (liveStroke 또는 지우개 커서)
 * - 완성된 스트로크 렌더링은 RenderingPipeline이 담당
 * - Notifies stroke additions via [onStrokeAdded]
 * - 지우개 동작은 [onErase] 콜백으로 ViewModel에 위임
 * - HandwritingInputHandler: 터치 이벤트 → InkStroke 변환
 * - CanvasStrokeRenderer: Live stroke만 렌더링
 *
 * **동작 흐름 (펜 모드)**:
 * 1. 터치 다운 → onStrokeStart() → liveStroke = null
 * 2. 터치 이동 → onStrokeUpdate(inkStroke) → liveStroke = inkStroke
 * 3. 터치 업 → onStrokeEnd(stroke) → onStrokeAdded(stroke), liveStroke = null
 * 4. Parent ViewModel adds stroke to Document
 * 5. RenderingPipeline renders completed strokes from Document
 *
 * **동작 흐름 (지우개 모드)**:
 * 1. 터치 다운 → eraserPosition 업데이트, onErase() 콜백
 * 2. 터치 이동 → eraserPosition 업데이트, onErase() 콜백 (반복)
 * 3. 터치 업 → eraserPosition = null, onEraseEnd() 콜백
 * 4. ViewModel.eraseDrawingElementsAt()으로 교차 DrawingElement 삭제
 *
 * **사용 예시**:
 * ```kotlin
 * InteractiveHandwritingCanvas(
 *     penType = PenType.PRESSURE_PEN,
 *     color = Color.BLUE,
 *     width = 3.0f,
 *     onStrokeAdded = { stroke ->
 *         handwritingViewModel.addStroke(stroke)
 *     },
 *     onErase = { point ->
 *         handwritingViewModel.eraseDrawingElementsAt(...)
 *     },
 *     inputFilter = { change ->
 *         // 스타일러스는 항상 처리, 터치는 특정 모드에서만 처리
 *         change.type == PointerType.Stylus || inputMode == InputMode.HandwritingInput
 *     }
 * )
 * ```
 *
 * @param penType 펜 타입 (PEN, PRESSURE_PEN, HIGHLIGHTER, ERASER)
 * @param color 색상 (ARGB)
 * @param width 기본 굵기 (Points)
 * @param modifier Modifier
 * @param onStrokeAdded 스트로크 완료 콜백 (펜 모드)
 * @param onErase 지우개 모션 콜백 (지우개 모드)
 * @param onEraseEnd 지우개 종료 콜백 (지우개 모드)
 * @param eraserPositionOverride 지우개 위치 오버라이드 (선택적)
 * @param inputFilter 입력 필터링 콜백 (true=처리, false=무시, 기본값=모두 처리)
 *
 * @see HandwritingInputHandler
 * @see androidx.ink.strokes.Stroke
 * @see HandwritingViewModel
 * @see PenType.ERASER
 */
@Composable
fun InteractiveHandwritingCanvas(
    penType: PenType = PenType.PEN,
    color: Int = Color.BLACK,
    width: Float = 2.0f,
    modifier: Modifier = Modifier,
    onStrokeAdded: (Stroke) -> Unit = {},
    onErase: (eraserCenterScreen: androidx.compose.ui.geometry.Offset, eraserRadiusPx: Float) -> Unit = { _, _ -> },
    onEraseEnd: () -> Unit = {},
    eraserPositionOverride: androidx.compose.ui.geometry.Offset? = null,
    inputFilter: (PointerInputChange) -> Boolean = { true }
) {
    // DPI 계산
    val dpi = LocalDensity.current.density * 160f

    // 현재 그리는 중인 스트로크 (Local State) - Stage 34: liveStroke만 local state로 유지
    var liveStroke by remember { mutableStateOf<InkStroke?>(null) }

    // 지우개 상태 (Stage 51): 지우개 위치 및 반경
    var eraserPosition by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var eraserRadiusPx by remember { mutableStateOf(0f) }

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

    // 지우개 반경 (Pixel 단위) - Stage 51: 지우개 기본 너비를 반경으로 사용
    val eraserRadiusPxMemo = remember(penType, width, dpi) {
        if (penType == PenType.ERASER) {
            // 지우개 기본 너비: 15.0pt, 반경으로 사용 (화면 좌표)
            CoordinateSystem.pointToPixel(penType.getDefaultWidth() / 2f, dpi)
        } else {
            0f
        }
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
                // Stage 34: 스트로크 완성 → ViewModel에 전달 (internal state 제거)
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


    // Canvas 렌더링 + 터치 입력 처리
    // Stage 27: onSizeChanged 추가 - Canvas 크기 검증
    // Stage 40: 완성된 스트로크 렌더링 제거 - liveStroke만 렌더링
    // Stage 51: 지우개 모드 입력 처리 추가
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size: IntSize ->
                    if (BuildConfig.DEBUG) {
                        Log.d("InteractiveHandwritingCanvas.Size", "[Stage 27] Canvas size: width=${size.width}, height=${size.height}")
                    }
                }
                .then(
                    if (penType != PenType.ERASER) {
                        inputHandler.createInputModifier(inputFilter)
                    } else {
                        Modifier
                    }
                )
        ) {
            val startTime = System.nanoTime()
            val canvas = drawContext.canvas.nativeCanvas

            // Stage 40: 실시간 스트로크만 렌더링 (완성된 스트로크는 RenderingPipeline이 담당)
            if (penType != PenType.ERASER) {
                liveStroke?.let { inProgress ->
                    renderer.draw(canvas, inProgress, identityTransform)
                }
            } else {
                // Stage 51: 지우개 모드에서는 지우개 커서만 렌더링 (스트로크 없음)
                // 지우개 커서는 Compose Canvas의 drawCircle로 그림
            }

            val elapsedNanos = System.nanoTime() - startTime
            if (BuildConfig.DEBUG && (liveStroke != null || eraserPosition != null)) {
                val frameTimeMs = elapsedNanos / 1_000_000f
                val debugMsg = if (penType == PenType.ERASER) {
                    "[Stage 51] Render time: ${"%.2f".format(frameTimeMs)}ms for eraser cursor"
                } else {
                    "[Stage 40] Render time: ${"%.2f".format(frameTimeMs)}ms for live stroke"
                }
                Log.v("InteractiveHandwritingCanvas", debugMsg)
            }
        }

        // Stage 51: 지우개 커서 렌더링 (Canvas 위에 오버레이)
        val displayEraserPosition = eraserPositionOverride ?: eraserPosition
        if (penType == PenType.ERASER && displayEraserPosition != null) {
            Canvas(
                modifier = Modifier.fillMaxSize()
            ) {
                drawCircle(
                    color = androidx.compose.ui.graphics.Color.Gray.copy(alpha = 0.5f),
                    radius = eraserRadiusPx,
                    center = displayEraserPosition,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
                )
            }
        }
    }
}

/**
 * Preview: 대화형 손글씨 Canvas (터치 입력 지원)
 *
 * Phase 3 Stage 5: 터치 입력을 통한 실시간 손글씨 렌더링 검증
 * Phase 5 Stage 34: State Hoisting 적용
 * Phase 5 Stage 40: Hotfix - liveStroke만 렌더링
 * Phase 5 Stage 51: 지우개 모드 추가
 *
 * 주의: Compose Preview에서는 터치 이벤트를 시뮬레이션할 수 없으므로
 * 실제 디바이스/에뮬레이터에서 테스트해야 합니다.
 */
@Preview(name = "Interactive Handwriting Canvas - Pen Mode", showBackground = true)
@Composable
private fun PreviewInteractiveHandwritingCanvas_PenMode() {
    DocunoteTheme {
        InteractiveHandwritingCanvas(
            penType = PenType.PRESSURE_PEN,
            color = Color.BLUE,
            width = 3.0f,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Preview: 지우개 모드 Canvas
 *
 * Phase 5 Stage 51: 지우개 모드 입력 처리 및 커서 렌더링 검증
 *
 * 주의: Compose Preview에서는 터치 이벤트를 시뮬레이션할 수 없으므로
 * 실제 디바이스/에뮬레이터에서 테스트해야 합니다.
 */
@Preview(name = "Interactive Handwriting Canvas - Eraser Mode", showBackground = true)
@Composable
private fun PreviewInteractiveHandwritingCanvas_EraserMode() {
    DocunoteTheme {
        InteractiveHandwritingCanvas(
            penType = PenType.ERASER,
            color = Color.BLACK,
            width = 15.0f,
            modifier = Modifier.fillMaxSize()
        )
    }
}
