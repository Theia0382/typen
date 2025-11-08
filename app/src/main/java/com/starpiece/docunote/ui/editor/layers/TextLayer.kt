package com.starpiece.docunote.ui.editor.layers

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.rememberTextMeasurer
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.editor.model.EditorState
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * TextLayer Composable (Phase 4 Stage 1 - Task 1.1)
 *
 * 책임:
 * - Document의 텍스트 레이어 렌더링
 * - Canvas API를 사용한 텍스트 그리기
 * - RenderingPipeline 통합 (Task 1.2+)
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
 * @param modifier Compose Modifier
 *
 * 사용 예:
 * ```kotlin
 * TextLayer(
 *     editorState = editorState,
 *     document = document,
 *     getParagraphBounds = { paragraph ->
 *         layoutEngine.getParagraphBounds(paragraph)
 *     }
 * )
 * ```
 */
@Composable
fun TextLayer(
    editorState: EditorState,
    document: Document,
    getParagraphBounds: (Paragraph) -> RectEMU,
    modifier: Modifier = Modifier
) {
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

    // Task 1.1: AC2 - Canvas with fillMaxSize
    Canvas(
        modifier = modifier.fillMaxSize()
    ) {
        // Task 1.1: 기본 Canvas 설정 로그
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Canvas draw - size: ${size.width}x${size.height}")
        }

        // Task 1.2: RenderingPipeline 통합 준비
        // TODO: drawIntoCanvas + nativeCanvas 패턴 적용
        // TODO: Viewport 계산
        // TODO: RenderingPipeline.renderDocumentOnly() 호출
        //
        // 향후 구현 예시:
        // drawIntoCanvas { canvas ->
        //     val nativeCanvas = canvas.nativeCanvas
        //
        //     // Viewport 계산
        //     val viewport = Rect(
        //         0,
        //         0,
        //         size.width.toInt(),
        //         size.height.toInt()
        //     )
        //
        //     // RenderingPipeline 호출
        //     renderingViewModel.renderingPipeline.updateViewport(viewport)
        //     renderingViewModel.renderingPipeline.renderDocumentOnly(
        //         nativeCanvas,
        //         document,
        //         getParagraphBounds,
        //         editorState.selection
        //     )
        // }
    }
}

private const val TAG = "TextLayer"
