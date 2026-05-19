package com.starpiece.docunote.presentation.rendering

/**
 * 매체 종류 — RenderMediaContext.target 의 분류 enum.
 *
 * Renderer spec v0.1 §3.2 / §11.5 정합.
 *
 * - [Screen]: 디바이스 스크린 (Compose Canvas) — 120Hz 목표, viewport / dirty rect 활용
 * - [Pdf]: PDF Export (Android PdfDocument API) — 벡터 그래픽 + 폰트 임베딩
 * - [Thumbnail]: Library 썸네일 (Bitmap-backed Canvas) — 저해상도, 첫 PermanentPage
 */
enum class RenderTarget {
    Screen,
    Pdf,
    Thumbnail
}
