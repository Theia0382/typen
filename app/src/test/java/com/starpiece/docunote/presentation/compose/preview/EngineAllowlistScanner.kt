package com.starpiece.docunote.presentation.compose.preview

/**
 * ES5 결정 서브셋 allowlist 스캔(EN-5) — 엔진 블록 텍스트에서 멤버 접근(`.ident`)·전역 호출
 * 식별자를 전수 추출해 이 파일이 정의한 허용 집합과 대조한다(집합 밖 1건이라도 위반), ES5 금지 시퀀스도
 * 보조로 스캔한다. **allowlist 가 주된 판정 축이다** — denylist 단독이 아니다(zero-residue
 * denylist 누수 교훈 — 새 멤버/전역이 추가돼도 allowlist 에 등재되지 않으면 자동으로 위반으로
 * 잡힌다, opt-in 폐쇄).
 *
 * 세 갈래로 판정한다:
 * 1. **Math 멤버** — `Math.<member>` 형태만 [ALLOWED_MATH_MEMBERS] 로 제한(`pow`/`random` 등
 *    구현-근사·비결정 API 는 배제 — R13 load-bearing 축).
 * 2. **그 외 멤버 접근** — `<receiver>.<member>` 의 `<member>` 이름을 [ALLOWED_GENERIC_MEMBERS]
 *    (GEO 데이터 스키마 필드 + compute 산출 필드 + ES5 표준 배열/객체 멤버 + apply 전용 DOM
 *    표면)와 대조한다. receiver 는 검사하지 않는다 — 어떤 객체에 대해 호출되든 멤버 이름 자체가
 *    폐쇄 집합 밖이면 위반이므로, 이 경계만으로 이름이 겹치지 않는 임의 위험 API(`getBoundingClientRect`
 *    등, 이름이 [ALLOWED_GENERIC_MEMBERS] 에 없다)는 이미 차단된다.
 * 3. **전역 호출** — 점(`.`) 없이 즉시 `(` 가 따라오는 bare 식별자 호출을 전수 추출해, JS
 *    키워드([JS_KEYWORDS])·소수의 허용 빌트인([ALLOWED_BARE_GLOBALS])·텍스트 내부에서
 *    `function <name>(` 로 정의된 로컬 함수 중 어느 것도 아니면 위반으로 잡는다(`eval`/`setTimeout`
 *    등 외부 전역 호출 차단).
 *
 * 보조로 [DENYLISTED_TOKENS](측정·비결정 API 이름 + ES5 밖 문법 시퀀스)를 부분 문자열로 스캔한다.
 *
 * 이 스캐너는 [MiniGeometryEngineSpikeTest] 의 S2-G2 프로토타입(Math 멤버 + denylist 만)을
 * 완결 판으로 승격한 것이다 — 이제 커밋 산출물의 실 `geometry-engine` 블록 전체(데이터 리터럴 +
 * 엔진)를 대상으로 하는 [DesignPreviewGeometryEngineAllowlistGateTest](EN-5)가 이 스캐너를
 * 그대로 소비한다.
 */
internal object EngineAllowlistScanner {

    private val ALLOWED_MATH_MEMBERS = setOf("floor", "ceil", "round", "min", "max", "abs")

    /**
     * `Math.*` 이외의 멤버 접근에서 허용하는 이름 전수 — 실 프로덕션 `geometry-engine` 블록의
     * GEO 데이터 스키마 필드·`compute()` 산출 필드·ES5 표준 배열/객체 멤버·`apply()` 전용 DOM
     * 표면 + 캐시 마커만을 폐쇄 목록으로 유지한다(프로덕션 외 스키마 이름은 여기 두지 않는다 —
     * spike 류 축소 스키마는 [scan] 의 `extraAllowedMembers` 인자로 자기 집합을 주입한다).
     * 엔진 블록에 새 프로퍼티가 추가되면 이 집합도 함께 갱신해야 스캔이 계속 무결하다
     * (누락 시 정당한 새 프로퍼티가 즉시 RED — fail-loud, 조용한 통과 없음).
     */
    private val ALLOWED_GENERIC_MEMBERS = setOf(
        // GEO 데이터 스키마 필드
        "fsTokens", "baseFsIndex", "typescale", "typescaleLine", "lineCounts", "sections",
        "tabBandByLc", "tabBandDeltaDp", "gridRowCount",
        "s", "di", "mode", "pad", "tabs", "rows", "centerY",
        "k", "g", "c", "texts", "minH", "fix", "gap", "vp", "fl", "n", "addr", "titleAddr", "subAddr", "r", "l",
        "els", "o", "dy", "m",
        // 격자 셀의 DOM 행 인덱스(RowElement.gridRowIndex) — 실 오프셋 = dy + gr x 셀 pitch
        "gr",
        // segmented 2단 서수 중첩 셀(D74=A) — GEO els[].kids[].ci/m + compute() 산출 els[].kids[].height
        "kids", "ci",
        // compute() 산출 필드 — titleLineHeight/subLineHeight 는 다중 줄(N≥2) switchRow 슬롯의
        // 인라인 line-height 재기입값(null 이면 미기입).
        "top", "height", "titleTop", "titleH", "subTop", "subH", "bandH", "trackTop", "thumbTop",
        "titleLineHeight", "subLineHeight",
        // ES5 표준 배열/객체/문자열 멤버
        "length", "push", "hasOwnProperty", "indexOf", "substring",
        // apply() 전용 DOM 표면 + 캐시 마커 — `children` 은 element-only live HTMLCollection
        // 이라 공백 텍스트 노드가 서수에 섞이지 않는다(childNodes 와 달리 문서 순서 서수가
        // element 만으로 완전 결정 — positional order-manifest 결정성의 근거). `__dnLh`/
        // `style.lineHeight` 는 다중 줄 switchRow 슬롯의 인라인 line-height 왕복 캐시.
        "style", "children", "__dnT", "__dnH", "__dnLh", "lineHeight",
        "getElementsByClassName", "getElementsByTagName",
        // 엔진 export 멤버
        "compute", "apply"
    )

    /**
     * 점 없이 즉시 호출되는 전역 식별자 중 허용하는 소수 빌트인 — `Number`(숫자 강제 변환,
     * ECMA-262 ToNumber 는 완전 결정)와 `Error`(fail-loud `throw new Error(...)` 전용 — 생성
     * 자체가 결정론이고 메시지 문자열 결합 외 어떤 산출에도 관여하지 않는다)만 연다.
     */
    private val ALLOWED_BARE_GLOBALS = setOf("Number", "Error")

    private val JS_KEYWORDS = setOf(
        "if", "else", "for", "while", "function", "return", "var", "new", "typeof",
        "instanceof", "in", "do", "break", "continue", "true", "false", "null", "undefined",
        "this", "throw", "try", "catch", "finally", "switch", "case", "default", "delete", "void"
    )

    private val DENYLISTED_TOKENS = listOf(
        "Date", "toLocale", "getBoundingClientRect", "measureText", "getComputedStyle", "canvas",
        "innerWidth", "innerHeight", "scrollHeight", "scrollWidth", "offsetWidth", "offsetHeight",
        "clientWidth", "clientHeight", "=>", "let ", "const ", "`", "?.", "class ", "..."
    )

    private val MATH_MEMBER_REGEX = Regex("""Math\.([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val MEMBER_REGEX = Regex("""\.([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val RECEIVER_TAIL_REGEX = Regex("""([A-Za-z_$][A-Za-z0-9_$]*)$""")
    private val LOCAL_FUNCTION_DEF_REGEX = Regex("""function\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*\(""")
    private val BARE_CALL_REGEX = Regex("""(?<![.$\w])([A-Za-z_$][A-Za-z0-9_$]*)\s*\(""")

    /** 큰따옴표/작은따옴표 ES5 문자열 리터럴(백슬래시 이스케이프 포함) — 내용물째 대체 대상. */
    private val STRING_LITERAL_REGEX = Regex(""""(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'""")

    /** `//` 로 시작해 줄 끝까지 이어지는 한 줄 주석 — 산식 근거를 설명하는 한글 prose 를 담는다. */
    private val LINE_COMMENT_REGEX = Regex("""//[^\n]*""")

    /**
     * [js] 에서 문자열 리터럴 내용을 동일 길이의 `_` 로 치환한다 — `lcRef`/역할 키 등 GEO 데이터
     * 리터럴의 문자열 값(예: `"draw.switch0.title"`)이 점(`.`)을 포함해 멤버 접근처럼 보이거나,
     * `'max'`/`'chrome-toolbar'` 같은 값이 금지 토큰과 우연히 겹쳐 코드가 아닌 데이터를 오탐하는
     * 것을 막는다(위치·길이는 보존해 인접 토큰 경계에 영향이 없다).
     */
    private fun stripStringLiterals(js: String): String =
        STRING_LITERAL_REGEX.replace(js) { match -> "_".repeat(match.value.length) }

    /**
     * [js] 에서 `//` 한 줄 주석을 제거한다 — 엔진 텍스트에 산식 근거를 설명하는 한글 prose 가
     * 섞여 있어(예: `` `section.s` `` 같은 코드 서식 표기), 주석 안의 백틱·API 이름 같은 문자열이
     * 실 코드로 오탐되는 것을 막는다. 문자열 리터럴을 먼저 치환한 뒤 호출해야
     * 문자열 내부의 `//` 를 주석 시작으로 오인하지 않는다(JS 는 정수 나눗셈 연산자가 없어
     * 문자열 밖의 `//` 는 항상 주석이다).
     */
    private fun stripLineComments(js: String): String = LINE_COMMENT_REGEX.replace(js, "")

    /**
     * `obj["name"]`/`obj['name']` 형 단일 문자열 리터럴 첨자 접근 — 점(`.`) 표기 멤버 규칙·
     * denylist 부분 문자열 스캔(양쪽 다 문자열 내용이 `_` 로 지워진 뒤라 이름이 보이지 않는다)
     * 을 동시에 우회하는 ES5 문법 탈출구다. 전면 금지 대신 **치환 이전 원문에서 이름을 추출해
     * 멤버 allowlist 와 동일하게 대조**한다 — 하이픈 포함 데이터 키(`lh["body-medium"]` 류,
     * 점 표기가 문법상 불가능한 키)의 정당한 접근을 허용하면서 `Math['random']` 류의 allowlist
     * 우회는 봉쇄한다. 첨자 접근은 항상 표현식 뒤에 오므로 직전 문자를 식별자 문자·`)`·`]` 로
     * 한정한다(문자열 리터럴 내용에 우연히 든 `[...]` 텍스트의 오탐 배제).
     */
    private val BRACKET_STRING_NAME_REGEX =
        Regex("""(?<=[\w$)\]])\[\s*(?:"((?:[^"\\]|\\.)*)"|'((?:[^'\\]|\\.)*)')\s*\]""")

    /**
     * 치환 뒤에도 대괄호 안에 문자열 잔재(`_`)와 다른 토큰이 **섞여** 남는 패턴 — 문자열
     * 연결식 첨자(`['ran'+'dom']` 류)처럼 [BRACKET_STRING_NAME_REGEX] 단일 리터럴 규칙이
     * 소비하지 못하는 동적 이름 조립이다. 이름을 정적으로 대조할 수 없으므로 전면 위반으로
     * 잡는다(순수 잔재 `[____]` 는 단일 리터럴 규칙이 이미 이름 대조를 마친 것이라 제외,
     * 중괄호를 포함한 내용은 객체 리터럴 데이터라 제외).
     */
    private val STRIPPED_BRACKET_CONTENT_REGEX = Regex("""\[([^\[\]{}]*)\]""")

    /**
     * [js] 텍스트를 스캔해 위반 사유 목록을 반환한다 — 빈 목록이면 위반 없음.
     *
     * @param extraAllowedMembers 이 호출에 한해 [ALLOWED_GENERIC_MEMBERS] 에 합산할 추가 허용
     * 멤버 이름 — spike 류 축소 스키마 전용(프로덕션 게이트는 기본값 공집합으로 호출해
     * 폐쇄 집합을 오염시키지 않는다)
     */
    fun scan(js: String, extraAllowedMembers: Set<String> = emptySet()): List<String> {
        val allowedMembers = ALLOWED_GENERIC_MEMBERS + extraAllowedMembers
        val code = stripLineComments(stripStringLiterals(js))
        val violations = mutableListOf<String>()

        for (match in MATH_MEMBER_REGEX.findAll(code)) {
            val member = match.groupValues[1]
            if (member !in ALLOWED_MATH_MEMBERS) {
                violations += "허용되지 않은 Math 멤버 접근: Math.$member"
            }
        }

        for (match in MEMBER_REGEX.findAll(code)) {
            val member = match.groupValues[1]
            if (member.all { it == '_' }) continue // 문자열 리터럴 치환 잔재(점이 stripped 문자열 경계에 인접) — 실 코드 아님.
            val precedingText = code.substring(0, match.range.first)
            val receiver = RECEIVER_TAIL_REGEX.find(precedingText)?.value
            if (receiver == "Math") continue // Math 멤버는 위에서 이미 전용 규칙으로 판정했다.
            if (member !in allowedMembers) {
                violations += "허용되지 않은 멤버 접근: ${receiver ?: "?"}.$member"
            }
        }

        for (match in BRACKET_STRING_NAME_REGEX.findAll(js)) {
            val name = match.groupValues[1].ifEmpty { match.groupValues[2] }
            if (name !in allowedMembers) {
                violations += "허용되지 않은 문자열 첨자 멤버 접근: [\"$name\"]"
            }
        }

        for (match in STRIPPED_BRACKET_CONTENT_REGEX.findAll(code)) {
            val content = match.groupValues[1]
            if (content.contains('_') && content.any { it != '_' && !it.isWhitespace() }) {
                violations += "동적 조립 문자열 첨자 접근 검출: [$content]"
            }
        }

        val definedLocals = LOCAL_FUNCTION_DEF_REGEX.findAll(code).map { it.groupValues[1] }.toSet()
        for (match in BARE_CALL_REGEX.findAll(code)) {
            val name = match.groupValues[1]
            if (name.all { it == '_' }) continue // 문자열 리터럴 치환 잔재 — 실 코드 아님.
            if (name in JS_KEYWORDS || name in ALLOWED_BARE_GLOBALS || name in definedLocals) continue
            violations += "허용되지 않은 전역 호출: $name(...)"
        }

        for (token in DENYLISTED_TOKENS) {
            if (code.contains(token)) {
                violations += "금지 시퀀스 검출: $token"
            }
        }

        return violations
    }
}
