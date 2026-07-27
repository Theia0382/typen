package com.starpiece.docunote.presentation.compose.preview

/**
 * 커밋 산출물 `<section class="stage...">...</section>` 서브트리의 텍스트 노드가 실제로
 * 사용하는 유니코드 코드포인트 전수를 구조적으로(태그 제거 + HTML 엔티티 해제) 산출한다 —
 * 수기 라벨 목록을 신뢰하지 않고 산출물 자체에서 직접 수집한다([DesignPreviewSubsetCmapCoverageGateTest]와
 * `docs/design-preview/fonts/subset-chars.txt` 생성 도구가 이 census 함수를 공유한다, 이원
 * 구현 금지).
 *
 * 제어문자(개행 등)는 화면에 렌더되는 글리프가 아니므로 census 에서 제외한다 — 브라우저가
 * 그 문자에 대해 폰트 글리프를 요구하지 않는다.
 */
internal object DesignPreviewSubsetCensus {

    private val SECTION_OPEN = Regex("""<section class="stage[^"]*"[^>]*>""")
    private const val SECTION_CLOSE = "</section>"
    private val TAG = Regex("""<[^>]*>""")

    private val ENTITIES = listOf(
        "&amp;" to "&",
        "&lt;" to "<",
        "&gt;" to ">",
        "&quot;" to "\"",
        "&#39;" to "'",
        "&apos;" to "'"
    )

    /** [html] 전체에서 `.stage` 서브트리 텍스트 노드가 사용하는 코드포인트 전수(중복 제거 집합). */
    fun stageCodePoints(html: String): Set<Int> {
        val codePoints = mutableSetOf<Int>()
        var searchFrom = 0
        while (true) {
            val openMatch = SECTION_OPEN.find(html, searchFrom) ?: break
            val contentStart = openMatch.range.last + 1
            val closeIndex = html.indexOf(SECTION_CLOSE, contentStart)
            check(closeIndex >= 0) {
                "섹션의 닫는 </section> 을 찾을 수 없음 (open at ${openMatch.range.first})"
            }
            val content = html.substring(contentStart, closeIndex)
            val text = decodeEntities(TAG.replace(content, ""))
            codePoints += textCodePoints(text)
            searchFrom = closeIndex + SECTION_CLOSE.length
        }
        return codePoints
    }

    /** [text] 의 코드포인트 전수(서로게이트 쌍을 올바른 단일 코드포인트로 병합, 제어문자 제외). */
    private fun textCodePoints(text: String): Set<Int> {
        val result = mutableSetOf<Int>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (!Character.isISOControl(cp)) result += cp
        }
        return result
    }

    private fun decodeEntities(text: String): String {
        var result = text
        for ((entity, replacement) in ENTITIES) {
            result = result.replace(entity, replacement)
        }
        return result
    }
}
