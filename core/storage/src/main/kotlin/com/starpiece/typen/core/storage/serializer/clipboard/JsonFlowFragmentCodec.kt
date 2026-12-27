package com.starpiece.typen.core.storage.serializer.clipboard

import com.starpiece.typen.core.document.formula.isWellFormed
import com.starpiece.typen.core.document.fragment.FlowFragment
import com.starpiece.typen.core.document.fragment.FlowFragmentCodec
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * [FlowFragmentCodec] 의 JSON 구현 — wire 는 `{"version":1,"fragment":{…}}` 다.
 *
 * Json 설정은 `.typen` 과 같은 정본([TypenDocumentSerializer.createDefaultJson] — 모르는 키 무시 · `type` discriminator)을 쓴다.
 * 수식 조각의 wire 가 `.typen` 의 수식 Run 과 같은 스키마가 된다. 클립 표현의 판([VERSION])은 `.typen` 형식 판과 독립이다.
 *
 * 해독 실패는 null 이다 — 잘못된 JSON · 다른 판 · 조각 불변식 위반 · 깊게 중첩된 값의 재귀 한계(다른 앱이 심은 값) 모두 평문
 * 붙여넣기로 강등된다(ADR-0293). 해독은 순수 함수라 실패 종류와 무관하게 남는 상태가 없다.
 *
 * @property json Json 설정 — 기본값은 `.typen` 정본
 */
class JsonFlowFragmentCodec(
    private val json: Json = TypenDocumentSerializer.createDefaultJson(),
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
    private fun withWellFormedLayouts(fragment: FlowFragment): FlowFragment = fragment.mapFormulas { formula, _ ->
        val layout = formula.layout
        if (layout == null || layout.isWellFormed()) formula else formula.withLayout(null)
    }

    private companion object {
        /** 클립 표현의 판 — 다른 판의 표현은 해독하지 않는다. */
        const val VERSION = 1
    }
}
