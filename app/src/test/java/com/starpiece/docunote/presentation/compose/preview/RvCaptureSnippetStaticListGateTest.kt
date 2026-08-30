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
 * 리터럴이 실재하고, 비어있지 않은 문자열 배열이며, 생성기의 배지 문면과 값이 일치하는지만
 * 확인한다.
 *
 * 대조 상대는 이 파일 안의 손전사 리터럴이 아니라 생성기 enum 의
 * [DesignPreviewChromeMockupGenerator.ChromeStageVariant] 배지 문면 자신이다 — static 스코프
 * 스테이지는 기하 엔진이 개입하지 않는 두 변형(라이브러리 카드 목록·오버레이 다이얼로그)이고,
 * 생성기 배지가 SSoT 다. 손전사 대조로 두면 생성기 배지 문면이 바뀌었을 때 이 게이트가 GREEN 을
 * 유지한 채 스니펫 독립 목록만 조용히 stale 이 된다(결함이 채록 세션 당일에야 드러난다).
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
    fun `KNOWN_STATIC_STAGE_BADGE_PREFIXES 값이 생성기 LIBRARY OVERLAYS 배지와 바이트 동일하다`() {
        val list = extractLiteralAsJsonArray().map { it.jsonPrimitive.content }
        assertThat(list).containsExactly(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY.badge,
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.OVERLAYS.badge
        )
        // 독립 리터럴 앵커 — 생성기 enum 을 대조 상대로 삼는 위 단언만 두면 두 원천이 같은
        // 방향으로 동시 개정될 때 무음 통과하므로, 현행 문면 자체도 함께 pin 한다.
        assertThat(list).containsExactly("Library 화면", "다이얼로그 · Snackbar · 선택 메뉴")
    }
}
