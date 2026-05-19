package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.RenderMediaContext

/**
 * [ImageRenderer] 의 표준 구현 (DOCUNOTE-157 Stage 5).
 *
 * # 책임 (Renderer spec v0.1 §5.4 / §11.3)
 *
 * Page-First Domain Model v2 의 [ImageElement] 를 page-local 좌표계 안에서 단일 책임으로
 * 렌더링한다. 본 클래스는 Stage 5 시그니처 정정 영역에서 추가된 신규 interface 진입점이며,
 * module-internal 알고리즘 (Bitmap 캐시 / placeholder fallback / transform 적용) 은 기존
 * `presentation.image.rendering.ImageRenderer` 클래스 (UDQ-6 = C 정합으로 보존) 의
 * [renderImageElement] 에 위임한다.
 *
 * # UDQ-6 = C 정합 — module-internal 알고리즘 위임
 *
 * Bitmap 디코딩 / [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache] LRU
 * 캐시 / [com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper]
 * transform 적용 / placeholder fallback 알고리즘은 module-internal
 * [com.starpiece.docunote.presentation.image.rendering.ImageRenderer] 의 캡슐화를 그대로
 * 보존한다. 본 클래스는 신규 interface contract ([render]) 를 만족시키기 위한 thin
 * adapter 역할이다.
 *
 * # 명명 충돌 회피 (UDQ-7 = A 정합)
 *
 * 동일 패키지에 이미 존재하는 module-internal 클래스
 * `com.starpiece.docunote.presentation.image.rendering.ImageRenderer` 와의 이름 충돌을
 * 회피하기 위해 본 클래스는 `ImageRendererImpl` 명명을 사용한다 (interface 는
 * `com.starpiece.docunote.presentation.rendering.ImageRenderer`).
 *
 * # referenceKey 기반 lookup 정책 (Stage 5 영역 외)
 *
 * v2 [ImageElement] 는 `referenceKey: String` (`.dnote` media/ 파트 entry key) + `mimeType`
 * 만 보유하며 `imageData` (Base64 inline) 필드는 폐기되었다. module-internal
 * [com.starpiece.docunote.presentation.image.rendering.ImageRenderer] 가 v1 `imageData` 기반
 * 알고리즘을 잔존 보유한 영역은 본 Stage 5 의 시그니처 정정 영역 외이며, Stage 6 (Legacy
 * 폐기) 또는 후속 이슈에서 referenceKey 기반 lookup 으로 마이그레이션된다.
 *
 * # mediaContext 흡수 정책 (Stage 5 영역)
 *
 * 본 Stage 5 의 시그니처 정정 영역에서 [RenderMediaContext.dpi] 의 정합 처리는 module-
 * internal [com.starpiece.docunote.presentation.image.rendering.ImageRenderer] 의 dpi
 * 생성자 주입에 의존한다 — 매체 별 DPI 가 정확히 주입되도록 Stage 7 (DI wiring) 에서
 * 보장한다 (current dpi 와 mediaContext.dpi 가 일치하는 가정).
 *
 * # 도메인 명명 — `ImageRendererImpl`
 *
 * 약식 식별자 (`IR`, `Renderer`) 사용 금지. Renderer spec v0.1 §11.3 의 도메인 명명 강제.
 *
 * @property delegate module-internal Canvas 기반 이미지 렌더러 (UDQ-6 = C 캡슐화 보존).
 *
 * @see ImageRenderer
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRenderer
 * @see RenderMediaContext
 */
class ImageRendererImpl(
    private val delegate: com.starpiece.docunote.presentation.image.rendering.ImageRenderer
) : ImageRenderer {

    override fun render(
        canvas: Canvas,
        element: ImageElement,
        mediaContext: RenderMediaContext
    ) {
        // module-internal 알고리즘 (Bitmap 캐시 + placeholder + transform helper) 위임 —
        // UDQ-6 = C 정합 (interface method 만 본 이슈 영역, module 알고리즘 보존).
        delegate.renderImageElement(canvas, element)
    }
}
