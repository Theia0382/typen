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
 * [html] 안에서 `chrome-$className` class 를 보유한 요소 인스턴스 전수가 `stage--group-overlays`
 * 섹션 범위 안에만 출현하는지 확인한다. 섹션은 서로 중첩되지 않는 flat `<section>...</section>`
 * 구조다(생성기가 각 밀도×변형 스테이지를 독립 `<section>` 으로 emit — 실측 확인). 인스턴스가
 * 0건이면 vacuous 면제이므로 `false`(별도 vacuous 가드는 호출부가 명시적으로 겸한다).
 */
internal fun classInstancesConfinedToOverlaysStage(html: String, className: String): Boolean {
    val sections = flatSectionSpans(html)
    val instances = Regex("""class="[^"]*\bchrome-$className\b[^"]*"""").findAll(html).toList()
    if (instances.isEmpty()) return false
    return instances.all { instance ->
        val section = sections.firstOrNull { instance.range.first in it.range } ?: return@all false
        section.className.contains("stage--group-overlays")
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
