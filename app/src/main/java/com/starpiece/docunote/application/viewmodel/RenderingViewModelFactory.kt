package com.starpiece.docunote.application.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
// DOCUNOTE-157 Stage 3 (UDQ-7 = A): RenderingPipeline 구체 클래스는 신규 [RenderingPipeline]
// interface (Spec §11.1) 와의 이름 충돌 해소를 위해 LegacyRenderingPipeline 으로 임시 rename.
// Stage 6 영역에서 신규 impl 로 일괄 교체 후 폐기 예정.
import com.starpiece.docunote.presentation.rendering.LegacyRenderingPipeline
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
 * - RenderingPipeline, StrokeEngine을 생성자에서 주입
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
    private val renderingPipeline: LegacyRenderingPipeline,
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
