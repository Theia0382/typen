package com.starpiece.docunote.domain.common.tracing

/**
 * 프레임 측정이 횟수 · 시간을 재는 trace 구간 이름.
 *
 * 앱의 구간 호출(application · presentation)과 프레임 측정 모듈(`benchmark/`, `TraceSections` — 독립 사본)이 같은
 * 문자열을 쓴다. 측정 결과의 보고 도구(`tools/frame_report.py`)는 시나리오마다 이 구간들의 횟수로 측정이 의도한 경로를
 * 구동했는지를 가린다 — 이름을 바꾸면 세 곳을 함께 바꾼다. 구간은 tracing 이 꺼져 있으면 활성 여부 검사만 한다.
 *
 * 재구성 구간(`COMPOSE_*`)은 기록용이다 — 재구성 스코프 본문 맨 앞의 빈 구간이라 그 본문이 실행된 횟수를 세고, 보고 도구는
 * 횟수만 적을 뿐 시나리오 유효성 판정에 쓰지 않는다.
 *
 * domain 에 두는 이유: 호출자가 application(`EditorViewModel`)과 presentation 두 레이어이고, 상수뿐이라 Android
 * 의존이 없다. 구간 호출 자체는 domain 밖에서만 한다.
 */
object TraceSectionNames {
    /**
     * 편집 화면 콘텐츠 Canvas 의 가시 페이지 본문 그리기(그 Canvas 의 `RenderingPipeline.renderViewport` 호출). 같은 렌더
     * 진입을 쓰는 썸네일 생성 · 스포이드 색 캡처는 세지 않는다.
     */
    const val RENDER_VIEWPORT = "Docunote:renderViewport"

    /** 편집 화면의 가시 페이지 목록 재산출(문서 · 변환 · viewport 크기 · dpi · 축이 바뀐 뒤 목록을 다시 산출할 때만). */
    const val PAGE_VIEWPORTS = "Docunote:pageViewports"

    /** 진행 중 손글씨 획의 미리보기 그리기(획이 있을 때만 — 지우개 커서만 그릴 때는 세지 않는다). */
    const val INK_PREVIEW = "Docunote:inkPreview"

    /** 편집 명령 실행(`EditorEngine.execute` — 텍스트 재배치 · 레이아웃 갱신 포함). */
    const val DISPATCH = "Docunote:dispatch"

    /** 편집 화면 루트 Composable(`EditorScreen`) 본문의 실행 — 루트 재구성 스코프가 구성될 때마다(첫 구성 포함) 한 번. */
    const val COMPOSE_EDITOR_SCREEN = "Docunote:composeEditorScreen"

    /** 편집 화면 본문 Composable(`EditorScreenBody`)의 실행 — 콘텐츠 캔버스 · 툴바를 담는 재구성 스코프. */
    const val COMPOSE_EDITOR_SCREEN_CONTENT = "Docunote:composeEditorScreenContent"

    /** 콘텐츠 캔버스 Composable(`EditorCanvas`) 본문의 실행. */
    const val COMPOSE_EDITOR_CANVAS = "Docunote:composeEditorCanvas"

    /** 콘텐츠 캔버스 안 콘텐츠 레이어 Composable(`EditorContentLayers` — 변환 layer 와 그 안의 시각 레이어) 본문의 실행. */
    const val COMPOSE_EDITOR_CONTENT_LAYERS = "Docunote:composeEditorContentLayers"
}
