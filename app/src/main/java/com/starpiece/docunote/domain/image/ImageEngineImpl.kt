package com.starpiece.docunote.domain.image

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * [ImageEngine] 의 표준 구현 — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 3).
 *
 * # 책임 (builder-only)
 *
 * referenceKey + MIME + 픽셀 크기 + DPI 입력으로부터 immutable [ImageElement] (PageElement
 * sealed 자식 3/3) 를 산출합니다. Document mutation 책임은 보유하지 않습니다 (v1 의
 * `Paragraph.addElement` 직접 호출 / `parentParagraph` 양방향 참조 설정 패턴 폐기) —
 * Page.overlays 추가는 호출자 (ImageViewModel) 가
 * [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 dispatch 합니다.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 3 — Tier B-2)
 *
 * - v1 `imageData: String` (Base64 inline) → v2 [ImageElement.referenceKey] (`.dnote` media/
 *   파트 entry key) 정합.
 * - v1 `originalWidth` / `originalHeight` 필드 폐기 → 본 builder 가 픽셀 크기 + DPI 를
 *   받아 EMU 변환된 bounds 만 산출 (실 이미지 크기는 referenceKey 가 가리키는 media 파트
 *   디코딩 단계에서 결정).
 * - v1 `Document` / `Paragraph` 인자 의존 폐기 (Page.overlays 추가는 호출자 dispatch).
 * - v1 `applyTransform` / `getImage` / `findImageAt` / `deleteImage` / `getImagesInParagraph`
 *   메서드 폐기 — 모든 조회 / 변경은 호출자 (ViewModel) 가 [com.starpiece.docunote.domain.document.model.Document]
 *   / [com.starpiece.docunote.domain.document.model.Page] immutable copy-on-write 로 직접
 *   수행 (HandwritingViewModel.eraseStrokeElementsAt 패턴 정합).
 */
class ImageEngineImpl : ImageEngine {

    override fun buildImage(
        referenceKey: String,
        mimeType: String,
        widthPixels: Int,
        heightPixels: Int,
        dpi: Float,
        zOrder: Int
    ): ImageElement {
        require(widthPixels >= 1) { "widthPixels must be >= 1 (got $widthPixels)" }
        require(heightPixels >= 1) { "heightPixels must be >= 1 (got $heightPixels)" }
        require(dpi > 0f) { "dpi must be > 0 (got $dpi)" }

        // EMU 변환: pixel / dpi * EMU_PER_INCH (CoordinateSystem.EMU_PER_INCH SSoT — DOCUNOTE-146 Stage 7).
        // RectEMU(Long) cascade — Int → Long 격상 (DOCUNOTE-163 Phase 1 Stage 1 정합).
        val emuPerInch = CoordinateSystem.EMU_PER_INCH.toDouble()
        val widthEMU = (widthPixels.toDouble() / dpi.toDouble() * emuPerInch).toLong().coerceAtLeast(1L)
        val heightEMU = (heightPixels.toDouble() / dpi.toDouble() * emuPerInch).toLong().coerceAtLeast(1L)

        val bounds = RectEMU(
            left = 0L,
            top = 0L,
            right = widthEMU,
            bottom = heightEMU
        )

        return ImageElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = zOrder,
            referenceKey = referenceKey,
            mimeType = mimeType
        )
    }
}
