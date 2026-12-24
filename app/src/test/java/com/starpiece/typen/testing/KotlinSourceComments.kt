package com.starpiece.typen.testing

/**
 * Kotlin 소스에서 블록 주석(`/* … */`, 중첩 포함)과 줄 주석(`//`)을 걷어낸 코드 텍스트를 돌려준다.
 *
 * 소스 텍스트를 판정하는 게이트가 주석 안의 인용(KDoc 이 예시로 적은 애노테이션 · 선언 문면)을
 * 실제 코드로 오인하지 않게 하려고 쓴다. 문자열 리터럴(`"…"` · `"""…"""`)과 문자 리터럴(`'…'`)은
 * 내용 그대로 옮긴다 — 리터럴 안의 줄 주석 · 블록 주석 시작 문자를 주석으로 읽으면 그 뒤의 실제
 * 코드까지 걷혀 게이트가 위반을 놓친다. 줄 주석은 줄바꿈 하나로 바꿔 줄 구조를 유지한다.
 */
internal fun stripKotlinComments(source: String): String {
    val result = StringBuilder(source.length)
    var i = 0
    while (i < source.length) {
        when {
            source.startsWith(RAW_STRING_QUOTE, i) -> {
                val close = source.indexOf(RAW_STRING_QUOTE, i + RAW_STRING_QUOTE.length)
                var end = if (close >= 0) close + RAW_STRING_QUOTE.length else source.length
                while (end < source.length && source[end] == '"') end++
                result.append(source, i, end)
                i = end
            }
            source[i] == '"' -> {
                var j = i + 1
                while (j < source.length && source[j] != '"' && source[j] != '\n') {
                    j += if (source[j] == '\\') 2 else 1
                }
                val end = minOf(j + 1, source.length)
                result.append(source, i, end)
                i = end
            }
            source[i] == '\'' -> {
                val charLiteral = CHAR_LITERAL_REGEX.matchAt(source, i)
                val end = if (charLiteral != null) charLiteral.range.last + 1 else i + 1
                result.append(source, i, end)
                i = end
            }
            source.startsWith("/*", i) -> {
                var depth = 1
                var j = i + 2
                while (j < source.length && depth > 0) {
                    when {
                        source.startsWith("/*", j) -> { depth++; j += 2 }
                        source.startsWith("*/", j) -> { depth--; j += 2 }
                        else -> j++
                    }
                }
                i = j
            }
            source.startsWith("//", i) -> {
                val end = source.indexOf('\n', i)
                if (end >= 0) {
                    result.append('\n')
                    i = end + 1
                } else {
                    i = source.length
                }
            }
            else -> {
                result.append(source[i])
                i++
            }
        }
    }
    return result.toString()
}

private const val RAW_STRING_QUOTE = "\"\"\""

/** 문자 리터럴 — `'a'`·`'\''`·`'A'`. */
private val CHAR_LITERAL_REGEX = Regex("""'(?:\\u[0-9A-Fa-f]{4}|\\.|[^'\\\n])'""")

/**
 * 주석과 문자열 · 문자 리터럴의 내용을 지운 코드 — 소스에서 심볼 참조를 찾는 게이트가 주석 · 문구 속 이름을 참조로 오인하지 않게
 * 한다. 리터럴은 빈 문자열(`""`)로 바꾼다.
 */
internal fun kotlinCodeOnly(source: String): String = stripKotlinComments(source).replace(LITERAL_REGEX, "\"\"")

/** 문자 리터럴 · 삼중 따옴표 문자열 · 문자열. 앞에서부터 한 번에 읽어 문자 리터럴 속 따옴표를 문자열의 시작으로 보지 않는다. */
private val LITERAL_REGEX = Regex("'(?:\\\\.|[^'\\\\\n])'|\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\n])*\"")
