package com.starpiece.docunote.presentation.rendering

/**
 * 매체 종류 — RenderMediaContext.target 의 분류 enum.
 *
 * Renderer spec v0.11 §3.2 / §11.5 정합.
 *
 * - [Screen]: 디바이스 스크린 (Compose Canvas) — 120Hz 목표, viewport / dirty rect 활용
 * - [Pdf]: PDF Export (Android PdfDocument API) — 벡터 그래픽 + 폰트 임베딩
 * - [Thumbnail]: Library 썸네일 (Bitmap-backed Canvas) — 저해상도, 첫 페이지만 렌더.
 *   [com.starpiece.docunote.domain.document.model.Document] invariant I-D2 상
 *   `pages` 가 비어있지 않으면 첫 페이지는 항상 PermanentPage 다. `pages` 자체가
 *   비어있을 수 있으므로(I-D1) 그 경우 흰 표면만 인코딩된다.
 */
enum class RenderTarget {
    Screen,
    Pdf,
    Thumbnail
}
