package com.starpiece.docunote.macrobenchmark

/**
 * 앱 trace 구간 이름 — 앱 `TraceSectionNames`(domain/common/tracing)의 독립 사본이다.
 *
 * 측정은 모든 구간의 횟수 · 시간을 잰다. 시나리오가 의도한 경로를 구동했는지(유효성)는 보고 도구
 * `tools/frame_report.py` 의 시나리오별 필수 · 금지 구간 표가 판정한다. 앱 쪽 이름이 바뀌어 이 사본과 어긋나면 그 구간의
 * 횟수가 0 이 된다 — 어느 시나리오의 필수 구간인 이름이면 보고 도구가 "무효"로 드러내고, 필수 구간으로 쓰이지 않는 이름은
 * 0 으로 기록될 뿐이다.
 */
internal object TraceSections {
    const val RENDER_VIEWPORT = "Docunote:renderViewport"
    const val PAGE_VIEWPORTS = "Docunote:pageViewports"
    const val INK_PREVIEW = "Docunote:inkPreview"
    const val DISPATCH = "Docunote:dispatch"
    val ALL = listOf(RENDER_VIEWPORT, PAGE_VIEWPORTS, INK_PREVIEW, DISPATCH)
}
