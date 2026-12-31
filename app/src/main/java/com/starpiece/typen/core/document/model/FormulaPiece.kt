package com.starpiece.typen.core.document.model

import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaLayout
import kotlinx.serialization.Serializable
import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.starpiece.typen.core.document.formula.FormulaLayoutKey

/**
 * 수식 한 자리의 내용 — 수식 [Run] 이 담는다(ADR-0281).
 *
 * [source] 는 편집의 정본(typst 수식 소스, `$` 없이)이고, [layout] 은 문서에 저장되는 그림의 정본이다(ADR-0280). 결과는
 * 무효 판정 키가 지금 수식과 어긋날 때만 버리고 다시 조판한다 — 엔진 판이 달라도 그대로 쓴다. 결과가 없으면(조판 전 ·
 * 조판 실패) null 이다. 실패 상태는 저장하지 않는다 — 결과가 없는 수식은 편집 화면을 열 때 다시 조판한다.
 *
 * 수식 조각은 다른 수식 · 문서 설정을 참조하지 않는다 — 수식 하나가 조판 · 저장 · 무효 판정의 완결 단위다.
 *
 * @property source typst 수식 소스
 * @property display 표시 형식
 * @property layout 저장된 조판 결과. 없으면 null
 */
@Serializable
data class FormulaPiece(
    val source: String,
    val display: FormulaDisplay,
    val layout: FormulaLayout?,
) {

    /** [source] 의 digest([Companion.sourceDigest]) — 인스턴스마다 처음 쓸 때 한 번 계산하고 저장하지 않는다. */
    val sourceDigest: String by lazy { Companion.sourceDigest(source) }

    /**
     * 글자 크기 [fontSizeHalfPoints] · 지금의 폰트 digest 에서 유효한 저장 결과 — 없거나 무효면 null.
     *
     * 유효 = 결과 키의 소스 digest · 표시 형식 · 글자 크기 · 폰트 digest 가 지금 수식과 모두 같다. 엔진 판은 보지 않는다(ADR-0280).
     * [fontDigest] 는 결과가 있을 때만 부른다 — 폰트 digest 는 폰트 바이트 전체를 읽어 계산하므로 수식 결과가 없는 문서에서
     * 계산하지 않는다.
     */
    fun validLayout(fontSizeHalfPoints: Int, fontDigest: () -> String): FormulaLayout? {
        val stored = layout ?: return null
        val key = stored.key
        val valid = key.display == display &&
            key.fontSizeHalfPoints == fontSizeHalfPoints &&
            key.sourceDigest == sourceDigest &&
            key.fontDigest == fontDigest()
        return if (valid) stored else null
    }

    /** 결과만 [layout] 으로 바꾼 조각. */
    fun withLayout(layout: FormulaLayout?): FormulaPiece = copy(layout = layout)

    /**
     * 자리 표지 문자열 — 결과가 없거나 무효인 수식 자리를 재고 그리는 글(ADR-0287). `"$" + 소스 + "$"` 이고, 소스는 공백 문자
     * 열(줄바꿈 포함)을 공백 하나로 접고 앞뒤 공백을 지운 뒤 [PLACEHOLDER_MAX_CODE_POINTS] 코드 포인트를 넘으면 그만큼만 남기고
     * `"…"` 를 붙인다. 재는 서식은 [TextFormat.placeholderFormat] 이다.
     */
    fun placeholderText(): String {
        val collapsed = source.trim().replace(WHITESPACE_RUN, " ")
        val codePoints = collapsed.codePointCount(0, collapsed.length)
        val shown = if (codePoints > PLACEHOLDER_MAX_CODE_POINTS) {
            collapsed.substring(0, collapsed.offsetByCodePoints(0, PLACEHOLDER_MAX_CODE_POINTS)) + "…"
        } else {
            collapsed
        }
        return "\$" + shown + "\$"
    }

    companion object {
        /** 자리 표지 문자열([placeholderText])에 싣는 소스의 최대 코드 포인트 수. */
        const val PLACEHOLDER_MAX_CODE_POINTS = 32

        private val WHITESPACE_RUN = Regex("\\s+")

        /** 수식 소스의 digest — UTF-8 바이트의 SHA-256([FormulaFontIdentity.sha256Hex], [FormulaLayoutKey.sourceDigest]). */
        fun sourceDigest(source: String): String = FormulaFontIdentity.sha256Hex(source.toByteArray(Charsets.UTF_8))
    }
}
