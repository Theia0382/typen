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

    /**
     * [html] 안의 `.stage` 서브트리 원본 조각(여는/닫는 `<section>` 태그 포함) 전수 — 섹션
     * 경계 탐색 로직을 [stageCodePoints] 와 공유해, `.stage` 폐쇄(closure) 검증처럼 섹션 경계
     * 자체가 필요한 소비자가 별도로 경계 탐색을 재구현하지 않게 한다(이원 구현 금지).
     */
    fun stageSections(html: String): List<String> {
        val sections = mutableListOf<String>()
        var searchFrom = 0
        while (true) {
            val openMatch = SECTION_OPEN.find(html, searchFrom) ?: break
            val closeIndex = html.indexOf(SECTION_CLOSE, openMatch.range.last + 1)
            check(closeIndex >= 0) {
                "섹션의 닫는 </section> 을 찾을 수 없음 (open at ${openMatch.range.first})"
            }
            val sectionEnd = closeIndex + SECTION_CLOSE.length
            sections += html.substring(openMatch.range.first, sectionEnd)
            searchFrom = sectionEnd
        }
        return sections
    }

    /** [html] 전체에서 `.stage` 서브트리 텍스트 노드가 사용하는 코드포인트 전수(중복 제거 집합). */
    fun stageCodePoints(html: String): Set<Int> {
        val codePoints = mutableSetOf<Int>()
        for (section in stageSections(html)) {
            val contentStart = SECTION_OPEN.find(section)?.range?.last?.plus(1)
                ?: error("stageSections 가 반환한 조각이 여는 <section> 태그로 시작하지 않음")
            val content = section.substring(contentStart, section.length - SECTION_CLOSE.length)
            val text = decodeEntities(TAG.replace(content, ""))
            codePoints += textCodePoints(text)
        }
        return codePoints
    }

    /**
     * [html] 의 `.stage` 서브트리 문자 census 를 코드포인트 오름차순으로 이어붙인 문자열 —
     * `pyftsubset --text-file` 입력 형식이며, `docs/design-preview/fonts/subset-chars.txt` 로
     * emit 되는 문자열이 정확히 이 값이다.
     */
    fun stageCharsText(html: String): String =
        stageCodePoints(html).sorted().joinToString(separator = "") { String(Character.toChars(it)) }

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
