package com.starpiece.docunote.presentation.export

import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.RenderingPipeline

/**
 * PDF Export 에 필요한 격리된 렌더링 컴포넌트 묶음 (DOCUNOTE-99 Stage 2).
 *
 * [PdfRenderingStackFactory.create] 가 반환하는 일회용 그래프입니다.
 * 호출 흐름이 끝나면 GC 가 회수하므로 별도 dispose 불필요.
 *
 * # 격리 보장
 *
 * - 매 PDF Export 호출마다 [PdfRenderingStackFactory.create] 가 새 인스턴스 그래프를
 *   생성합니다. Editor 의 활성 [RenderingPipeline] / [PositionCalculator] /
 *   [LayoutEngine] 인스턴스는 절대 재사용하지 않습니다.
 * - viewport / screenSize / scale 상태가 격리되어 동시성 / 멱등성을 보장합니다
 *   (DOCUNOTE-135 §1.2 패턴 준용).
 *
 * # 사용 예
 *
 * ```kotlin
 * val factory = PdfRenderingStackFactory(context, logger, fontResolver)
 * val stack = factory.create(document, pageWidthPt = 595, pageHeightPt = 842)
 * stack.layoutEngine.calculateLayout(document)
 * val pages = stack.layoutEngine.getPages()
 * pages.forEach { pageInfo ->
 *     // PDF 페이지 렌더링
 *     stack.pipeline.renderDocumentOnly(canvas, document, stack.layoutEngine::getParagraphBounds)
 * }
 * ```
 *
 * @property pipeline 격리된 [RenderingPipeline] 인스턴스
 * @property layoutEngine 격리된 [LayoutEngine] 인스턴스 ([RenderingPipeline] 과 동일 인스턴스 공유)
 * @property positionCalculator 격리된 [PositionCalculator] 인스턴스 (screenSize 설정 완료)
 *
 * @see PdfRenderingStackFactory
 * @see com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStack
 */
data class PdfRenderingStack(
    val pipeline: RenderingPipeline,
    val layoutEngine: LayoutEngine,
    val positionCalculator: PositionCalculator,
)
