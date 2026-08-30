package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mozilla.javascript.Context

/**
 * 세션 선행 유닛 게이트 (3) — RV-4′ 형제 결속 함수(`findRv4EmptySiblings`)를 스니펫
 * 원문에서 그대로 잘라 Rhino 로 실행하고, 합성 DOM 스텁 fixture(교란 `.chrome-value` 선행 배치
 * 포함)에서 올바른 title/sub 를 잡는지 대조한다.
 *
 * fixture 는 `nextElementSibling`/`classList.contains` 만 흉내 낸 최소 리터럴 노드 체인이다 —
 * [DomStubApplyHarness] 의 `getElementsByClassName`/`children` 스텁과는 다른 표면(형제 탐색
 * 전용)이라 이 파일 안에서 직접 구성한다. decoy 는 icon 보다 앞선(icon 에서 순방향으로는 도달할
 * 수 없는) 형제로 두어, 옛 구현(`stage.querySelector('.chrome-value')` 첫 매치)이 오결속했을
 * 위치에 실제로 아무 것도 없어도 결과가 옳음을 형제 순회의 구조 자체로 증명한다.
 */
class RvCaptureSnippetRv4SiblingBindingGateTest {

    /** icon 을 시작점으로 [chain] 순서의 형제 노드를 연결하고, decoy 는 icon 보다 앞에 둔다. */
    private val fixtureSetupScript = """
        function mkNode(id, cls) {
          return { id: id, classes: [cls], nextElementSibling: null, classList: null };
        }
        function attachClassList(node) {
          node.classList = { contains: function (c) { return node.classes.indexOf(c) >= 0; } };
        }
        var decoy = mkNode('decoy', 'chrome-value');
        var icon = mkNode('icon', 'chrome-empty-icon');
        var noiseA = mkNode('noiseA', 'chrome-other');
        var realTitle = mkNode('realTitle', 'chrome-value');
        var noiseB = mkNode('noiseB', 'chrome-other');
        var realSub = mkNode('realSub', 'chrome-sublabel');
        decoy.nextElementSibling = icon;
        icon.nextElementSibling = noiseA;
        noiseA.nextElementSibling = realTitle;
        realTitle.nextElementSibling = noiseB;
        noiseB.nextElementSibling = realSub;
        [decoy, icon, noiseA, realTitle, noiseB, realSub].forEach(attachClassList);
    """.trimIndent()

    private fun evalBound(expr: String): String {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            val scope = context.initStandardObjects()
            context.evaluateString(scope, RvCaptureSnippetSource.extractPureFunctionsBlock(), "rv-pure-block", 1, null)
            context.evaluateString(scope, fixtureSetupScript, "rv4-fixture-setup", 1, null)
            val result = context.evaluateString(scope, expr, "rv4-fixture-call", 1, null)
            return result as? String
                ?: error("평가 결과가 String 이 아니다: $expr -> $result")
        } finally {
            Context.exit()
        }
    }

    @Test
    fun `icon 다음 형제 순서로 실제 title 을 잡는다(중간 무관 형제 건너뜀)`() {
        val titleId = evalBound(
            "var bound = findRv4EmptySiblings(icon); (bound.title ? bound.title.id : 'null');"
        )
        assertThat(titleId).isEqualTo("realTitle")
    }

    @Test
    fun `icon 다음 형제 순서로 실제 sub 를 잡는다(중간 무관 형제 건너뜀)`() {
        val subId = evalBound(
            "var bound = findRv4EmptySiblings(icon); (bound.sub ? bound.sub.id : 'null');"
        )
        assertThat(subId).isEqualTo("realSub")
    }

    @Test
    fun `icon 보다 앞선 decoy chrome-value 는 결속되지 않는다`() {
        val titleId = evalBound(
            "var bound = findRv4EmptySiblings(icon); (bound.title ? bound.title.id : 'null');"
        )
        assertThat(titleId).isNotEqualTo("decoy")
    }

    @Test
    fun `icon 이 없으면 title sub 모두 null 이다`() {
        val titleId = evalBound("var bound = findRv4EmptySiblings(null); (bound.title ? bound.title.id : 'null');")
        val subId = evalBound("var bound = findRv4EmptySiblings(null); (bound.sub ? bound.sub.id : 'null');")
        assertThat(titleId).isEqualTo("null")
        assertThat(subId).isEqualTo("null")
    }
}
