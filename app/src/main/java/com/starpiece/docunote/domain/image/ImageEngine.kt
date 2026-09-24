package com.starpiece.docunote.domain.image

import com.starpiece.docunote.domain.document.model.ImageElement

/**
 * 이미지 빌더 엔진 인터페이스 — Page-First Domain Model.
 *
 * # 책임 (builder-only)
 *
 * 이미지 referenceKey + MIME + 픽셀 크기 + DPI 입력으로부터 immutable [ImageElement]
 * (PageElement sealed 자식 3/3) 를 산출합니다. 본 엔진은 *builder 책임만* 수행하며 —
 * Document mutation (Page.overlays 추가) 은 호출자 ([com.starpiece.docunote.application.viewmodel.ImageViewModel])
 * 가 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 dispatch 합니다.
 *
 * # 도메인 모델
 *
 * - 이미지 바이너리는 [ImageElement.referenceKey]
 *   (`.dnote` media/ 파트 entry key) 로 단일화한다 (.dnote 형식 Spec §6.6.4).
 * - [ImageElement] 는 page-local EMU bounds 만 보유한다 (실 이미지 크기는 referenceKey 가
 *   가리키는 media 파트 디코딩 단계에서 결정).
 * - Document mutation 은 [com.starpiece.docunote.domain.editor.EditorEngine] 의 4-step
 *   atomic transaction 으로 통합한다 (본 엔진은 element 산출만 담당).
 * - Page.overlays 추가는 호출자 dispatch 책임이다 (Document / Paragraph 인자 의존 없음).
 *
 * # 사용 예
 *
 * ```kotlin
 * // SAF 로딩 + media/ 파트 저장 후 referenceKey 발급된 시점
 * val element: ImageElement = engine.buildImage(
 *     referenceKey = "media/img-${UUID.randomUUID()}.png",
 *     mimeType = "image/png",
 *     widthPixels = 800,
 *     heightPixels = 600,
 *     dpi = 320f
 * )
 * editorViewModel.dispatch(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.CaretDisplayPage, element))
 * ```
 *
 * @see ImageElement
 * @see com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay
 * @see ImageEngineImpl
 */
interface ImageEngine {
    /**
     * 이미지 빌드 — referenceKey + MIME + 픽셀 크기 + DPI 로부터 immutable [ImageElement]
     * 산출.
     *
     * # bounds 산출
     *
     * `widthEMU = widthPixels / dpi * EMU_PER_INCH` 공식으로 EMU 변환 (
     * [com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_INCH] SSoT). bounds 는
     * `(left=0, top=0, right=widthEMU, bottom=heightEMU)` 으로 초기화되며, 호출자가 필요
     * 시 [ImageElement.translatedY] 또는 새 [ImageElement] 인스턴스 생성 (immutable copy)
     * 으로 위치를 조정할 수 있습니다.
     *
     * # invariant 보장
     *
     * - **I-PE1**: `bounds.width > 0 && bounds.height > 0` — `widthPixels >= 1 &&
     *   heightPixels >= 1 && dpi > 0` 일 때 자동 보장. 0 이하 input 은 builder 가 throw.
     *
     * zOrder 는 도형·이미지 겹침 층 값(`StackingTier.GRAPHICS.zOrder`)으로 고정 배정됩니다 —
     * 호출자가 명시할 수 없습니다(겹침 층을 깨는 인자이기 때문).
     *
     * @param referenceKey `.dnote` 안 media/ 파트 entry key (예: `media/img-{uuid}.png`).
     * @param mimeType MIME 타입 (`"image/png"`, `"image/jpeg"`, `"image/webp"`).
     * @param widthPixels 이미지 픽셀 너비 (1 이상).
     * @param heightPixels 이미지 픽셀 높이 (1 이상).
     * @param dpi 화면 DPI (EMU 변환용, > 0).
     * @return 새 ElementId 가 발급된 immutable [ImageElement].
     * @throws IllegalArgumentException widthPixels / heightPixels / dpi 가 유효하지 않은 경우.
     */
    fun buildImage(
        referenceKey: String,
        mimeType: String,
        widthPixels: Int,
        heightPixels: Int,
        dpi: Float
    ): ImageElement
}
