package com.starpiece.docunote.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.domain.handwriting.StrokeEngine

/**
 * ViewModelProvider.Factory for RenderingViewModel
 *
 * Phase 3 Stage 5: RenderingViewModel 생성을 위한 Factory
 *
 * 문제:
 * - RenderingViewModel은 no-arg 생성자가 없음
 * - by viewModels()만 사용하면 NoSuchMethodException 발생
 *
 * 해결:
 * - ViewModelProvider.Factory 구현
 * - RenderingPipeline, StrokeEngine 주입
 * - InputHandlerManager는 나중에 setInputHandlerManager()로 설정 (순환 참조 방지)
 *
 * 나머지 5개 ViewModel은 EditorViewModel이 내부에서 생성하므로
 * EditorActivity에서 viewModel.cursorViewModel 형식으로 접근
 *
 * 사용법:
 * ```kotlin
 * val renderingViewModelFactory = RenderingViewModelFactory(
 *     renderingPipeline = viewModel.renderingPipeline,
 *     strokeEngine = viewModel.strokeEngine
 * )
 * val renderingViewModel: RenderingViewModel by viewModels { renderingViewModelFactory }
 * ```
 *
 * @param renderingPipeline RenderingPipeline 인스턴스
 * @param strokeEngine StrokeEngine 인스턴스
 */
class RenderingViewModelFactory(
    private val renderingPipeline: RenderingPipeline,
    private val strokeEngine: StrokeEngine
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(RenderingViewModel::class.java) -> {
                RenderingViewModel(renderingPipeline, strokeEngine) as T
            }
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}. This factory only creates RenderingViewModel.")
        }
    }
}
