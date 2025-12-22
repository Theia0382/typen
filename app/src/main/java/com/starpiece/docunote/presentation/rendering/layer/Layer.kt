package com.starpiece.docunote.presentation.rendering.layer

import android.graphics.Canvas
import android.graphics.Rect
import com.starpiece.docunote.domain.layout.TransformState

/**
 * 렌더링 레이어 인터페이스
 *
 * 책임:
 * - 특정 타입의 콘텐츠 렌더링 (텍스트, 손글씨, 도형 등)
 * - 레이어 무효화 관리
 * - 가시성 제어
 *
 * Phase 2: TextLayer, HandwritingLayer
 * Phase 3+: ShapeLayer, ImageLayer, FormulaLayer
 *
 * v1.1 Update (DOCUNOTE-101 Stage 6):
 * - Added TransformState parameter to render() for zoom/pan support
 * - Canvas transformation (scale, translate) applied based on TransformState
 *
 * Clean Architecture 원칙:
 * - SRP (Single Responsibility): 각 레이어는 한 가지 콘텐츠 타입만 렌더링
 * - OCP (Open/Closed): 새 레이어 추가 시 기존 코드 수정 최소화
 * - DIP (Dependency Inversion): LayerManager는 Layer 인터페이스에만 의존
 */
interface Layer {
    /**
     * 레이어 ID (고유 식별자)
     */
    val id: String

    /**
     * Z-Order (렌더링 순서)
     *
     * 낮은 값이 먼저 렌더링됩니다.
     * - 0: 배경 레이어
     * - 100: 텍스트 레이어
     * - 200: 손글씨 레이어
     * - 300: 도형 레이어 (Phase 3+)
     * - 400: 이미지 레이어 (Phase 3+)
     * - 500: 수식 레이어 (Phase 3+)
     * - 1000: 커서 레이어 (최상위, Phase 2+)
     */
    val zOrder: Int

    /**
     * 레이어 가시성
     *
     * false면 렌더링하지 않습니다.
     * UI에서 레이어 토글 시 사용합니다.
     */
    var isVisible: Boolean

    /**
     * 레이어 렌더링 (with Transform support)
     *
     * v1.1 Update (DOCUNOTE-101 Stage 6):
     * - Added TransformState parameter for zoom/pan support
     * - Default implementation delegates to legacy render() for backward compatibility
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     * @param transformState Transform state for zoom/pan (default: IDENTITY)
     *
     * 책임:
     * - viewport 내 콘텐츠만 렌더링 (최적화)
     * - Canvas Transform 적용 (scale, translate based on transformState)
     * - Canvas 상태 보존 (save/restore는 CompositeRenderer가 담당)
     * - 에러 처리 (예외 발생 시 로그만 남기고 계속 진행)
     *
     * Transform 적용 순서:
     * 1. canvas.save()
     * 2. canvas.scale(transformState.scale, transformState.scale)
     * 3. canvas.translate(-transformState.offsetX, -transformState.offsetY)
     * 4. 콘텐츠 렌더링 (Content 좌표계)
     * 5. canvas.restore()
     */
    fun render(
        canvas: Canvas,
        viewport: Rect,
        dpi: Float,
        transformState: TransformState = TransformState.IDENTITY
    ) {
        // Default implementation: delegate to legacy render() for backward compatibility
        render(canvas, viewport, dpi)
    }

    /**
     * 레이어 렌더링 (Legacy - without Transform)
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     *
     * 책임:
     * - viewport 내 콘텐츠만 렌더링 (최적화)
     * - Canvas 상태 보존 (save/restore는 CompositeRenderer가 담당)
     * - 에러 처리 (예외 발생 시 로그만 남기고 계속 진행)
     *
     * @deprecated Use render(canvas, viewport, dpi, transformState) instead
     */
    fun render(canvas: Canvas, viewport: Rect, dpi: Float)

    /**
     * 레이어 무효화
     *
     * 레이어의 콘텐츠가 변경되었음을 표시합니다.
     * 다음 렌더링 시 재렌더링됩니다.
     *
     * 책임:
     * - Dirty 플래그 설정
     * - 캐시 무효화 (있는 경우)
     */
    fun invalidate()

    /**
     * 레이어 정리
     *
     * 레이어 제거 시 호출됩니다.
     * 리소스 정리가 필요한 경우 오버라이드합니다.
     */
    fun cleanup() {
        // 기본 구현: 아무것도 하지 않음
    }
}
