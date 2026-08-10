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
 *
 * 축 B — chrome 스테이지 마크업의 **인라인** `style="..."` font-size 재정의 전수(D79=B). 인라인
 * size 재정의는 부모 클래스가 공급하는 다른 role 의 weight·tracking 과 혼합 렌더되므로(예:
 * label-small 인라인 size × `.chrome-segment` 클래스의 label-large tracking), 짝 폭을 클래스
 * 규칙과 동일하게 quadruple 로 통일한다. 우주는 chrome 스테이지 그룹 섹션(`stage--group-toolbar`/
 * `stage--group-library`/`stage--group-overlays`) 마크업 범위로 한정한다(D80=A) — 토큰 갤러리
 * `.type-cell` 섹션(그룹 마커 미보유, 전건 quadruple 기존재라 판정 실익 없음)과 뷰어 표면(섹션
 * 밖 마크업)은 [chromeInlineFontSizeStyles] 가 [flatSectionSpans] 의 `stage--group-` 필터로
 * 자연 배제한다.
 */
class DesignPreviewCssTypographyPairGateTest {

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }
    private val universe: List<ChromeCssRule> by lazy { chromeCssRules(committedHtml).filter { it.hasFontSizeOrWeight() } }

    // ===== 판정 공유 지점 — 실검사와 자기검증 RED 가 같은 함수를 호출한다 =====

    /**
     * [body] (CSS 규칙 본문 또는 인라인 `style` attr 본문 — 축 A/B 공유 판정)에서 [role] 의
     * line-height/font-weight/letter-spacing var 선언 중 누락분을 반환한다(빈 리스트 = quadruple
     * 완결). CSS property 명과 typescale var 접미사가 다른 축(font-weight 프로퍼티는 "-weight"
     * 접미사, letter-spacing 프로퍼티는 "-tracking" 접미사)이라 (property, varSuffix) 쌍으로
     * 명시한다 — property 명을 var 접미사로 재사용하면 font-weight 축이 항상 미스매치된다.
     */
    private fun missingQuadruplePairs(body: String, role: String): List<String> {
        val requiredPairs = listOf("line-height" to "line-height", "font-weight" to "weight", "letter-spacing" to "tracking")
        return requiredPairs.filter { (property, varSuffix) ->
            !body.contains("$property: var(--md-sys-typescale-$role-$varSuffix)")
        }.map { it.first }
    }

    /**
     * [rule] 이 다음 3분기 중 위반이면 메시지를, 정상이면 `null` 을 반환한다.
     *
     * 1. font-size 가 typescale var → 그 var 가 참조하는 role 그대로 line-height/font-weight/
     *    letter-spacing var 가 병기돼야 한다(**role backreference** — 다른 role 을 참조한 짝도
     *    위반). [OVERFLOW_WRAP_REQUIRED_CLASSES] 소속이면 `overflow-wrap: anywhere` 도 필수.
     *    [NOWRAP_MIRROR_CLASSES] 소속이면 그 대신 `white-space: nowrap` 이 필수다 — 두 집합은
     *    서로 배타적이라(같은 class 가 동시에 속하지 않는다) 한 class 에 대해 정확히 한 요구만
     *    발화한다(요구의 대체이지 단순 면제가 아니다).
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
        val missing = missingQuadruplePairs(rule.body, role)
        if (missing.isNotEmpty()) {
            return ".chrome-${rule.className}(role=$role) 이 quadruple 미완결 — 누락: ${missing.joinToString()}"
        }
        if (rule.className in OVERFLOW_WRAP_REQUIRED_CLASSES && !rule.body.contains("overflow-wrap: anywhere")) {
            return ".chrome-${rule.className} 가 overflow-wrap: anywhere 를 보유하지 않는다(고정 폭 텍스트 클래스의 " +
                "자연 줄바꿈 요구 대상)"
        }
        if (rule.className in NOWRAP_MIRROR_CLASSES && !rule.body.contains("white-space: nowrap")) {
            return ".chrome-${rule.className} 가 white-space: nowrap 를 보유하지 않는다(실 앱 단일 줄 전제를 미러하는 " +
                "nowrap 예외 대상 — overflow-wrap 요구가 이 요구로 대체됐다)"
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

        // 밀도별 재-emit 5사본 균일성 — 총량 110·집합 22종만으로는 한 class 4사본 + 다른 class
        // 6사본 같은 밀도 emit 붕괴가 무음 통과한다.
        val copiesPerClass = fontSizeRules.groupingBy { it.className }.eachCount()
        val nonUniform = copiesPerClass.filterValues { it != DesignPreviewProfile.DISPLAY_PROFILES.size }
        assertWithMessage("밀도별 사본 수가 5가 아닌 class 가 있다(밀도 emit 붕괴): $nonUniform")
            .that(nonUniform).isEmpty()
    }

    /**
     * 축A 우주 완결성 — 선택자 형태와 무관하게 `.chrome-` 토큰을 가진 CSS 규칙 전수를 광폭
     * 정규식으로 독립 산출하고, 그중 font-size/font-weight 를 보유한 규칙 집합이 [universe]
     * 유도 결과와 정확히 같음을 확인한다.
     *
     * [chromeCssRules] 는 식별자 문자 클래스 기반이라 콜론 결합자(`:first-child` 등)가 붙은
     * 선택자를 구조적으로 배제한다. 그 배제가 무해하다는 사실(배제된 규칙에 타이포 선언이
     * 없다)이 이 테스트로 상시 확인되지 않으면, 그 계열에 font 선언이 생기는 순간 3분기 봉쇄를
     * 통째로 우회하는 탈출 채널이 된다.
     */
    @Test
    fun `축A 우주 완결성 — 선택자 형태 무관 chrome 규칙 중 타이포 선언 보유 집합이 유도 우주와 정확히 같다`() {
        val broadRules = allCssRuleBlocks(committedHtml).filter { (selector, body) ->
            selector.contains(".chrome-") &&
                (body.contains("font-size") || body.contains("font-weight"))
        }

        assertWithMessage("광폭 유도 결과가 비었다 — 완결성 검사가 vacuous 하다")
            .that(broadRules).isNotEmpty()
        val escaped = broadRules.map { it.first }.toSet()
            .minus(universe.map { ".chrome-${it.className}" }.toSet())
        assertWithMessage(
            "선택자 형태 무관 타이포 보유 chrome 규칙 수(${broadRules.size})가 유도 우주 크기" +
                "(${universe.size})와 다르다 — 우주 밖으로 탈출한 선택자: $escaped"
        ).that(broadRules).hasSize(universe.size)
    }

    @Test
    fun `축A 짝 게이트 — font-size 또는 font-weight 보유 chrome 규칙 전건이 3분기 판정을 위반 없이 통과한다`() {
        val violations = universe.mapNotNull { rule -> ruleViolation(rule)?.let { "$it (className=${rule.className})" } }
        assertWithMessage("축A 짝 게이트 위반 ${violations.size}건:\n${violations.take(20).joinToString("\n")}")
            .that(violations).isEmpty()
    }

    @Test
    fun `축A overflow-wrap 총량 — 필수 11종 x 5밀도 = 55 규칙이 overflow-wrap anywhere 를 보유한다`() {
        val overflowWrapRules = universe.filter { it.body.contains("overflow-wrap: anywhere") }
        assertWithMessage("overflow-wrap: anywhere 보유 규칙 수가 11종 x 5밀도(55) 와 다르다")
            .that(overflowWrapRules).hasSize(55)
        val overflowWrapClasses = overflowWrapRules.map { it.className }.toSet()
        assertWithMessage("overflow-wrap 보유 class 집합이 OVERFLOW_WRAP_REQUIRED_CLASSES(11종) 와 다르다")
            .that(overflowWrapClasses).isEqualTo(OVERFLOW_WRAP_REQUIRED_CLASSES)
    }

    /**
     * nowrap 미러 예외 4종(card-meta/textfield/dropdown/shape-btn) — 실 앱이 이 4종에서
     * `maxLines=1`/`singleLine=true`/hug-content 로 애초에 줄바꿈을 만들지 않아, `overflow-wrap:
     * anywhere`(브라우저 자연 줄바꿈 유도) 요구가 좁은 폭에서 실제로 줄바꿈을 일으켜 그 전제와
     * 어긋났다. 이 축은 요구가 **소거**됐는지가 아니라 **대체**됐는지를 검증한다 — 총량 축(20건)과
     * 집합 축(class 4종 정확 일치) 모두 확인해, overflow-wrap 축(위 테스트)에서 빠진 4종이 그냥
     * 무요구로 남지 않고 `white-space: nowrap` 요구로 갈아탔음을 담보한다.
     */
    @Test
    fun `축A nowrap 미러 총량 — 예외 4종 x 5밀도 = 20 규칙이 white-space nowrap 를 보유한다`() {
        // 우주 전체를 body 로 거른다 — class 스코프를 먼저 씌우면 등재되지 않은 다른 class 가
        // nowrap 을 획득하는 누수 방향을 원리적으로 검출하지 못한다(짝을 이루는 overflow-wrap
        // 축과 동일한 대칭 형태).
        val nowrapRules = universe.filter { it.body.contains("white-space: nowrap") }
        assertWithMessage("white-space: nowrap 보유 규칙 수가 nowrap 미러 4종 x 5밀도(20) 와 다르다")
            .that(nowrapRules).hasSize(20)
        val nowrapClasses = nowrapRules.map { it.className }.toSet()
        assertWithMessage("white-space: nowrap 보유 class 집합이 NOWRAP_MIRROR_CLASSES(4종) 와 다르다")
            .that(nowrapClasses).isEqualTo(NOWRAP_MIRROR_CLASSES)
    }

    /**
     * 자기검증 RED — [NOWRAP_MIRROR_CLASSES] 소속 규칙에서 `white-space: nowrap` 을 제거하면
     * [varBranchViolation] 의 nowrap 분기가 실제로 검출하는지 확인한다(대체 요구가 무음으로
     * 통과하지 않음을 담보).
     */
    @Test
    fun `자기검증 RED — card-meta 규칙에서 white-space nowrap 을 제거하면 nowrap 미러 판정이 검출한다`() {
        val normal = universe.first { it.className == "card-meta" }
        assertWithMessage("사전조건 — card-meta 규칙은 정상 상태에서 위반이 없어야 한다").that(ruleViolation(normal)).isNull()

        val corrupted = normal.copy(body = normal.body.replace("white-space: nowrap; ", ""))
        // 검출 주체까지 특정한다 — non-null 만 보면 nowrap 이 아닌 다른 분기(짝 결손 등)가
        // 잡아도 통과하는 약한 오라클이 된다.
        assertWithMessage("white-space: nowrap 제거 위장 주입에도 ruleViolation 이 위반을 검출하지 못했다(자기검증 실패)")
            .that(ruleViolation(corrupted)).contains("white-space: nowrap 를 보유하지 않는다")
    }

    @Test
    fun `축A 면제 — dialog-title dialog-text 는 line-height 선언 실재 + OVERLAYS 스테이지 소속을 기계 검증한다`() {
        for ((className, exemption) in OVERFLOW_WRAP_EXEMPT) {
            val bodies = chromeCssRules(committedHtml).filter { it.className == className }.map { it.body }
            assertWithMessage("면제 대상 .chrome-$className 의 커밋본 규칙이 0건이다(vacuous)").that(bodies).isNotEmpty()
            assertWithMessage("면제 사유 '$className' 검증 실패(line-height 축 + confinement 축 모두 verify 가 담보) — ${exemption.reason}")
                .that(exemption.verify(committedHtml)).isTrue()
        }
    }

    /**
     * 자기검증 RED — [OVERFLOW_WRAP_EXEMPT] 의 `verify` 가 line-height 축을 실제로 담보하는지
     * 확인한다(호출부가 별도로 재확인하지 않아도 `verify` 단독으로 이 축의 결손을 잡아야 한다).
     */
    @Test
    fun `자기검증 RED — dialog-title 규칙에서 line-height 를 제거하면 면제 verify 가 line-height 축을 검출한다`() {
        // confinement 축은 참으로 고정(OVERLAYS 섹션 안에 실 인스턴스 존재)하고 line-height 축만
        // 결손시켜, verify 가 confinement 축 우연 실패가 아니라 line-height 축 자체를 검출함을
        // 증명한다.
        val fabricated = "<style>.chrome-dialog-title { font-size: var(--md-sys-typescale-title-small-size); " +
            "font-weight: 400; }</style>" +
            "<section class=\"stage stage--group-overlays\"><div class=\"chrome-dialog-title\">Title</div></section>"

        assertWithMessage("사전조건 — confinement 축은 참이어야 한다(그래야 line-height 축 단독 실패를 증명한다)")
            .that(classInstancesConfinedToOverlaysStage(fabricated, "dialog-title")).isTrue()
        assertWithMessage("line-height 미선언 위장 주입에도 exemption.verify 가 검출하지 못했다(자기검증 실패)")
            .that(OVERFLOW_WRAP_EXEMPT.getValue("dialog-title").verify(fabricated)).isFalse()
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

    // ===== 축 B — 인라인 attr 전수 (D79=B, 우주 D80=A) =====

    private val inlineFontSizeAttrs: List<String> by lazy { chromeInlineFontSizeStyles(committedHtml) }

    /**
     * [attrBody] ([style="..."] 내부 텍스트, 축 A [ChromeCssRule.body] 와 동형의 판정 대상)가
     * 축 B 2분기 중 위반이면 메시지를, 정상이면 `null` 을 반환한다. 판정 폭은 축 A var 분기와
     * 동일(quadruple)이나 role 은 클래스 대응표가 아니라 인라인 font-size var 자체에서 직접
     * 읽는다 — 인라인 재정의는 className 자체가 role 을 규정하지 않기 때문(D79=B).
     */
    private fun inlineViolation(attrBody: String): String? {
        val varRole = VAR_FONT_SIZE_ROLE.find(attrBody)?.groupValues?.get(1)
        return when {
            varRole != null -> {
                val missing = missingQuadruplePairs(attrBody, varRole)
                if (missing.isNotEmpty()) {
                    "인라인 font-size var(role=$varRole) 이 quadruple 미완결 — 누락: ${missing.joinToString()} (style=$attrBody)"
                } else {
                    null
                }
            }
            LITERAL_PX_FONT_SIZE.containsMatchIn(attrBody) ->
                if (!LITERAL_LINE_HEIGHT_ONE.containsMatchIn(attrBody)) {
                    "인라인 px 리터럴 font-size 가 line-height: 1 을 보유하지 않는다(D78=A x D79=B, style=$attrBody)"
                } else {
                    null
                }
            else -> "인라인 font-size 판정 2분기 어디에도 속하지 않는다(var 도 px 리터럴도 아니다) — style=$attrBody"
        }
    }

    /**
     * cmap 부재 심볼·이모지의 SVG 전환 후 축 B 리터럴 pin(**190**, 이전 260 에서 축소) — 실측
     * 재유도 값이다. 인라인 px 리터럴 190건 = ⓐ 도형 grid 중 cmap **보유** 5종(―/○/→/△/T,
     * 각 30건 = 150 — "사각형"(▭) 만 cmap 부재라 SVG 전환 대상이었고 나머지 5종은 텍스트
     * 존치) + ⓑ HOME BIUS 서식 토글 아이콘 근사(B/I/U/S, 각 10건 = 40 — 순 라틴 문자라 cmap
     * 무관 SVG 전환 대상 아님). 리터럴 260 중 이번에 전환된 것은 ▭(30)·📄(10)·Library 카드
     * `⋮` 아이콘 인라인 override(30) = 70 뿐이었다(260−190=70, 위 ⓐⓑ 190건과 정확히 상보).
     * **의미 있는 불변식은 총량 0 이 아니라 "전환 대상 14종의 리터럴 잔존 0"** 이므로 별도
     * 축으로 이를 직접 확인한다(아래).
     */
    @Test
    fun `축B 우주 구조 유도 — chrome 스테이지 인라인 font-size 500건이 var 310(role별 표) 과 px 리터럴 190 으로 정확히 분해된다`() {
        assertWithMessage("chrome 스테이지(D80=A 우주) 인라인 font-size 전수가 500 과 다르다")
            .that(inlineFontSizeAttrs).hasSize(500)

        val varAttrs = inlineFontSizeAttrs.filter { VAR_FONT_SIZE_ROLE.containsMatchIn(it) }
        val literalAttrs = inlineFontSizeAttrs.filter { LITERAL_PX_FONT_SIZE.containsMatchIn(it) }
        assertWithMessage("인라인 var font-size 수가 310 과 다르다").that(varAttrs).hasSize(310)
        assertWithMessage("인라인 px 리터럴 font-size 수가 190 과 다르다").that(literalAttrs).hasSize(190)
        assertWithMessage("var+px 분해 합이 우주 전체와 다르다(판정 2분기 밖 잔여 존재)")
            .that(varAttrs.size + literalAttrs.size).isEqualTo(inlineFontSizeAttrs.size)

        val roleCounts = varAttrs.mapNotNull { VAR_FONT_SIZE_ROLE.find(it)?.groupValues?.get(1) }
            .groupingBy { it }.eachCount()
        assertWithMessage("role별 인라인 var font-size 분포가 기대 표와 다르다 — 실측: $roleCounts")
            .that(roleCounts).isEqualTo(INLINE_VAR_ROLE_PIN)
    }

    /**
     * 축B 리터럴 190 이 어느 host element 에 붙어있는지(class 유무·이름)로 3집합 분해한다 —
     * 위 "인라인 px 리터럴 190" 총량 pin 만으로는 세 집합 사이에서 인스턴스가 재배분돼도(예:
     * 도형 grid 5건이 icon-btn 으로 오기재) 총량이 그대로면 무음 통과한다. 이 축은 총량을 host
     * element 단위로 재분해해 그 재배분을 잡는다.
     *
     * - **무클래스(150)** — 도형 grid 중 cmap 보유 5종(`class` 속성 자체가 없는 `<div>`).
     * - **`chrome-icon-btn`(40)** — HOME BIUS 서식 토글 아이콘 근사(B/I/U/S).
     * - **`chrome-empty-icon`(0)** — Library 빈 상태 아이콘은 SVG 로 렌더돼 문자 `font-size` 가
     *   붙을 대상 자체가 없다(0 자체가 "SVG 렌더가 유지되고 있다"는 실측 확정 — 문자 폴백이
     *   되돌아오면 이 셀이 즉시 0 을 벗어난다).
     */
    @Test
    fun `축B 리터럴 190 이 무클래스 150 + icon-btn 40 + empty-icon 0 세 집합으로 정확히 분해된다`() {
        val instances = literalInlineFontSizeHostInstances(committedHtml)
        assertWithMessage("축B 리터럴 host census 추출 우주가 리터럴 축 pin(190)과 다르다 — 추출이 무음 실패했을 수 있다")
            .that(instances).hasSize(190)

        val noClass = instances.filter { it.className == null }
        val iconBtn = instances.filter { it.className == "chrome-icon-btn" }
        val emptyIcon = instances.filter { it.className == "chrome-empty-icon" }
        val uncategorized = instances - noClass.toSet() - iconBtn.toSet() - emptyIcon.toSet()

        assertWithMessage("무클래스(도형 grid 5종) 인스턴스 수가 150 과 다르다").that(noClass).hasSize(150)
        assertWithMessage("chrome-icon-btn(BIUS) 인스턴스 수가 40 과 다르다").that(iconBtn).hasSize(40)
        assertWithMessage(
            "chrome-empty-icon 인스턴스 수가 0 과 다르다 — G8 SVG 전환 이후 문자 font-size 가 잔존/재유입했다"
        ).that(emptyIcon).isEmpty()
        assertWithMessage("3집합 밖 잔여 인스턴스가 있다 — census 분해가 190 전건을 덮지 못한다: $uncategorized")
            .that(uncategorized).isEmpty()
    }

    /**
     * 자기검증 RED — `chrome-empty-icon` host 에 리터럴 px font-size 를 위장 주입하면 3집합
     * 분해가 `empty-icon` 셀 0 pin 을 통해 그 재유입을 검출하는지 확인한다.
     */
    @Test
    fun `자기검증 RED — chrome-empty-icon 에 리터럴 px font-size 를 위장 주입하면 3집합 분해가 검출한다`() {
        val fabricated = "<section class=\"stage stage--group-library\">" +
            "<div class=\"chrome-empty-icon\" style=\"font-size: 80.00px; line-height: 1\">📁</div>" +
            "</section>"
        val instances = literalInlineFontSizeHostInstances(fabricated)
        assertWithMessage("위장 주입이 host census 추출에서 검출되지 않았다 — 게이트가 vacuous 하다")
            .that(instances.count { it.className == "chrome-empty-icon" }).isEqualTo(1)
    }

    /**
     * 총량 190 이 vacuous 축으로 남지 않도록, "전환 대상 14종의 리터럴 잔존 0"을 직접
     * 단언한다 — [DesignPreviewSubsetCmapCoverageGateTest] 가 검증하는 cmap 폐쇄와 별개로, 이
     * 축은 **인라인 font-size 리터럴 style 안에** 전환 대상 글리프 문자가 남아있지 않은지
     * 확인한다(신규 px 리터럴 인라인 진입 시 즉시 RED).
     */
    @Test
    fun `전환 대상 14종 글리프는 인라인 px 리터럴 style 안에 잔존하지 않는다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val literalSiblingTexts = literalStyleSiblingTexts(html)

        // vacuity 가드 — 마크업 형태가 바뀌어 추출이 무음 실패하면 residue 는 늘 빈 리스트가
        // 되어 이 축이 GREEN 을 가장한다. 추출 우주 크기를 리터럴 축 pin 과 결속한다.
        assertWithMessage("인라인 px 리터럴 추출 우주가 리터럴 축 pin(190)과 다르다 — 추출이 무음 실패했을 수 있다")
            .that(literalSiblingTexts).hasSize(190)

        val residue = convertedGlyphResidue(literalSiblingTexts)
        assertWithMessage("전환 대상 글리프가 인라인 px 리터럴 텍스트로 잔존함: $residue")
            .that(residue)
            .isEmpty()
    }

    /** 자기검증 RED — 전환 대상 글리프를 인라인 px 리터럴 텍스트로 위장 주입하면 검출되는지 확인한다. */
    @Test
    fun `자기검증 RED — 전환 대상 글리프를 인라인 px 리터럴로 위장 주입하면 잔존 판정이 검출한다`() {
        val forgedTexts = literalStyleSiblingTexts(
            """<div style="font-size: 18.00px; line-height: 1">${CONVERTED_GLYPHS.first()}</div>"""
        )
        assertWithMessage("위장 주입 마크업에서 추출이 되지 않았다 — 추출 술어가 실 형태와 어긋난다")
            .that(forgedTexts).isNotEmpty()
        assertWithMessage("위장 주입 글리프가 잔존 판정에서 검출되지 않았다 — 축이 vacuous 하다")
            .that(convertedGlyphResidue(forgedTexts)).hasSize(1)
    }

    /** 인라인 px 리터럴 font-size style attr 바로 뒤의 텍스트 노드 전수 — 판정 우주 유도. */
    private fun literalStyleSiblingTexts(html: String): List<String> =
        Regex("""style="([^"]*font-size:\s*[0-9.]+px[^"]*)">([^<]*)""")
            .findAll(html)
            .map { it.groupValues[2] }
            .toList()

    /** 전환 대상 글리프가 남아 있는 텍스트만 골라낸다 — 실 테스트와 자기검증이 공유한다. */
    private fun convertedGlyphResidue(texts: List<String>): List<String> =
        texts.filter { text -> CONVERTED_GLYPHS.any { it in text } }

    @Test
    fun `축B 짝 게이트 — chrome 스테이지 인라인 font-size 전건이 var quadruple 또는 px line-height1 판정을 위반 없이 통과한다`() {
        val violations = inlineFontSizeAttrs.mapNotNull { inlineViolation(it) }
        assertWithMessage("축B 짝 게이트 위반 ${violations.size}건:\n${violations.take(20).joinToString("\n")}")
            .that(violations).isEmpty()
    }

    @Test
    fun `자기검증 RED — 인라인 var attr 에서 tracking var 를 제거하면 축B 판정이 검출한다`() {
        val normal = inlineFontSizeAttrs.first { VAR_FONT_SIZE_ROLE.find(it)?.groupValues?.get(1) == "body-small" }
        assertWithMessage("사전조건 — body-small 인라인 attr 는 정상 상태에서 위반이 없어야 한다")
            .that(inlineViolation(normal)).isNull()

        val corrupted = normal.replace(Regex("""letter-spacing: var\(--md-sys-typescale-body-small-tracking\); ?"""), "")
        assertWithMessage("tracking var 제거 위장 주입에도 inlineViolation 이 위반을 검출하지 못했다(자기검증 실패)")
            .that(inlineViolation(corrupted)).isNotNull()
    }

    @Test
    fun `자기검증 RED — 인라인 px 리터럴 attr 에서 line-height 1 을 제거하면 축B 판정이 검출한다`() {
        val normal = inlineFontSizeAttrs.first { LITERAL_PX_FONT_SIZE.containsMatchIn(it) }
        assertWithMessage("사전조건 — px 리터럴 인라인 attr 는 정상 상태에서 위반이 없어야 한다")
            .that(inlineViolation(normal)).isNull()

        val corrupted = normal.replace(Regex("""line-height:\s*1;\s*"""), "")
        assertWithMessage("line-height:1 제거 위장 주입에도 inlineViolation 이 위반을 검출하지 못했다(자기검증 실패)")
            .that(inlineViolation(corrupted)).isNotNull()
    }

    private companion object {
        /** `font-size: var(--md-sys-typescale-<role>-size)` 에서 role 을 뽑는다. */
        val VAR_FONT_SIZE_ROLE = Regex("""font-size:\s*var\(--md-sys-typescale-([a-z-]+)-size\)""")

        /** `line-height: 1` 또는 `line-height: 1;` — 소수점 변형(1.0 등) 없이 정수 1 단독. */
        /**
         * `line-height: 1` 단독 선언 — 뒤따르는 숫자·소수점을 배제해 `line-height: 11` 류를
         * 정수 1 로 오판(false GREEN)하지 않고, 세미콜론 없이 규칙 말미에 오는 선언도 포섭한다.
         */
        val LITERAL_LINE_HEIGHT_ONE = Regex("""line-height:\s*1(?![0-9.])\s*(?:[;}]|$)""")

        /** SVG 전환 대상 14종(cmap 부재) — 이 문자들이 인라인 px 리터럴 텍스트로 남으면 회귀다. */
        val CONVERTED_GLYPHS = listOf(
            "⋮", "↶", "↷", "▾", "⊞", "🖼", "⛶", "▭", "✕", "✏", "🖌", "🖍", "🗑", "📄"
        )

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
         * overflow-wrap 요구 우주(var role 표 17종) 밖의 dialog-title/dialog-text — 산문 사유만이
         * 아니라 기계 검증 술어([classInstancesConfinedToOverlaysStage]·[ruleBodyDeclaresLineHeight])를
         * 동반한다. `DesignPreviewGeometryEngineTextRoleCoverageGateTest` 의 13건 확장이 이
         * 술어 체계를 그대로 소비한다(공용 헬퍼, 중복 구현 금지). [NOWRAP_MIRROR_CLASSES] 와 달리
         * 이 2종은 대체 요구(nowrap)도 없는 **순수 면제** — OVERLAYS 다이얼로그는 고정 폭 배치가
         * 아니라 콘텐츠에 맞춰 넓어지는 카드라 줄바꿈 정책 자체가 판정 대상 밖이다.
         */
        /**
         * [reason] 이 주장하는 두 사실(line-height 기선언 + OVERLAYS 스테이지 전용 소속) 모두를
         * `verify` 람다 한 곳에서 담보한다 — 이전에는 confinement 만 `verify` 가 보고 line-height
         * 축은 호출부(테스트)가 별도로 단언했는데, `MachineVerifiedExemption` 객체를 다른 호출부가
         * 재사용하면 그 별도 단언이 함께 따라오지 않아 사유의 절반이 무음으로 미검증 상태가 될 수
         * 있었다. `reason` 이 주장하는 사실 전부를 `verify` 하나가 담보해야 재사용 지점에서도
         * 드리프트가 새지 않는다.
         */
        private fun lineHeightAndConfinedToOverlays(html: String, className: String): Boolean {
            val bodies = chromeCssRules(html).filter { it.className == className }.map { it.body }
            return bodies.isNotEmpty() && bodies.all { ruleBodyDeclaresLineHeight(it) } &&
                classInstancesConfinedToOverlaysStage(html, className)
        }

        val OVERFLOW_WRAP_EXEMPT: Map<String, MachineVerifiedExemption> = mapOf(
            "dialog-title" to MachineVerifiedExemption(
                reason = "OVERLAYS 다이얼로그 제목 — line-height 기선언 + OVERLAYS 스테이지 전용 소속(overflow-wrap 요구 우주 밖)"
            ) { html -> lineHeightAndConfinedToOverlays(html, "dialog-title") },
            "dialog-text" to MachineVerifiedExemption(
                reason = "OVERLAYS 다이얼로그 본문 — line-height 기선언 + OVERLAYS 스테이지 전용 소속(overflow-wrap 요구 우주 밖)"
            ) { html -> lineHeightAndConfinedToOverlays(html, "dialog-text") }
        )

        /**
         * 실 앱이 `maxLines=1`/`singleLine=true`/hug-content 로 애초에 줄바꿈을 만들지 않는 4종
         * (card-meta — `LibraryItemCard.kt:242-244`·`:331-344` / textfield·dropdown —
         * `LayoutTab.kt:308-312`·`:366-370`·`:523-532` / shape-btn — `InsertTab.kt:722-742`).
         * `overflow-wrap: anywhere` 는 좁은 폭에서 브라우저 자연 줄바꿈을 실제로 일으켜 이
         * 1줄 전제와 어긋났으므로, 이 4종은 `overflow-wrap: anywhere` 요구 대신
         * `white-space: nowrap` 요구로 **대체**된다([varBranchViolation] nowrap 분기,
         * [OVERFLOW_WRAP_EXEMPT] 의 순수 면제와 구분 — 요구가 사라지는 게 아니라 다른 요구로
         * 갈아탄다).
         */
        val NOWRAP_MIRROR_CLASSES: Set<String> = setOf("card-meta", "textfield", "dropdown", "shape-btn")

        /**
         * `overflow-wrap: anywhere` 필수 11종(var role 표 17종 − [OVERFLOW_WRAP_EXEMPT] 2종 −
         * [NOWRAP_MIRROR_CLASSES] 4종) — 고정 인라인 width 절대 배치 텍스트 클래스 중 실 앱이
         * 1줄로 제한하지 않는 나머지(`.chrome-tab` 기보유 포함).
         */
        val OVERFLOW_WRAP_REQUIRED_CLASSES: Set<String> =
            ROLE_BY_VAR_CLASS.keys - OVERFLOW_WRAP_EXEMPT.keys - NOWRAP_MIRROR_CLASSES

        /**
         * 축 B role 별 인라인 var font-size 분포 pin — paired 3 사이트 실태(title-large 110 +
         * headline-small 10 = 120, 기 triple 이라 tracking·weight+tracking 만 증분) + unpaired
         * 190(label-small 120 세그먼트 `sizeOverride` + body-small 60 카드 크기·수정일 + body-medium
         * 10 빈 상태 부제). 합 310 — 실측 role 분포 자체가 이 표와 달라지면 우주 유도
         * 결함(신규/소실 인라인 var 사이트)이지 기대치 조정 대상이 아니다.
         */
        val INLINE_VAR_ROLE_PIN: Map<String, Int> = mapOf(
            "title-large" to 110,
            "label-small" to 120,
            "body-small" to 60,
            "headline-small" to 10,
            "body-medium" to 10
        )
    }
}

/** `.chrome-<className>` 규칙 블록 하나의 (class 명, 중괄호 내부 본문) — 밀도별로 개별 인스턴스다. */
/**
 * [html] 안의 CSS 규칙 블록 전수를 `(선택자, 본문)` 쌍으로 열거한다 — 선택자 형태(결합자·
 * pseudo-class·모디파이어)를 일절 가정하지 않는 광폭 유도다. [chromeCssRules] 의 식별자 기반
 * 유도가 무엇을 배제하는지 독립적으로 확인하는 완결성 검사에 쓴다.
 *
 * 정규식이 아니라 선형 문자 스캔이다 — 산출물에는 base64 폰트 data URI 같은 초대형 무-중괄호
 * 구간이 있어, `[^{}]+` 류 탐욕 매칭은 그 구간에서 2차 시간으로 퇴화한다.
 */
internal fun allCssRuleBlocks(html: String): List<Pair<String, String>> {
    val blocks = mutableListOf<Pair<String, String>>()
    var searchFrom = 0
    while (true) {
        val open = html.indexOf('{', searchFrom)
        if (open < 0) break
        val close = html.indexOf('}', open + 1)
        if (close < 0) break
        val body = html.substring(open + 1, close)
        if (!body.contains('{')) {
            val selectorStart = html.lastIndexOf('}', open).let { if (it < 0) 0 else it + 1 }
            blocks += html.substring(selectorStart, open).trim() to body
        }
        searchFrom = close + 1
    }
    return blocks
}

internal data class ChromeCssRule(val className: String, val body: String) {
    fun hasFontSizeOrWeight(): Boolean = body.contains("font-size") || body.contains("font-weight")
}

/**
 * `font-size: <숫자>px` px 리터럴(엔진 var 미소비 글리프 박스) — 클래스 규칙 짝 판정(축A)과
 * 인라인 host census(축B, [literalInlineFontSizeHostInstances])가 공유하는 단일 정의다.
 */
internal val LITERAL_PX_FONT_SIZE = Regex("""font-size:\s*[0-9.]+px""")

/**
 * [html] 에서 `.chrome-<class> { ... }` 규칙 블록 전수를 **블록 단위**(선택자 뒤 첫 `{` ~ 대응
 * `}`, 개행 포섭)로 추출한다 — 부정 문자 클래스 `[^}]*` 는 `.` 와 달리 DOTALL 옵션 없이도 개행을
 * 포함하므로, `.chrome-badge` 같은 다중 라인 emit 규칙도 라인 단위 파싱의 무음 탈락 없이 잡는다.
 * 식별자 문자 클래스는 영소문자·숫자·`-` 를 허용한다 — 숫자를 배제하면 `.chrome-badge-fs--200`
 * 계열처럼 숫자를 포함하는 class 규칙이 우주 밖으로 무음 탈락해, 그 계열에 나중에 font-size/
 * font-weight 가 붙어도 짝 게이트가 GREEN 을 유지한다. 콜론 결합자(`:first-child`)가 붙은
 * 선택자는 여전히 매치되지 않는다(콜론은 식별자 문자 클래스 밖) — 그 잔여는
 * `축A 우주 완결성` 테스트가 명시 예외로 pin 한다.
 */
internal fun chromeCssRules(html: String): List<ChromeCssRule> =
    Regex("""\.chrome-([a-z0-9-]+) \{([^}]*)}""")
        .findAll(html)
        .map { ChromeCssRule(className = it.groupValues[1], body = it.groupValues[2]) }
        .toList()

/**
 * [html] 안에서 chrome 스테이지 그룹 섹션([flatSectionSpans] 의 `className` 이 `stage--group-`
 * 을 포함하는 구간 — toolbar/library/overlays 3종, D80=A) 의 `font-size:` 보유 인라인
 * `style="..."` attr 값 전수를 추출한다. 토큰 갤러리 `.type-cell` 섹션(그룹 마커 미보유)과
 * 뷰어 표면(섹션 밖 마크업)은 이 필터로 자연 배제된다 — 손목록·별도 배제 로직이 아니라
 * 섹션 구조 자체가 우주 경계다.
 */
internal fun chromeInlineFontSizeStyles(html: String): List<String> =
    flatSectionSpans(html)
        .filter { it.className.contains("stage--group-") }
        .flatMap { span ->
            Regex("""style="([^"]*font-size:[^"]*)"""")
                .findAll(html.substring(span.range.first, span.range.last + 1))
                .map { it.groupValues[1] }
        }

/** 축B 리터럴 host census 셀 하나 — [className] 은 `class` 속성이 없으면 `null`. */
internal data class LiteralInlineFontSizeHostInstance(val className: String?, val style: String)

/**
 * [html] 의 chrome 스테이지 그룹 섹션 안에서, `style` 에 리터럴 px `font-size` 를 가진 태그
 * 전수를 그 태그의 `class` 속성(없으면 `null`)과 함께 추출한다 — [chromeInlineFontSizeStyles]
 * 와 같은 우주(섹션 필터 동일)를 다루지만, host element 의 `class` 유무·이름까지 함께 반환해
 * 총량 pin 뒤에 숨는 집합 간 재배분을 검출할 수 있게 한다.
 */
internal fun literalInlineFontSizeHostInstances(html: String): List<LiteralInlineFontSizeHostInstance> =
    flatSectionSpans(html)
        .filter { it.className.contains("stage--group-") }
        .flatMap { span ->
            val sectionText = html.substring(span.range.first, span.range.last + 1)
            Regex("""<(?:div|span)((?:\s+[a-z-]+="[^"]*")*)\s*>""")
                .findAll(sectionText)
                .mapNotNull { tag ->
                    val attrs = tag.groupValues[1]
                    val style = Regex("""style="([^"]*)"""").find(attrs)?.groupValues?.get(1) ?: return@mapNotNull null
                    if (!LITERAL_PX_FONT_SIZE.containsMatchIn(style)) return@mapNotNull null
                    val className = Regex("""class="([^"]*)"""").find(attrs)?.groupValues?.get(1)
                    LiteralInlineFontSizeHostInstance(className, style)
                }
        }
