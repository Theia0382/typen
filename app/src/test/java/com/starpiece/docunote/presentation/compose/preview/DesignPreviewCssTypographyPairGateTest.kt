package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 축 A — `.chrome-*` CSS 규칙의 typescale 4변수(size·line-height·weight·letter-spacing)
 * 짝 선언 완결성. `font-size` 를 typescale `var(...)` 로 소비하는 규칙은 **동일 role** 의
 * line-height/font-weight/letter-spacing var 를 병기해야 브라우저 라인박스가 엔진이 산출한
 * 높이 산식을 실제로 따른다 — 엔진은 CSS 커스텀 프로퍼티 값을 읽지 않으므로(순수 산술,
 * `DesignPreviewGeometryEngineGenerator.kt` `computeRowElements`), 이 짝 선언은 엔진 산식과
 * 무관하게 전달 층(CSS) 단독으로 성립·붕괴한다.
 *
 * 대상 우주는 손목록이 아니라 **규칙 블록 단위**(선택자 ~ 대응 `}`, 개행 포섭) 구조 유도다 —
 * `.chrome-badge` 가 커밋 CSS 유일의 다중 라인 emit 규칙이라, 라인 단위 파싱은 이 규칙을 우주에서
 * 무음 탈락시킨다(음성 케이스). [chromeCssRules] 는 `[^}]*`(부정 문자 클래스, 개행 자체를
 * 포함)로 규칙 본문을 추출해 이 함정을 피한다.
 *
 * 판정은 규칙 본문(font-size/font-weight 보유)으로만 3분기하며(role 을 먼저 조회하지 않는다),
 * `.chrome-segment--selected` 형 modifier 가 font-size 없이 font-weight 리터럴만 들고 짝 게이트
 * 검증을 탈출하는 경로를 3번째 분기가 봉쇄한다(fail-loud — 신규 modifier 리터럴은 등재 없이
 * 통과할 수 없다).
 */
class DesignPreviewCssTypographyPairGateTest {

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }
    private val universe: List<ChromeCssRule> by lazy { chromeCssRules(committedHtml).filter { it.hasFontSizeOrWeight() } }

    // ===== 판정 공유 지점 — 실검사와 자기검증 RED 가 같은 함수를 호출한다 =====

    /**
     * [rule] 이 다음 3분기 중 위반이면 메시지를, 정상이면 `null` 을 반환한다.
     *
     * 1. font-size 가 typescale var → 그 var 가 참조하는 role 그대로 line-height/font-weight/
     *    letter-spacing var 가 병기돼야 한다(**role backreference** — 다른 role 을 참조한 짝도
     *    위반). [OVERFLOW_WRAP_REQUIRED_CLASSES] 소속이면 `overflow-wrap: anywhere` 도 필수.
     * 2. font-size 가 px 리터럴 → `line-height: 1` 필수(weight·tracking 비요구 — 글리프 박스는
     *    typescale 을 소비하지 않는다).
     * 3. font-size 무보유 + font-weight 리터럴 보유(modifier 탈출) → 무조건 위반.
     */
    private fun ruleViolation(rule: ChromeCssRule): String? {
        val varRole = VAR_FONT_SIZE_ROLE.find(rule.body)?.groupValues?.get(1)
        return when {
            varRole != null -> varBranchViolation(rule, varRole)
            LITERAL_PX_FONT_SIZE.containsMatchIn(rule.body) -> pxBranchViolation(rule)
            rule.body.contains("font-weight") ->
                ".chrome-${rule.className} 가 font-size 없이 font-weight 리터럴을 보유한다(modifier 탈출, " +
                    "짝 게이트 우주 이탈 시도) — quadruple 짝 소화 대상에 등재하거나 리터럴을 제거해야 한다"
            else -> "판정 3분기 어디에도 속하지 않는다(font-size var 도 px 리터럴도 아니다) — " +
                ".chrome-${rule.className} body=${rule.body}"
        }
    }

    private fun varBranchViolation(rule: ChromeCssRule, role: String): String? {
        val declaredRole = ROLE_BY_VAR_CLASS[rule.className]
            ?: return ".chrome-${rule.className} 가 ROLE_BY_VAR_CLASS 에 미등재다(신규 typescale var 클래스 손목록 누수)"
        if (declaredRole != role) {
            return ".chrome-${rule.className} 의 font-size role($role) 이 등재 role($declaredRole) 과 다르다"
        }
        // CSS property 명과 typescale var 접미사가 다른 축(font-weight 프로퍼티는 "-weight"
        // 접미사, letter-spacing 프로퍼티는 "-tracking" 접미사)이라 (property, varSuffix) 쌍으로
        // 명시한다 — property 명을 var 접미사로 재사용하면 font-weight 축이 항상 미스매치된다.
        val requiredPairs = listOf("line-height" to "line-height", "font-weight" to "weight", "letter-spacing" to "tracking")
        val missing = requiredPairs.filter { (property, varSuffix) ->
            !rule.body.contains("$property: var(--md-sys-typescale-$role-$varSuffix)")
        }.map { it.first }
        if (missing.isNotEmpty()) {
            return ".chrome-${rule.className}(role=$role) 이 quadruple 미완결 — 누락: ${missing.joinToString()}"
        }
        if (rule.className in OVERFLOW_WRAP_REQUIRED_CLASSES && !rule.body.contains("overflow-wrap: anywhere")) {
            return ".chrome-${rule.className} 가 overflow-wrap: anywhere 를 보유하지 않는다(D81 15종 대상)"
        }
        return null
    }

    private fun pxBranchViolation(rule: ChromeCssRule): String? {
        if (rule.className !in PX_LITERAL_CLASSES) {
            return ".chrome-${rule.className} 가 px 리터럴 font-size 를 보유하는데 PX_LITERAL_CLASSES 에 " +
                "미등재다(신규 px 글리프 클래스 손목록 누수)"
        }
        if (!LITERAL_LINE_HEIGHT_ONE.containsMatchIn(rule.body)) {
            return ".chrome-${rule.className} 가 line-height: 1 을 보유하지 않는다(D78=A 글리프 박스 채널 차단 미이행)"
        }
        return null
    }

    // ===== 실검사 =====

    @Test
    fun `축A 우주 구조 유도 — font-size 보유 22종 x 5밀도 = 110 규칙이 var role 표 17종과 px 리터럴 5종으로 정확히 분해된다`() {
        val fontSizeRules = universe.filter { VAR_FONT_SIZE_ROLE.containsMatchIn(it.body) || LITERAL_PX_FONT_SIZE.containsMatchIn(it.body) }
        assertWithMessage("font-size 보유 규칙 수가 22종 x 5밀도(110) 와 다르다").that(fontSizeRules).hasSize(110)

        val inducedClasses = fontSizeRules.map { it.className }.toSet()
        val declaredClasses = ROLE_BY_VAR_CLASS.keys + PX_LITERAL_CLASSES
        assertWithMessage(
            "구조 유도된 font-size 보유 class 집합과 (var role 표 ∪ px 리터럴 표) 가 다르다 — " +
                "유도: $inducedClasses / 선언: $declaredClasses"
        ).that(inducedClasses).isEqualTo(declaredClasses)
        assertWithMessage("var role 표 17종 + px 리터럴 5종이 22종이 아니다").that(declaredClasses).hasSize(22)
    }

    @Test
    fun `축A 짝 게이트 — font-size 또는 font-weight 보유 chrome 규칙 전건이 3분기 판정을 위반 없이 통과한다`() {
        val violations = universe.mapNotNull { rule -> ruleViolation(rule)?.let { "$it (className=${rule.className})" } }
        assertWithMessage("축A 짝 게이트 위반 ${violations.size}건:\n${violations.take(20).joinToString("\n")}")
            .that(violations).isEmpty()
    }

    @Test
    fun `축A overflow-wrap 총량 — D81 15종 x 5밀도 = 75 규칙이 overflow-wrap anywhere 를 보유한다`() {
        val overflowWrapRules = universe.filter { it.body.contains("overflow-wrap: anywhere") }
        assertWithMessage("overflow-wrap: anywhere 보유 규칙 수가 15종 x 5밀도(75) 와 다르다")
            .that(overflowWrapRules).hasSize(75)
        val overflowWrapClasses = overflowWrapRules.map { it.className }.toSet()
        assertWithMessage("overflow-wrap 보유 class 집합이 OVERFLOW_WRAP_REQUIRED_CLASSES(15종) 와 다르다")
            .that(overflowWrapClasses).isEqualTo(OVERFLOW_WRAP_REQUIRED_CLASSES)
    }

    @Test
    fun `축A 면제 — dialog-title dialog-text 는 line-height 선언 실재 + OVERLAYS 스테이지 소속을 기계 검증한다`() {
        for ((className, exemption) in OVERFLOW_WRAP_EXEMPT) {
            val bodies = chromeCssRules(committedHtml).filter { it.className == className }.map { it.body }
            assertWithMessage("면제 대상 .chrome-$className 의 커밋본 규칙이 0건이다(vacuous)").that(bodies).isNotEmpty()
            assertWithMessage("면제 대상 .chrome-$className 의 규칙 중 line-height 미선언 규칙이 있다")
                .that(bodies.all { ruleBodyDeclaresLineHeight(it) }).isTrue()
            assertWithMessage("면제 사유 '$className' 검증 실패 — ${exemption.reason}")
                .that(exemption.verify(committedHtml)).isTrue()
        }
    }

    // ===== 자기검증 RED — 위장 주입에도 ruleViolation 이 실제로 잡는다 =====

    @Test
    fun `자기검증 RED — 정상 var 규칙에서 tracking var 를 제거하면 role backreference 판정이 검출한다`() {
        val normal = universe.first { it.className == "value" }
        assertWithMessage("사전조건 — value 규칙은 정상 상태에서 위반이 없어야 한다").that(ruleViolation(normal)).isNull()

        val corrupted = normal.copy(body = normal.body.replace("letter-spacing: var(--md-sys-typescale-body-medium-tracking); ", ""))
        assertWithMessage("tracking var 제거 위장 주입에도 ruleViolation 이 위반을 검출하지 못했다(자기검증 실패)")
            .that(ruleViolation(corrupted)).isNotNull()
    }

    @Test
    fun `자기검증 RED — px 리터럴 규칙에서 line-height 1 을 제거하면 D78=A 판정이 검출한다`() {
        val normal = universe.first { it.className == "icon-btn" }
        assertWithMessage("사전조건 — icon-btn 규칙은 정상 상태에서 위반이 없어야 한다").that(ruleViolation(normal)).isNull()

        val corrupted = normal.copy(body = normal.body.replace("line-height: 1; ", ""))
        assertWithMessage("line-height:1 제거 위장 주입에도 ruleViolation 이 위반을 검출하지 못했다(자기검증 실패)")
            .that(ruleViolation(corrupted)).isNotNull()
    }

    @Test
    fun `자기검증 RED — font-size 없이 font-weight 리터럴만 위장 주입하면 modifier 탈출 판정이 검출한다`() {
        val fabricated = ChromeCssRule(
            className = "segment--fabricated",
            body = "background: var(--md-sys-color-secondary-container); font-weight: 700;"
        )
        assertWithMessage("modifier 탈출 위장 주입에도 ruleViolation 이 위반을 검출하지 못했다(자기검증 실패)")
            .that(ruleViolation(fabricated)).isNotNull()
    }

    private companion object {
        /** `font-size: var(--md-sys-typescale-<role>-size)` 에서 role 을 뽑는다. */
        val VAR_FONT_SIZE_ROLE = Regex("""font-size:\s*var\(--md-sys-typescale-([a-z-]+)-size\)""")

        /** `font-size: <숫자>px` px 리터럴(엔진 var 미소비 글리프 박스). */
        val LITERAL_PX_FONT_SIZE = Regex("""font-size:\s*[0-9.]+px""")

        /** `line-height: 1` 또는 `line-height: 1;` — 소수점 변형(1.0 등) 없이 정수 1 단독. */
        val LITERAL_LINE_HEIGHT_ONE = Regex("""line-height:\s*1\s*[;}]""")

        /**
         * typescale var 를 소비하는 17종 `.chrome-*` class → 그 font-size 가 참조하는 typescale
         * role(`DesignPreviewChromeMockupGenerator.kt` `css()` 규칙 위치와 role 은 위 KDoc 표
         * 그대로 — 이 표가 role backreference 판정의 declared 축이다).
         */
        val ROLE_BY_VAR_CLASS: Map<String, String> = mapOf(
            "thumb-page" to "title-large",
            "tab" to "title-small",
            "label" to "label-medium",
            "sublabel" to "body-small",
            "value" to "body-medium",
            "outlined-btn" to "label-large",
            "shape-btn" to "label-small",
            "segment" to "label-large",
            "textfield" to "body-large",
            "dropdown" to "body-large",
            "card-meta" to "body-medium",
            "dialog-title" to "headline-small",
            "dialog-text" to "body-medium",
            "dialog-field" to "body-large",
            "textbutton" to "label-large",
            "snackbar" to "body-medium",
            "menu-item" to "label-large"
        )

        /** font-size 가 px 리터럴인 5종 — 아이콘/뷰어 메타 글리프 박스(typescale 비소비). */
        val PX_LITERAL_CLASSES: Set<String> = setOf("badge", "canvas", "swatch", "icon-btn", "fab")

        /**
         * D81 승인 스코프(14종) 밖의 dialog-title/dialog-text — 산문 사유만이 아니라 기계 검증
         * 술어([classInstancesConfinedToOverlaysStage]·[ruleBodyDeclaresLineHeight])를 동반한다
         * (D76=B). `DesignPreviewGeometryEngineTextRoleCoverageGateTest` 의 13건 확장이 이
         * 술어 체계를 그대로 소비한다(공용 헬퍼, 중복 구현 금지).
         */
        val OVERFLOW_WRAP_EXEMPT: Map<String, MachineVerifiedExemption> = mapOf(
            "dialog-title" to MachineVerifiedExemption(
                reason = "OVERLAYS 다이얼로그 제목 — line-height 기선언 + OVERLAYS 스테이지 전용 소속(D81 승인 스코프 14종 밖)"
            ) { html -> classInstancesConfinedToOverlaysStage(html, "dialog-title") },
            "dialog-text" to MachineVerifiedExemption(
                reason = "OVERLAYS 다이얼로그 본문 — line-height 기선언 + OVERLAYS 스테이지 전용 소속(D81 승인 스코프 14종 밖)"
            ) { html -> classInstancesConfinedToOverlaysStage(html, "dialog-text") }
        )

        /**
         * `overflow-wrap: anywhere` 필수 15종(var role 표 17종 − [OVERFLOW_WRAP_EXEMPT] 2종) —
         * D81=A 승인 스코프(고정 인라인 width 절대 배치 텍스트 클래스 전건, `.chrome-tab` 기보유
         * 포함).
         */
        val OVERFLOW_WRAP_REQUIRED_CLASSES: Set<String> = ROLE_BY_VAR_CLASS.keys - OVERFLOW_WRAP_EXEMPT.keys
    }
}

/** `.chrome-<className>` 규칙 블록 하나의 (class 명, 중괄호 내부 본문) — 밀도별로 개별 인스턴스다. */
internal data class ChromeCssRule(val className: String, val body: String) {
    fun hasFontSizeOrWeight(): Boolean = body.contains("font-size") || body.contains("font-weight")
}

/**
 * [html] 에서 `.chrome-<class> { ... }` 규칙 블록 전수를 **블록 단위**(선택자 뒤 첫 `{` ~ 대응
 * `}`, 개행 포섭)로 추출한다 — 부정 문자 클래스 `[^}]*` 는 `.` 와 달리 DOTALL 옵션 없이도 개행을
 * 포함하므로, `.chrome-badge` 같은 다중 라인 emit 규칙도 라인 단위 파싱의 무음 탈락 없이 잡는다.
 * 콜론 결합자(`:first-child`)가 붙은 선택자는 식별자 문자 클래스 밖이라 애초에 매치되지 않는다
 * (문자 클래스가 `-`/영소문자만 허용 — 결합자·모디파이어 접미(`--selected` 등)는 식별자에
 * 포함되지만 콜론은 포함되지 않는다).
 */
internal fun chromeCssRules(html: String): List<ChromeCssRule> =
    Regex("""\.chrome-([a-z-]+) \{([^}]*)}""")
        .findAll(html)
        .map { ChromeCssRule(className = it.groupValues[1], body = it.groupValues[2]) }
        .toList()
