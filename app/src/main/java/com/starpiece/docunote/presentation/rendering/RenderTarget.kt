package com.starpiece.docunote.presentation.rendering

/**
 * 매체 종류 — RenderMediaContext.target 의 분류 enum.
 *
 * Renderer spec §3.2 / §11.5 정합.
 *
 * - [Screen]: 디바이스 스크린 (Compose Canvas) — 120Hz 목표, viewport / dirty rect 활용
 * - [Pdf]: PDF Export (Android PdfDocument API) — 벡터 그래픽 + 폰트 임베딩
 * - [Thumbnail]: Library 썸네일 (Bitmap-backed Canvas) — 저해상도, 첫 페이지만 렌더.
 *   [com.starpiece.docunote.domain.document.model.Document] invariant I-D2 상
 *   `pages` 가 비어있지 않으면 첫 페이지는 항상 PermanentPage 다. `pages` 자체가
 *   비어있을 수 있으므로(I-D1) 그 경우 투명 표면만 인코딩된다.
 */
enum class RenderTarget {
    Screen,
    Pdf,
    Thumbnail
}

/**
 * 그리기 자리에서 한 이미지 디코드가 메모리 부족이면 대체 표시를 그리는가 — 다시 그리는 화면만 그린다(다음 그리기에서
 * 다시 디코딩한다). 화면이 그리기 자리에서 디코드하는 것은 LOD 뿐이다 — 화면 원본은 그리기 밖 작업자가 디코드하고, 그
 * 메모리 부족은 렌더러에 오지 않는다(LOD 를 계속 그리고 다음 그리기가 다시 요청한다). PDF · 썸네일은 원본으로만 그리는
 * 출력물이라 대체 표시를 담은 출력을 내지 않고 그 출력을 실패로 돌린다. 그리는 것을 가르는 분기가 아니라 실패를 다루는
 * 분기다. 매체 종류마다 정한다(새 매체는 이 분기를 채워야 컴파일된다).
 */
internal val RenderTarget.drawsPlaceholderOnOutOfMemory: Boolean
    get() = when (this) {
        RenderTarget.Screen -> true
        RenderTarget.Pdf, RenderTarget.Thumbnail -> false
    }
