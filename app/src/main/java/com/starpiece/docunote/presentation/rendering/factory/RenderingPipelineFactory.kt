package com.starpiece.docunote.presentation.rendering.factory

import com.starpiece.docunote.presentation.rendering.RenderingPipeline

/**
 * RenderingPipeline 생성 Factory 인터페이스
 *
 * 책임:
 * - RenderingPipeline 인스턴스 생성
 * - 렌더링 컴포넌트 의존성 관리
 * - ViewportManager 단일 인스턴스 보장
 * - RenderCache 단일 인스턴스 보장
 *
 * Phase 2: 기본 구현 (EditorViewModel 의존)
 * Phase 3+: DI 프레임워크 통합 (Hilt/Koin)
 *
 * 사용 예:
 * ```kotlin
 * val factory = RenderingPipelineFactoryImpl(context, viewModel)
 * val pipeline = factory.create()
 * mainEditorView.renderingPipeline = pipeline
 * ```
 *
 * 설계 원칙:
 * - DI 컨테이너 패턴: Factory가 모든 의존성의 Single Source of Truth
 * - 생성자 주입: 모든 의존성을 생성자를 통해 명시적으로 주입
 * - 생명주기 관리: Factory가 공유 객체의 생명주기 관리 (create → cleanup)
 *
 * @see RenderingPipelineFactoryImpl
 * @see RenderingPipeline
 */
interface RenderingPipelineFactory {
    /**
     * RenderingPipeline 생성
     *
     * 다음 컴포넌트를 생성하고 조합:
     * - ViewportManager (단일 인스턴스)
     * - RenderCache (단일 인스턴스)
     * - LayerManager
     * - TextLayer
     * - HandwritingLayer
     * - CompositeRenderer
     * - RenderingPipeline
     *
     * 생성 순서:
     * 1. 공유 객체 생성 (ViewportManager, RenderCache)
     * 2. LayerManager 생성 및 Layer 추가
     * 3. CompositeRenderer 생성
     * 4. RenderingPipeline 생성 및 조립
     *
     * @return 완전히 초기화된 RenderingPipeline
     * @throws IllegalStateException PositionCalculator가 초기화되지 않은 경우
     */
    fun create(): RenderingPipeline

    /**
     * Factory 리소스 정리
     *
     * onCreate()에서 생성한 리소스를 정리합니다.
     * EditorActivity.onDestroy()에서 호출됩니다.
     *
     * 정리 대상:
     * - ViewportManager 리셋 및 참조 해제
     * - RenderCache 리셋 및 참조 해제
     *
     * 용도:
     * - Activity onDestroy
     * - 문서 닫기 시
     * - RenderingPipeline 재생성 전
     */
    fun cleanup()
}
