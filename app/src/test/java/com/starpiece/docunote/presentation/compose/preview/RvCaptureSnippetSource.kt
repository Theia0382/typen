package com.starpiece.docunote.presentation.compose.preview

import java.io.File

/**
 * `docs/design-preview/tools/rv-capture-snippet.js`(브라우저 RV 채록 스니펫) 원문을 읽고, 그
 * 안에서 async/for-of 를 쓰지 않는 최상위 판정 축 순수 함수 블록을 잘라낸다 — 세션 선행 유닛
 * 게이트가 공유하는 단일 추출 경로다(추출 로직 중복 제거, SSoT). [GeometryEngineBlockExtractor]
 * 와 동형(커밋 산출물에서 텍스트 블록을 잘라 Rhino 로 독립 평가하는 패턴)이나, 대상이 `index.html`
 * 이 아니라 스니펫 파일 자신이다.
 */
internal object RvCaptureSnippetSource {

    private const val PURE_FUNCTIONS_BLOCK_START =
        "// ============================================================ 판정 축 순수 함수 =="
    private const val IIFE_START_MARKER = "(async function DocunoteRvCapture() {"

    /** 스니펫 파일 전문을 읽는다. */
    fun rawText(): String {
        val file = File(DesignPreviewFontEmbed.findRepoRoot(), "docs/design-preview/tools/rv-capture-snippet.js")
        check(file.exists()) { "rv-capture-snippet.js 를 찾지 못했다: $file" }
        return file.readText(Charsets.UTF_8)
    }

    /**
     * 최상위(비동기 IIFE 밖) "판정 축 순수 함수" 블록 — `classifyRv8Over`/`findRv4EmptySiblings`/
     * `KNOWN_STATIC_STAGE_BADGE_PREFIXES` 를 정의한다. async/await·for-of 를 쓰지 않으므로
     * Rhino 로 어떤 정규화도 없이 그대로 평가할 수 있다.
     */
    fun extractPureFunctionsBlock(source: String = rawText()): String {
        val start = source.indexOf(PURE_FUNCTIONS_BLOCK_START)
        check(start >= 0) { "판정 축 순수 함수 블록 시작 마커를 찾지 못했다: '$PURE_FUNCTIONS_BLOCK_START'" }
        val end = source.indexOf(IIFE_START_MARKER, start)
        check(end >= 0) { "판정 축 순수 함수 블록 종료(IIFE 시작) 마커를 찾지 못했다: '$IIFE_START_MARKER'" }
        return source.substring(start, end)
    }

    // Rhino 1.8.0 의 파싱 표면 제약(별도 확인 완료, 실제 브라우저 엔진과 다르다 — 스니펫의 논리
    // 결함이 아니라 이 유닛 게이트가 쓰는 파서 자체의 서브셋 한계다):
    //   1) async/await(ES2017) 구문을 파싱하지 못한다.
    //   2) for-of(ES6) 구문 자체를 파싱하지 못한다(const/let 무관).
    //   3) 블록 스코프 `const`/`let` 재선언 검사가 버그성으로 과잉이다 — 같은 함수 안의 서로
    //      무관한(중첩 아닌 형제) 블록 두 곳에 동명의 `const`/`let` 이 있으면(예:
    //      `{ const combo = 1; } { const combo = 2; }`, 실제 브라우저에서는 완전히 유효)
    //      "redeclaration of const X" 로 파싱을 거부한다.
    // 아래 정규화는 이 세 제약만 파싱 표면 등가로 치환해 나머지 전 구문(브레이스·따옴표·쉼표
    // 등)의 파싱 유효성을 검증할 수 있게 한다 — 대상이 [Context.compileString](순수 파싱,
    // 미실행)이므로 치환문의 런타임 의미(반복 여부·재선언 허용 여부 등)는 이 게이트의 검증
    // 범위 밖이다. 3) 의 처방은 전 파일의 `const`/`let` 선언을 `var` 로 일괄 치환하는 것이다
    // (함수 스코프 `var` 재선언은 표준적으로 허용되어 Rhino 도 오류를 던지지 않는다).
    //
    // for-of 치환은 원 루프 변수명을 재사용하지 않고 매 매치마다 고유한 합성명을 새로
    // 선언한다 — 참조 없는 undeclared 식별자 사용 자체는 파싱 단계에서 오류가 아니므로 루프
    // 본문이 원래 이름을 계속 참조해도 파싱에는 영향이 없다.
    private val ASYNC_FUNCTION = Regex("""\basync\s+function\b""")
    private val AWAIT_KEYWORD = Regex("""\bawait\s+""")
    private val FOR_OF_HEADER = Regex("""for\s*\(\s*(?:const|let)\s+(?:\[[^\]]+]|[A-Za-z_$][\w$]*)\s+of\s+[^)]+\)""")
    private val CONST_KEYWORD = Regex("""\bconst\b""")
    private val LET_KEYWORD = Regex("""\blet\b""")

    /**
     * [source] 를 Rhino 파싱 전용으로 정규화한다(async/await 제거, for-of → 빈 순회 for 로
     * 치환, 파일 전문의 `const`/`let` 토큰 일괄 → `var` 치환 — 위 3항의 Rhino 블록 스코프
     * 파서 제약 회피). 마지막 치환은 선언 한정이 아니라 문자열 리터럴·주석 안의 같은 토큰까지
     * 함께 바꾼다 — 이 정규화의 산출은 파싱 표면 확인 전용이라 그 치환도 무해하다(정규화
     * 소스를 판정 값의 원천으로 쓰지 않는다).
     */
    fun normalizedForRhinoParse(source: String = rawText()): String {
        var out = ASYNC_FUNCTION.replace(source, "function")
        out = AWAIT_KEYWORD.replace(out, "")
        var counter = 0
        out = FOR_OF_HEADER.replace(out) {
            counter++
            "for (var __rvOfSyntaxOnly$counter = []; false;)"
        }
        out = CONST_KEYWORD.replace(out, "var")
        out = LET_KEYWORD.replace(out, "var")
        return out
    }
}
