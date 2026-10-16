package com.starpiece.docunote.domain.image

import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 이미지 빌더 엔진 인터페이스 — Page-First Domain Model.
 *
 * # 책임 (builder-only)
 *
 * 이미지 원본 키 · LOD + MIME + 삽입 사각형(위치·크기) 입력으로부터 immutable [ImageElement]
 * (PageElement sealed 자식 3/3) 를 산출합니다. 본 엔진은 *builder 책임만* 수행하며 —
 * Document mutation (Page.overlays 추가) 은 호출자 ([com.starpiece.docunote.application.viewmodel.ImageViewModel])
 * 가 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 dispatch 합니다.
 *
 * # 도메인 모델
 *
 * - 이미지 원본 바이트는 본문 저장소가 [ImageElement.body] 키로 쥔다 — element 는 키와 [ImageElement.lod] 만
 *   가진다. wire 에는 참조 키(`.dnote` media/ 파트 entry key)만 실린다 (.dnote 형식 Spec §6.6.4).
 * - [ImageElement] 는 page-local EMU bounds 만 보유한다 (실 이미지 크기는 원본 바이트를 디코딩하는 단계에서
 *   결정).
 * - Document mutation 은 [com.starpiece.docunote.domain.editor.EditorEngine] 의 4-step
 *   atomic transaction 으로 통합한다 (본 엔진은 element 산출만 담당).
 * - Page.overlays 추가는 호출자 dispatch 책임이다 (Document / Paragraph 인자 의존 없음).
 *
 * # 사용 예
 *
 * ```kotlin
 * // SAF 로딩 뒤 원본 키를 발급해 원본을 본문 저장소에 고정하고 LOD 를 만든 시점. 삽입 사각형은 배치 산식이 정한다.
 * val bounds: RectEMU = ImagePlacement.place(natural, center, page, contentArea)
 * val element: ImageElement = engine.buildImage(
 *     body = key,
 *     lod = lod,
 *     mimeType = accepted.format.mimeType, // ImageIntake 가 받아들인 형식 — MediaFormat 셋 중 하나
 *     bounds = bounds
 * )
 * editorViewModel.dispatch(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(pageId), element))
 * ```
 *
 * @see ImageElement
 * @see com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay
 * @see ImageEngineImpl
 */
interface ImageEngine {
    /**
     * 이미지 빌드 — 원본 키 · LOD + MIME + 삽입 사각형으로부터 immutable [ImageElement] 산출.
     *
     * # bounds
     *
     * [bounds] 를 그대로 element 의 bounds 로 쓴다. 이 빌더는 크기 환산·위치 산출을 하지 않는다 —
     * 원본 크기 환산과 삽입 위치는 [ImagePlacement] 가 정한다.
     *
     * # invariant 보장
     *
     * - **I-PE1**: `bounds.width > 0 && bounds.height > 0` — 입력 검증으로 보장한다. 폭이나 높이가
     *   1 EMU 미만이면 builder 가 throw.
     *
     * zOrder 는 도형·이미지 겹침 층 값(`StackingTier.GRAPHICS.zOrder`)으로 고정 배정됩니다 —
     * 호출자가 명시할 수 없습니다(겹침 층을 깨는 인자이기 때문).
     *
     * @param body 원본 키 — `raw` 가 `.dnote` 안 media/ 파트 entry key(예: `media/img-{uuid}.png`). 원본은 본문 저장소에
     *   고정돼 있어야 한다.
     * @param lod 원본에서 만든 LOD.
     * @param mimeType MIME 타입 — 새로 넣는 이미지는
     *   [com.starpiece.docunote.domain.document.format.MediaFormat.mimeType] 셋(`"image/png"`, `"image/jpeg"`,
     *   `"image/webp"`) 중 하나다.
     * @param bounds 삽입 사각형 (page-local EMU, 폭·높이 1 이상).
     * @return 새 ElementId 가 발급된 immutable [ImageElement].
     * @throws IllegalArgumentException [bounds] 의 폭이나 높이가 1 EMU 미만인 경우.
     */
    fun buildImage(
        body: MediaBodyKey,
        lod: ImageLod,
        mimeType: String,
        bounds: RectEMU
    ): ImageElement
}
