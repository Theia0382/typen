package com.starpiece.docunote.presentation.compose.editor.layers

import android.graphics.Rect
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.rememberTextMeasurer
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.editor.model.EditorState
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.util.PerformanceMonitor
import com.starpiece.docunote.application.viewstate.TextInputViewState

/**
 * TextLayer Composable (Phase 4 Stage 1 - Task 1.1-1.3)
 *
 * 책임:
 * - Document의 텍스트 레이어 렌더링
 * - Canvas API를 사용한 텍스트 그리기
 * - RenderingPipeline 통합 (Task 1.3+)
 * - 뷰포트 기반 최적화
 *
 * Phase 3.5 교훈 적용:
 * - ✅ State Hoisting: 파라미터 값 직접 사용
 * - ✅ SideEffect: recomposition 추적
 * - ✅ BuildConfig.DEBUG: 조건부 로그
 * - ❌ derivedStateOf 사용 금지
 *
 * Phase 4 목표:
 * - 120Hz 렌더링 지원
 * - 뷰포트 기반 최적화
 * - RenderingPipeline 통합
 *
 * @param editorState 에디터 상태 (커서 위치, 선택 영역, 현재 서식)
 * @param document 렌더링할 문서
 * @param getParagraphBounds Paragraph의 EMU 좌표 조회 함수
 * @param renderingViewModel 렌더링 ViewModel (Stage 4: required)
 * @param modifier Compose Modifier
 *
 * 사용 예:
 * ```kotlin
 * TextLayer(
 *     editorState = editorState,
 *     document = document,
 *     getParagraphBounds = { paragraph ->
 *         layoutEngine.getParagraphBounds(paragraph)
 *     },
 *     renderingViewModel = renderingViewModel
 * )
 * ```
 */
@Composable
fun TextLayer(
    editorState: EditorState,
    document: Document,
    getParagraphBounds: (Paragraph) -> RectEMU,
    renderingViewModel: com.starpiece.docunote.application.viewmodel.RenderingViewModel,
    textInputViewModel: com.starpiece.docunote.application.viewmodel.TextInputViewModel? = null,
    cursorPosition: com.starpiece.docunote.domain.layout.model.DocumentPosition? = null,
    modifier: Modifier = Modifier
) {
    // DOCUNOTE-88 Stage 58: Composing Text State 수집
    // DOCUNOTE-88 Stage 68: State<TextInputViewState?>으로 변경
    // - collectAsState()로 State<T> 반환받음
    // - remember { mutableStateOf(null) }로 null fallback 제공
    // - Compose가 자동으로 State 변경 추적 및 Recomposition 트리거
    val textInputViewState: State<TextInputViewState?> =
        textInputViewModel?.inputState?.collectAsState()
            ?: remember { mutableStateOf(null) }

    // Task 1.1: Recomposition 추적
    val recompositionCount = remember { mutableIntStateOf(0) }
    SideEffect {
        recompositionCount.intValue++
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "TextLayer recomposition #${recompositionCount.intValue}")
            Log.d(TAG, "  - cursorPosition: section=${editorState.cursorPosition.section}, " +
                    "paragraph=${editorState.cursorPosition.paragraph}, " +
                    "offset=${editorState.cursorPosition.offset}")
            Log.d(TAG, "  - document: sections=${document.sections.size}")
            Log.d(TAG, "  - composingText: ${textInputViewState.value?.composingText ?: "(none)"}")
        }
    }

    // Task 1.1: AC4 - rememberTextMeasurer 생성
    val textMeasurer = rememberTextMeasurer()

    // Task 1.1: Recomposition 시 TextMeasurer 재생성 여부 추적
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "TextMeasurer created/updated: $textMeasurer")
        }
    }

    // DOCUNOTE-86 Stage 5: 성능 모니터링
    val performanceMonitor = remember { PerformanceMonitor("TextLayer") }

    // Task 1.1: AC2 - Canvas with fillMaxSize
    Canvas(
        modifier = modifier.fillMaxSize()
    ) {
        // Task 1.1: 기본 Canvas 설정 로그
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Canvas draw - size: ${size.width}x${size.height}")
        }

        // Task 1.2: drawIntoCanvas + nativeCanvas 패턴 적용
        drawIntoCanvas { canvas ->
            // DOCUNOTE-86 Stage 5: 프레임 시작 기록
            performanceMonitor.recordFrame()

            val nativeCanvas = canvas.nativeCanvas

            // Task 1.2: Viewport 계산
            val startTime = System.nanoTime()

            val viewport = Rect(
                0,
                0,
                size.width.toInt(),
                size.height.toInt()
            )

            val viewportTime = System.nanoTime() - startTime

            if (BuildConfig.DEBUG) {
                Log.d(TAG, "[Task 1.2] Viewport calculated: " +
                        "left=${viewport.left}, top=${viewport.top}, " +
                        "right=${viewport.right}, bottom=${viewport.bottom}, " +
                        "time=${viewportTime / 1000}μs")
            }

            // Task 1.3: RenderingViewModel 통합 (실제 렌더링)
            // Stage 4: RenderingViewModel now required (null check removed)
            val renderStartTime = System.nanoTime()

            // Task 1.3: RenderingPipeline에 뷰포트 전달
            renderingViewModel.renderingPipeline.updateViewport(viewport)

            // Task 1.3: Document 렌더링 (텍스트 + 선택 영역)
            // DOCUNOTE-88 Stage 58: Composing Text inline 렌더링 추가
            // DOCUNOTE-88 Stage 62-1: DEBUG 로그 (State 전달 확인)
            // DOCUNOTE-88 Stage 68: State delegation .value 접근 추가
            if (BuildConfig.DEBUG && textInputViewState.value?.composingText?.isNotEmpty() == true) {
                Log.d(TAG, "[Stage 62 Debug] " +
                    "composingText='${textInputViewState.value?.composingText}', " +
                    "cursorPosition=$cursorPosition")
            }

            // DOCUNOTE-101 Stage 8: Apply TransformState for zoom/pan support
            // Get current transform from ViewportManager via RenderingPipeline
            val transformState = renderingViewModel.renderingPipeline.getCurrentTransform()
            renderingViewModel.renderingPipeline.renderDocumentOnlyWithTransform(
                nativeCanvas,
                document,
                getParagraphBounds,
                transformState,
                editorState.selection,
                composingText = textInputViewState.value?.composingText ?: "",
                composingPosition = cursorPosition.takeIf { textInputViewState.value?.composingText?.isNotEmpty() == true }
            )

            if (BuildConfig.DEBUG) {
                Log.d(TAG, "[Task 1.3] RenderingPipeline.renderDocumentOnlyWithTransform() called")
                Log.d(TAG, "  - document sections: ${document.sections.size}")
                Log.d(TAG, "  - selection: ${editorState.selection}")
                Log.d(TAG, "  - transform: scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})")
            }

            val renderTime = System.nanoTime() - renderStartTime
            val totalTime = System.nanoTime() - startTime

            if (BuildConfig.DEBUG) {
                Log.d(TAG, "[Task 1.2] Performance: " +
                        "viewport=${viewportTime / 1000}μs, " +
                        "render=${renderTime / 1000}μs, " +
                        "total=${totalTime / 1000}μs")

                // 120Hz 목표: 8.3ms per frame
                val targetTimeNs = 8_300_000L  // 8.3ms in nanoseconds
                val remainingBudget = targetTimeNs - totalTime

                Log.d(TAG, "[Task 1.2] Frame budget: " +
                        "used=${totalTime / 1_000_000}ms, " +
                        "target=8.3ms, " +
                        "remaining=${remainingBudget / 1_000_000}ms")

                // DOCUNOTE-86 Stage 5: FPS 통계 로그
                performanceMonitor.logStats(enableWarning = true)
            }
        }
    }
}

private const val TAG = "TextLayer"
