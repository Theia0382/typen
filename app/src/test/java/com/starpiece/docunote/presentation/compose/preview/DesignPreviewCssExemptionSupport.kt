package com.starpiece.docunote.presentation.compose.preview

/**
 * 게이트 면제(폐쇄/체크 스코프 제외)는 산문 사유만으로 성립하지 않는다 — [reason] 은 사람이 읽는
 * 근거 문면, [verify] 는 그 사유가 주장하는 사실을 커밋본 `docs/design-preview/index.html` 전문에서
 * 기계적으로 확인하는 술어다. 술어가 실패하면 면제 자체가 무효(사유가 더 이상 사실이 아니게
 * 드리프트했다는 신호)이므로, 산문 사유가 진위 검증 없이 무음으로 부패하는 경로를 막는다.
 *
 * `DesignPreviewCssTypographyPairGateTest`(축 A dialog-title/dialog-text overflow-wrap 면제
 * 2건)와 `DesignPreviewGeometryEngineTextRoleCoverageGateTest`(폐쇄 면제 13건)가 이 술어 체계를
 * 공유한다.
 */
internal data class MachineVerifiedExemption(val reason: String, val verify: (String) -> Boolean)

/** [ruleBody](CSS 규칙 중괄호 내부 텍스트)에 `line-height` 선언이 실재하는지(리터럴/var 무관). */
internal fun ruleBodyDeclaresLineHeight(ruleBody: String): Boolean =
    Regex("""line-height\s*:""").containsMatchIn(ruleBody)

/**
 * [ruleBody](CSS 규칙 중괄호 내부 텍스트)의 `font-size` 가 typescale `var(...)` 를 소비하지 않는
 * px 리터럴인지 — 아이콘/뷰어 메타 글리프 박스(`canvas`/`icon-btn`/`swatch`/`fab`/`badge`) 면제
 * 사유의 사실 주장 그 자체를 기계 확인한다.
 */
internal fun ruleBodyHasLiteralPxFontSize(ruleBody: String): Boolean =
    Regex("""font-size:\s*[0-9.]+px""").containsMatchIn(ruleBody) &&
        !ruleBody.contains("var(--md-sys-typescale")

/**
 * [html] 의 GEO(`geometry-engine` 스크립트 블록) 안에 LIBRARY/OVERLAYS 섹션의 `mode:"static"`
 * 리터럴이 밀도 5종 × 변형 2종(LIBRARY/OVERLAYS) = 10건 실재하는지 — `sectionFor` 가 이 두
 * 변형에서만 emit 하는 고정 리터럴이라, 정확 10건은 "엔진이 이 두 변형을 fs 매트릭스 밖(static)
 * 으로 취급한다"는 사실을 구조적으로 확인한다(밀도/변형별 개별 식별은 리터럴 자체가 동형이라
 * 불가 — 총량으로 실재를 확인한다).
 */
internal fun geoStaticModeLiteralPresent(html: String): Boolean =
    Regex(Regex.escape("mode:\"static\"")).findAll(html).count() == 10

/**
 * [html] 안에서 `chrome-$className` class 를 보유한 요소 인스턴스 전수가 [stageGroupClass]
 * (`stage--group-library`/`stage--group-overlays`) 섹션 범위 안에만 출현하는지 확인한다. 섹션은
 * 서로 중첩되지 않는 flat `<section>...</section>` 구조다(생성기가 각 밀도×변형 스테이지를
 * 독립 `<section>` 으로 emit — 실측 확인). 인스턴스가 0건이면 vacuous 면제이므로 `false`(별도
 * vacuous 가드는 호출부가 명시적으로 겸한다).
 */
internal fun classInstancesConfinedToStageGroup(html: String, className: String, stageGroupClass: String): Boolean {
    val sections = flatSectionSpans(html)
    val instances = Regex("""class="[^"]*\bchrome-$className\b[^"]*"""").findAll(html).toList()
    if (instances.isEmpty()) return false
    return instances.all { instance ->
        val section = sections.firstOrNull { instance.range.first in it.range } ?: return@all false
        section.className.contains(stageGroupClass)
    }
}

/** [classInstancesConfinedToStageGroup] 의 `stage--group-overlays` 특수화(기존 호출부 보존). */
internal fun classInstancesConfinedToOverlaysStage(html: String, className: String): Boolean =
    classInstancesConfinedToStageGroup(html, className, "stage--group-overlays")

/**
 * [html] 안에서 `chrome-$className` 인스턴스 전수가 속한 chrome 스테이지에 대응하는 GEO 섹션의
 * `mode` 가 실제로 `"static"` 인지 [bridge] 로 직접 조회해 확인한다 — [geoStaticModeLiteralPresent]
 * 는 GEO 전문의 `mode:"static"` 리터럴 총량(10건)만 보므로 "이 class 를 담은 섹션 자신이
 * static 이다"라는 class 별 주장은 검증하지 못한다(리터럴 자체가 완전히 동형 문자열이라 위치·
 * 순번 정보를 담지 않는다). 이 술어는 chrome 스테이지 순서(밀도 5 × 변형 12 × Light/Dark 2 =
 * 120)에서 GEO 섹션(밀도 5 × 변형 12 = 60, Light/Dark 는 섹션을 공유) 로의 사상
 * `sectionIndex = stageIndex / 2`(`DesignPreviewGeometryEngineElementZipGateTest` EN-4 의
 * 동일 사상 재사용)로 각 인스턴스가 담긴 스테이지를 그 GEO 섹션에 직접 연결해 `mode` 를
 * 조회한다 — "표기 오기(비-static 스테이지가 static 으로 잘못 표기됨) → 판정 회피" 경로를
 * 총량 축이 아니라 인스턴스별 실제 귀속으로 닫는다. 인스턴스가 0건이면 vacuous 이므로 `false`.
 */
internal fun classInstancesSectionModeStatic(
    html: String,
    className: String,
    bridge: RhinoGeometryEngineBridge
): Boolean {
    val stageSpans = flatSectionSpans(html).filter { it.className.contains("stage--ds-") }
    val instances = Regex("""class="[^"]*\bchrome-$className\b[^"]*"""").findAll(html).toList()
    if (instances.isEmpty()) return false
    val sections = bridge.sections
    // 사상 전제(Light/Dark 인접 쌍 — 스테이지 = 섹션 x 2) 자체를 먼저 확인한다. 이 전제가
    // 깨지면(Light 단독 스테이지 도입 등) 인스턴스가 엉뚱한 섹션에 사상되고, 그 섹션이 우연히
    // static 이면 무음 통과가 된다.
    if (sections.isEmpty() || stageSpans.size != sections.size * 2) return false
    return instances.all { instance ->
        val stageIndex = stageSpans.indexOfFirst { instance.range.first in it.range }
        if (stageIndex < 0) return@all false
        sections.getOrNull(stageIndex / 2)?.mode == "static"
    }
}

/**
 * [classInstancesSectionModeStatic] 을 인자 [html] 하나만으로 평가하는 편의 오버로드 — 면제
 * 검증([MachineVerifiedExemption.verify], `(String) -> Boolean`)이 `withEngine` 블록을 직접
 * 열지 않고 조합할 수 있게 한다(Rhino 컨텍스트는 호출 1회당 1개 개설).
 *
 * 엔진 블록도 인자 [html] 에서 뽑는다 — 기본 인자(디스크의 커밋본)로 열면 마크업 축은 인자
 * [html], GEO 축은 커밋본이 되어 세대가 다른 두 산출물을 대조하면서도 GREEN 이 될 수 있다
 * (emit-emit 축의 성립 조건인 "동일 emit 세대"가 구조로 보장되지 않는다).
 */
internal fun classInstancesSectionModeStatic(html: String, className: String): Boolean =
    RhinoGeometryEngineBridge.withEngine(GeometryEngineBlockExtractor.extractEngineBlock(html)) { bridge ->
        classInstancesSectionModeStatic(html, className, bridge)
    }

/**
 * [html] 안에서 `chrome-$className` 단일-class(`class="chrome-$className"`, modifier 토큰 없음)
 * div 인스턴스 전수의 텍스트 콘텐츠가 모두 숫자 한 글자인지 — `chrome-thumb-page` 면제 사유
 * ("항상 단일 숫자 콘텐츠")의 사실 주장을 기계 확인한다. 인스턴스 0건이면 vacuous 이므로 `false`.
 */
internal fun classInstancesHaveSingleDigitContent(html: String, className: String): Boolean {
    val contents = Regex("""class="chrome-$className"[^>]*>([^<]*)</div>""")
        .findAll(html)
        .map { it.groupValues[1] }
        .toList()
    if (contents.isEmpty()) return false
    return contents.all { it.length == 1 && it[0].isDigit() }
}

/**
 * [html] 의 밀도-태그(`stage--ds-`) 보유 `<section>`(chrome 목업 스테이지, 토큰 갤러리 2건 제외)
 * 전수 — `chrome-badge` 면제 사유("스테이지 콘텐츠 census 밖, 스테이지 1건당 정확히 1개의 뷰어
 * 메타 오버레이") 중 후자를 [classInstanceCountEqualsDensityTaggedSectionCount] 가 기계 확인하는 기준값.
 */
internal fun densityTaggedStageSectionCount(html: String): Int =
    flatSectionSpans(html).count { it.className.contains("stage--ds-") }

/**
 * [html] 안의 `class="chrome-$className"`(단일-class, modifier 없음) 인스턴스 총수가
 * [densityTaggedStageSectionCount] 와 정확히 같은지 — 콘텐츠 항목 수(kind·item 수)와 무관하게
 * 스테이지 1건당 정확히 1개만 출현한다는 "뷰어 메타 오버레이" 지위의 구조 확인이다(census 등록
 * 요소처럼 kind 별 인스턴스 수가 변하는 콘텐츠와 대비된다).
 */
internal fun classInstanceCountEqualsDensityTaggedSectionCount(html: String, className: String): Boolean {
    val instanceCount = Regex("""class="chrome-$className"""").findAll(html).count()
    return instanceCount > 0 && instanceCount == densityTaggedStageSectionCount(html)
}

/**
 * [html] 의 chrome 목업 각 `<section class="stage ...">` 구간에서, 그 구간의 첫 최상위
 * `<div class="...">` 이 [className]("badge") 인지 — `chrome-badge` 면제 사유("실 UI 콘텐츠가
 * 아니라 뷰어 도구 오버레이")의 핵심 주장을 [classInstanceCountEqualsDensityTaggedSectionCount]
 * 처럼 개수 일치로 간접 추정하지 않고, 실제 emit 순서(`stagePair` 가 `badge()` 를 스테이지 콘텐츠
 * 보다 먼저 emit)를 직접 확인한다 — badge 가 콘텐츠 census 트리보다 앞서(밖에서) 등록된다는
 * 사실 그 자체의 구조 술어다. 스테이지가 0건이면 vacuous 이므로 `false`.
 */
internal fun badgeIsFirstStageChild(html: String, className: String): Boolean {
    // 밀도-태그(`stage--ds-`) 보유 스코프로 한정한다(densityTaggedStageSectionCount 와 동일
    // 컨벤션) — 토큰 갤러리도 `class="stage stage--light"` 로 첫 토큰이 "stage" 지만
    // `stage--ds-` 를 붙이지 않아, 첫 토큰만으로 거르면 갤러리 스테이지(첫 자식이 `<h2>`)까지
    // 우주에 섞여 badge 가 없는데도 위반으로 오탐한다.
    val stageSpans = flatSectionSpans(html).filter { it.className.contains("stage--ds-") }
    if (stageSpans.isEmpty()) return false
    val firstChildDivClass = Regex("""<div class="([^"]*)"""")
    return stageSpans.all { span ->
        val body = html.substring(span.range.first, span.range.last + 1)
        val firstDiv = firstChildDivClass.find(body) ?: return@all false
        firstDiv.groupValues[1].split(" ").firstOrNull() == "chrome-$className"
    }
}

/** 최상위 `<section class="...">...</section>` 구간 하나 — [flatSectionSpans] 가 추출한다. */
internal data class SectionSpan(val range: IntRange, val className: String)

/**
 * [html] 을 순서대로 훑어 최상위 `<section class="...">...</section>` 구간 전수를 추출한다 —
 * 섹션이 중첩되지 않는다는 전제(생성기 실측)라 여는 태그 직후 첫 `</section>` 이 항상 그 짝이다.
 * 짝이 없는 여는 태그는 산출물 구조 붕괴이므로 fail-loud. `className` 을 그대로 노출해
 * 소비자별 필터(overlays 소속 / chrome 스테이지 그룹 소속 등)를 각자 판단하게 한다 — 판정
 * 자체(불리언 사전 계산)를 이 함수가 대신하지 않는 게 재사용 축의 SSoT다
 * (`DesignPreviewCssTypographyPairGateTest` 축 B 우주 필터가 두 번째 소비자).
 */
internal fun flatSectionSpans(html: String): List<SectionSpan> {
    val openTag = Regex("""<section class="([^"]*)"""")
    val spans = mutableListOf<SectionSpan>()
    var searchStart = 0
    while (true) {
        val open = openTag.find(html, searchStart) ?: break
        val close = html.indexOf("</section>", open.range.last)
        check(close >= 0) { "매칭되는 </section> 을 찾지 못했다(open at ${open.range.first}) — 섹션 구조 붕괴" }
        spans += SectionSpan(open.range.first..close, open.groupValues[1])
        searchStart = close + "</section>".length
    }
    return spans
}
