package com.starpiece.docunote.macrobenchmark

/**
 * 앱 trace 구간 이름 — 앱 `TraceSectionNames`(domain/common/tracing)의 독립 사본이다.
 *
 * 측정은 모든 구간의 횟수 · 시간을 잰다. 시나리오가 의도한 경로를 구동했는지(유효성)는 보고 도구
 * `tools/frame_report.py` 의 시나리오별 필수 · 금지 구간 표가 판정한다. 앱 쪽 이름이 바뀌어 이 사본과 어긋나면 그 구간의
 * 횟수가 0 이 된다 — 어느 시나리오의 필수 구간인 이름이면 보고 도구가 "무효"로 드러내고, 필수 구간으로 쓰이지 않는 이름은
 * 0 으로 기록될 뿐이다.
 *
 * [RECOMPOSER_RECOMPOSE] · [COMPOSITION_RECOMPOSE] 는 앱 사본이 아니라 Compose 런타임 1.7.3 이 찍는 구간이다 — 앞의 것은
 * 프레임마다 그 프레임의 재구성 처리 전체를 감싸고(frame clock 대기자만 있어도 생긴다), 뒤의 것은 composition 하나를
 * 구성 · 재구성할 때마다(새 composition 의 첫 구성, 파생 상태 값만 다시 셈해 스코프를 다시 실행하지 않는 처리 포함) 하나다.
 */
internal object TraceSections {
    const val RENDER_VIEWPORT = "Docunote:renderViewport"
    const val PAGE_VIEWPORTS = "Docunote:pageViewports"
    const val INK_PREVIEW = "Docunote:inkPreview"
    const val DISPATCH = "Docunote:dispatch"
    const val COMPOSE_EDITOR_SCREEN = "Docunote:composeEditorScreen"
    const val COMPOSE_EDITOR_SCREEN_CONTENT = "Docunote:composeEditorScreenContent"
    const val COMPOSE_EDITOR_CANVAS = "Docunote:composeEditorCanvas"
    const val COMPOSE_EDITOR_CONTENT_LAYERS = "Docunote:composeEditorContentLayers"
    const val RECOMPOSER_RECOMPOSE = "Recomposer:recompose"
    const val COMPOSITION_RECOMPOSE = "Compose:recompose"
    val ALL = listOf(
        RENDER_VIEWPORT, PAGE_VIEWPORTS, INK_PREVIEW, DISPATCH,
        COMPOSE_EDITOR_SCREEN, COMPOSE_EDITOR_SCREEN_CONTENT, COMPOSE_EDITOR_CANVAS, COMPOSE_EDITOR_CONTENT_LAYERS,
        RECOMPOSER_RECOMPOSE, COMPOSITION_RECOMPOSE
    )
}
