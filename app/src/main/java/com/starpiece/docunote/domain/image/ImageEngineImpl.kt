package com.starpiece.docunote.domain.image

import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.StackingTier
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * [ImageEngine] 의 표준 구현 — Page-First Domain Model.
 *
 * # 책임 (builder-only)
 *
 * 원본 키 · LOD + MIME + 삽입 사각형 입력으로부터 immutable [ImageElement] (PageElement
 * sealed 자식 3/3) 를 산출합니다. Document mutation 책임은 보유하지 않습니다 —
 * Page.overlays 추가는 호출자 (ImageViewModel) 가
 * [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 dispatch 합니다.
 *
 * # 도메인 모델
 *
 * - 이미지 원본 바이트는 본문 저장소가 [ImageElement.body] 키로 쥔다 (wire 에는 `.dnote` media/ 파트 entry key 만
 *   실린다).
 * - 본 builder 는 받은 삽입 사각형을 bounds 로 쓸 뿐 크기 환산·위치 산출을 하지 않는다 — 원본 크기
 *   환산과 삽입 위치는 [ImagePlacement] 가 정한다 (실 이미지 픽셀은 원본 바이트 디코딩 단계에서 결정).
 * - Page.overlays 추가는 호출자 dispatch 책임이다 (Document / Paragraph 인자 의존 없음).
 * - 모든 조회 / 변경은 호출자 (ViewModel) 가 [com.starpiece.docunote.domain.document.model.Document]
 *   / [com.starpiece.docunote.domain.document.model.Page] immutable copy-on-write 로 직접
 *   수행한다 (HandwritingViewModel.eraseStrokeElementsAt 패턴 정합).
 */
class ImageEngineImpl : ImageEngine {

    override fun buildImage(
        body: MediaBodyKey,
        lod: ImageLod,
        mimeType: String,
        bounds: RectEMU
    ): ImageElement {
        require(bounds.width >= 1L) { "bounds width must be >= 1 EMU (got $bounds)" }
        require(bounds.height >= 1L) { "bounds height must be >= 1 EMU (got $bounds)" }

        return ImageElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = StackingTier.GRAPHICS.zOrder,
            body = body,
            mimeType = mimeType,
            lod = lod
        )
    }
}
