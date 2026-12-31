package com.starpiece.typen.document.layout.domain

/**
 * 양쪽 정렬의 분배 단위 — 글자 사이 간격이 들어가는 경계를 정하는 규칙의 단일 정의.
 *
 * 단위는 코드 포인트 하나에 뒤따르는 결합 코드 포인트들을 붙인 것이다. 플랫폼 ICU 의 문자 경계
 * (`BreakIterator`)를 쓰지 않는다 — 기기 OS 의 ICU 버전에 따라 이모지 시퀀스 경계가 달라지면 같은
 * 문서의 양쪽 정렬 간격이 기기마다 달라지기 때문이다. 아래 목록만으로 경계를 정하므로 내장 폰트가
 * 그리는 문자(한글 · 라틴 · 숫자 · 기호)에서는 기기와 무관하게 같은 경계가 나온다.
 * `Character.getType` 은 런타임의 유니코드 데이터를 읽으므로 결합 표지 판정은 그 범위에서만 같다.
 *
 * 앞 단위에 붙는 코드 포인트:
 * - 결합 표지 — 범주 Mn · Me · Mc
 * - ZWJ(U+200D) 와 ZWJ 바로 뒤 코드 포인트
 * - 이체 선택자 — U+FE00–U+FE0F, U+E0100–U+E01EF
 * - 한글 자모 중성 · 종성 — U+1160–U+11FF, U+D7B0–U+D7FF (조합형 자모 시퀀스)
 * - 피부색 수정자 U+1F3FB–U+1F3FF, 태그 U+E0020–U+E007F
 * - 지역 표시 기호(U+1F1E6–U+1F1FF)가 연속하면 앞에서부터 두 개씩 한 단위(국기)
 *
 * 서로게이트 쌍은 코드 포인트 단위로 순회하므로 자연히 한 단위다. 완성형 한글 음절 · 라틴 글자 ·
 * 숫자 · 공백은 각각 한 단위다.
 */
internal class JustifyUnits {

    private companion object {
        const val ZERO_WIDTH_JOINER = 0x200D
    }

    /**
     * [text] 안 분배 단위의 시작 offset 들 — 첫 단위의 시작(0)은 빼고 오름차순.
     *
     * 결과의 크기가 곧 단위 사이 간격의 수다(단위 수 − 1). 빈 문자열이나 한 단위뿐이면 빈 목록.
     *
     * @param text 한 줄의 텍스트
     * @return 0 을 뺀 단위 시작 offset 목록 (`text` 안 char index)
     */
    fun unitStarts(text: CharSequence): List<Int> {
        val starts = mutableListOf<Int>()
        var index = 0
        var previousCodePoint = -1
        // 현재 단위가 짝을 기다리는 지역 표시 기호 하나로 시작했는가.
        var regionalAwaitingPair = false
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            val attaches = index > 0 && (
                previousCodePoint == ZERO_WIDTH_JOINER ||
                    attachesToPrevious(codePoint) ||
                    (regionalAwaitingPair && isRegionalIndicator(codePoint))
                )
            if (attaches) {
                if (regionalAwaitingPair && isRegionalIndicator(codePoint)) regionalAwaitingPair = false
            } else {
                if (index > 0) starts += index
                regionalAwaitingPair = isRegionalIndicator(codePoint)
            }
            previousCodePoint = codePoint
            index += Character.charCount(codePoint)
        }
        return starts
    }

    private fun attachesToPrevious(codePoint: Int): Boolean {
        if (codePoint == ZERO_WIDTH_JOINER) return true
        if (codePoint in 0xFE00..0xFE0F || codePoint in 0xE0100..0xE01EF) return true
        if (codePoint in 0x1160..0x11FF || codePoint in 0xD7B0..0xD7FF) return true
        if (codePoint in 0x1F3FB..0x1F3FF || codePoint in 0xE0020..0xE007F) return true
        return when (Character.getType(codePoint).toByte()) {
            Character.NON_SPACING_MARK,
            Character.ENCLOSING_MARK,
            Character.COMBINING_SPACING_MARK -> true
            else -> false
        }
    }

    private fun isRegionalIndicator(codePoint: Int): Boolean = codePoint in 0x1F1E6..0x1F1FF
}
