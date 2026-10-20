package com.starpiece.docunote.domain.editor.fragment

import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.formula.FormulaDisplay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 흐름 조각 — 선택 영역을 클립보드로 옮기는 원천. 문단 목록이고, 문단마다 텍스트 · 인라인 수식 조각이거나 블록 수식 하나다.
 *
 * 복사 · 잘라내기는 선택에서 이 조각을 뽑아 평문([plainText])과 앱 전용 표현(직렬화한 이 조각)을 함께 만들고, 앱 안 붙여넣기는
 * 이 조각을 한 명령으로 되살린다(ADR-0283 · ADR-0293). 평문에서 문단 경계는 `"\n"` 1 자다 — 수식 소스 안의 줄바꿈은 그
 * 수식의 평문에 그대로 실린다.
 *
 * 텍스트는 서식을 싣지 않는다 — 붙여 넣는 자리의 서식을 따른다. 수식은 복사한 수식 Run 의 서식을 싣는다(ADR-0294).
 *
 * @property paragraphs 문단 목록 — 비지 않는다
 */
@Serializable
data class FlowFragment(val paragraphs: List<FragmentParagraph>) {

    init {
        require(paragraphs.isNotEmpty()) { "FlowFragment needs at least one paragraph" }
    }

    /** 수식이 하나라도 있는가 — 클립에 앱 전용 표현을 실을지 정한다. 계산 속성이라 직렬화되지 않는다. */
    val containsFormula: Boolean
        get() = paragraphs.any { paragraph ->
            when (paragraph) {
                is FragmentParagraph.BlockFormula -> true
                is FragmentParagraph.Inline -> paragraph.pieces.any { it is FragmentPiece.Formula }
            }
        }

    /**
     * 클립 평문 — 문단을 `"\n"` 으로 잇는다. 인라인 수식은 `$소스$`, 블록 수식 문단은 `$ 소스 $` 다(typst 의 인라인 · 블록
     * 수식 표기).
     */
    fun plainText(): String = paragraphs.joinToString("\n") { paragraph ->
        when (paragraph) {
            is FragmentParagraph.BlockFormula -> "$ ${paragraph.formula.source} $"
            is FragmentParagraph.Inline -> paragraph.pieces.joinToString("") { piece ->
                when (piece) {
                    is FragmentPiece.Text -> piece.text
                    is FragmentPiece.Formula -> "$${piece.formula.source}$"
                }
            }
        }
    }

    /**
     * 수식마다 [transform] 을 적용한 조각 — [transform] 은 수식 조각과 그 수식의 서식을 받아 새 수식 조각을 돌려준다(표시 형식은
     * 그대로 둔다). [transform] 이 모든 수식에 같은 인스턴스를 돌려주면 이 조각 그대로다.
     */
    fun mapFormulas(transform: (formula: FormulaPiece, format: TextFormat) -> FormulaPiece): FlowFragment {
        var changed = false
        val mapped = paragraphs.map { paragraph ->
            when (paragraph) {
                is FragmentParagraph.BlockFormula -> {
                    val formula = transform(paragraph.formula, paragraph.format)
                    if (formula === paragraph.formula) paragraph else paragraph.copy(formula = formula).also { changed = true }
                }
                is FragmentParagraph.Inline -> {
                    var piecesChanged = false
                    val pieces = paragraph.pieces.map { piece ->
                        when (piece) {
                            is FragmentPiece.Text -> piece
                            is FragmentPiece.Formula -> {
                                val formula = transform(piece.formula, piece.format)
                                if (formula === piece.formula) piece else piece.copy(formula = formula).also { piecesChanged = true }
                            }
                        }
                    }
                    if (piecesChanged) FragmentParagraph.Inline(pieces).also { changed = true } else paragraph
                }
            }
        }
        return if (changed) FlowFragment(mapped) else this
    }
}

/** [FlowFragment] 의 문단 하나. */
@Serializable
sealed interface FragmentParagraph {

    /**
     * 텍스트 문단 조각 — 텍스트와 인라인 수식의 나열. [pieces] 가 비면 빈 줄이다.
     *
     * @property pieces 조각 목록
     */
    @Serializable
    @SerialName("inline")
    data class Inline(val pieces: List<FragmentPiece>) : FragmentParagraph

    /**
     * 블록 수식 문단 하나 — 표시 형식이 블록인 수식만 담는다.
     *
     * @property formula 수식 조각 — `display == BLOCK`
     * @property format 복사한 수식 Run 의 서식
     */
    @Serializable
    @SerialName("block")
    data class BlockFormula(val formula: FormulaPiece, val format: TextFormat) : FragmentParagraph {
        init {
            require(formula.display == FormulaDisplay.BLOCK) { "BlockFormula needs a BLOCK formula: ${formula.display}" }
        }
    }
}

/** [FragmentParagraph.Inline] 의 조각 하나. */
@Serializable
sealed interface FragmentPiece {

    /**
     * 텍스트 — 비어 있지 않고 `'\n'` 이 없다. 서식은 붙여 넣는 자리가 정한다.
     *
     * @property text 텍스트
     */
    @Serializable
    @SerialName("text")
    data class Text(val text: String) : FragmentPiece {
        init {
            require(text.isNotEmpty() && '\n' !in text) { "fragment text must be non-empty without line breaks" }
        }
    }

    /**
     * 인라인 수식 — 표시 형식이 인라인인 수식 하나.
     *
     * @property formula 수식 조각 — `display == INLINE`
     * @property format 복사한 수식 Run 의 서식
     */
    @Serializable
    @SerialName("formula")
    data class Formula(val formula: FormulaPiece, val format: TextFormat) : FragmentPiece {
        init {
            require(formula.display == FormulaDisplay.INLINE) { "inline fragment formula must be INLINE: ${formula.display}" }
        }
    }
}
