package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import org.mozilla.javascript.Context

/**
 * 세션 선행 유닛 게이트 (4) — static 스테이지 독립 목록(`KNOWN_STATIC_STAGE_BADGE_PREFIXES`,
 * 자기참조 차단용 독립 목록)의 스니펫 측 리터럴 존재·형태를 확인한다. GEO 표기와의 실제 등호
 * 대조는 브라우저 런타임(`measureStage` 내부)의 몫이라 이 유닛 게이트의 대상이 아니다 — 여기서는
 * 리터럴이 실재하고, 비어있지 않은 문자열 배열이며, 생성기 badgeTextFor 리터럴과 값이 일치하는지
 * 만 확인한다.
 */
class RvCaptureSnippetStaticListGateTest {

    private fun extractLiteralAsJsonArray(): JsonArray {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            val scope = context.initStandardObjects()
            context.evaluateString(scope, RvCaptureSnippetSource.extractPureFunctionsBlock(), "rv-pure-block", 1, null)
            val json = context.evaluateString(
                scope, "JSON.stringify(KNOWN_STATIC_STAGE_BADGE_PREFIXES);", "rv-static-list-call", 1, null
            ) as? String ?: error("KNOWN_STATIC_STAGE_BADGE_PREFIXES 를 JSON 으로 직렬화하지 못했다")
            return Json.parseToJsonElement(json) as JsonArray
        } finally {
            Context.exit()
        }
    }

    @Test
    fun `KNOWN_STATIC_STAGE_BADGE_PREFIXES 는 비어있지 않은 문자열 배열이다`() {
        val list = extractLiteralAsJsonArray().map { it.jsonPrimitive.content }
        assertThat(list).isNotEmpty()
        assertThat(list.all { it.isNotBlank() }).isTrue()
    }

    @Test
    fun `KNOWN_STATIC_STAGE_BADGE_PREFIXES 값이 생성기 badgeTextFor 의 LIBRARY OVERLAYS 리터럴과 바이트 동일하다`() {
        val list = extractLiteralAsJsonArray().map { it.jsonPrimitive.content }
        assertThat(list).containsExactly("Library 화면", "다이얼로그 · Snackbar · 선택 메뉴")
    }
}
