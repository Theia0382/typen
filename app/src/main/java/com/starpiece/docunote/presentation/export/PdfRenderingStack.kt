package com.starpiece.docunote.presentation.export

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.RenderingPipeline

/**
 * PDF Export 에 필요한 격리된 렌더링 컴포넌트 묶음.
 *
 * [PdfRenderingStackFactory.create] 가 반환하는 일회용 그래프입니다.
 * 호출 흐름이 끝나면 GC 가 회수하므로 별도 dispose 불필요.
 *
 * # [RenderingPipeline] interface
 *
 * `pipeline` 필드 타입은 [RenderingPipeline] interface 입니다. 호출자 ([PdfExporterImpl]) 는 진입점
 * (`renderPage` / `renderDocument` / `renderViewport` / `invalidateAllCaches`) 만 사용합니다.
 *
 * # 격리 보장
 *
 * - 매 PDF Export 호출마다 [PdfRenderingStackFactory.create] 가 새 인스턴스 그래프를
 *   생성합니다. Editor 의 활성 [RenderingPipeline] / [PositionCalculator] /
 *   [LayoutEngine] 인스턴스는 절대 재사용하지 않습니다.
 * - viewport / screenSize / scale 상태가 격리되어 동시성 / 멱등성을 보장합니다
 *  .
 *
 * # [document] — 유일한 렌더 대상
 *
 * 본 스택으로 렌더할 문서는 이 [document] 뿐입니다. [PdfRenderingStackFactory.create] 인자로
 * 넘긴 원본은 이 엔진의 격자로 재-layout 되기 전의 문서이며, 그 안의
 * [com.starpiece.docunote.domain.document.model.EphemeralPage.flowRange] 는 다른 측정
 * 스택(다른 DPI·다른 세션)의 산출일 수 있습니다 — 렌더에 쓰면 교차 엔진 경계 불일치가
 * 재발합니다.
 *
 * # 사용 예
 *
 * ```kotlin
 * val factory = PdfRenderingStackFactory(fontResolver, byteSourceResolver)
 * val stack = factory.create(document)
 * // 진입점 — RenderMediaContext 로 매체 차이 표현. 렌더 대상은 항상 stack.document.
 * stack.pipeline.renderDocument(stack.document, mediaContext, onPageBegin, onPageEnd)
 * ```
 *
 * @property pipeline 격리된 [RenderingPipeline] 인스턴스
 * @property layoutEngine 격리된 [LayoutEngine] 인스턴스 ([RenderingPipeline] 과 의존성 공유)
 * @property positionCalculator 격리된 [PositionCalculator] 인스턴스 (`getDPI() ==`
 *   [PdfRenderingStackFactory.PDF_DPI]) — [document] 와 동일 인스턴스를 hold
 * @property document [create] 인자를 [layoutEngine]`.layoutDocument` 로 재-layout 한 산출
 *   — 이 스택의 유일한 렌더 대상
 *
 * @see PdfRenderingStackFactory
 * @see com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStack
 */
data class PdfRenderingStack(
    val pipeline: RenderingPipeline,
    val layoutEngine: LayoutEngine,
    val positionCalculator: PositionCalculator,
    val document: Document,
)
