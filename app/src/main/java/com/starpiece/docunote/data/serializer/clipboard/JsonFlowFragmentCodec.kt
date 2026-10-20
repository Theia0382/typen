package com.starpiece.docunote.data.serializer.clipboard

import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.fragment.FlowFragmentCodec
import com.starpiece.docunote.domain.editor.fragment.FragmentParagraph
import com.starpiece.docunote.domain.editor.fragment.FragmentPiece
import com.starpiece.docunote.domain.formula.isWellFormed
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * [FlowFragmentCodec] 의 JSON 구현 — wire 는 `{"version":1,"fragment":{…}}` 다.
 *
 * Json 설정은 `.dnote` 와 같은 정본([DnoteDocumentSerializer.createDefaultJson] — 모르는 키 무시 · `type` discriminator)을 쓴다.
 * 수식 조각의 wire 가 `.dnote` 의 수식 Run 과 같은 스키마가 된다. 클립 표현의 판([VERSION])은 `.dnote` 형식 판과 독립이다.
 *
 * 해독 실패는 null 이다 — 잘못된 JSON · 다른 판 · 조각 불변식 위반 · 깊게 중첩된 값의 재귀 한계(다른 앱이 심은 값) 모두 평문
 * 붙여넣기로 강등된다(P5). 해독은 순수 함수라 실패 종류와 무관하게 남는 상태가 없다.
 *
 * @property json Json 설정 — 기본값은 `.dnote` 정본
 */
class JsonFlowFragmentCodec(
    private val json: Json = DnoteDocumentSerializer.createDefaultJson(),
) : FlowFragmentCodec {

    @Serializable
    private class ClipWire(val version: Int, val fragment: FlowFragment)

    override fun encode(fragment: FlowFragment): String = json.encodeToString(ClipWire.serializer(), ClipWire(VERSION, fragment))

    override fun decode(encoded: String): FlowFragment? {
        val wire = try {
            json.decodeFromString(ClipWire.serializer(), encoded)
        } catch (e: RuntimeException) {
            return null
        } catch (e: StackOverflowError) {
            return null
        }
        if (wire.version != VERSION) return null
        return withWellFormedLayouts(wire.fragment)
    }

    /** [fragment] 의 수식 중 조판 결과가 형상 검사에 어긋나는 것의 결과만 버린 조각 — 모두 맞으면 [fragment] 그대로. */
    private fun withWellFormedLayouts(fragment: FlowFragment): FlowFragment {
        var changed = false
        fun checked(piece: FormulaPiece): FormulaPiece {
            val layout = piece.layout ?: return piece
            if (layout.isWellFormed()) return piece
            changed = true
            return piece.withLayout(null)
        }
        val paragraphs = fragment.paragraphs.map { paragraph ->
            when (paragraph) {
                is FragmentParagraph.BlockFormula -> paragraph.copy(formula = checked(paragraph.formula))
                is FragmentParagraph.Inline -> FragmentParagraph.Inline(
                    paragraph.pieces.map { piece ->
                        when (piece) {
                            is FragmentPiece.Text -> piece
                            is FragmentPiece.Formula -> piece.copy(formula = checked(piece.formula))
                        }
                    }
                )
            }
        }
        return if (changed) FlowFragment(paragraphs) else fragment
    }

    private companion object {
        /** 클립 표현의 판 — 다른 판의 표현은 해독하지 않는다. */
        const val VERSION = 1
    }
}
