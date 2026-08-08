package com.starpiece.docunote.presentation.compose.preview

import org.mozilla.javascript.Context
import org.mozilla.javascript.Scriptable

/**
 * [DomStubTreeParser] 가 만든 리터럴 DOM 트리를 Rhino 스코프에 최소 DOM 스텁으로 올리고, 그
 * 위에서 커밋 `geometry-engine` 블록의 `DocunoteGeometryEngine.apply(fsToken)` 을 실행하는
 * 하네스 — EN-8(`DesignPreviewGeometryEngineApplyStubGateTest`)이 소비한다.
 *
 * 스텁이 제공하는 DOM 표면은 `getElementsByClassName`(node 메서드 + `document` 위임)·
 * `children`(배열)·`style.top`/`style.height`/`style.lineHeight`(문자열 read/write)·
 * `hasOwnProperty`/expando 뿐이다 — 프로덕션 `apply()` 가 실제로 참조하는 표면과 정확히
 * 같다([EngineAllowlistScanner]
 * `ALLOWED_GENERIC_MEMBERS` 의 "apply() 전용 DOM 표면" 부분집합).
 *
 * **스텁은 브라우저 대리가 아니다** — CSSOM·레이아웃·이벤트 없이 이 좁은 표면만 흉내 낸다.
 * 봉인 범위는 `apply()` 의 순회·산술·복원 경로다 — 주소 서수가 가리키는 실 요소가 올바른지
 * (주소 해석 정합)는 이 하네스의 대상이 아니라 EN-4(fs=1.0 실 DOM 값 zip)가 담당한다.
 */
internal class DomStubApplyHarness private constructor(
    private val context: Context,
    private val scope: Scriptable
) {

    /** `DocunoteGeometryEngine.apply(fsToken)` 을 스텁 DOM 위에서 실행한다. */
    fun apply(fsToken: Int) {
        context.evaluateString(scope, "DocunoteGeometryEngine.apply($fsToken);", "dom-stub-apply", 1, null)
        Unit
    }

    /** [jsSource] 를 스텁 스코프에서 평가한다(반환값 무시 — 함수 정의 등 순수 문(statement) 실행용). */
    fun evaluate(jsSource: String) {
        context.evaluateString(scope, jsSource, "dom-stub-eval-stmt", 1, null)
        Unit
    }

    /**
     * [jsExpr] 을 스텁 스코프에서 평가해 문자열로 반환한다 — 결과가 문자열이 아니면 즉시
     * 예외(존재 여부·타입 오판을 조용히 덮지 않는다, 예: 요소가 없어 `undefined.style` 접근이
     * 에러가 아니라 값이 되어버리는 경우를 배제).
     */
    fun evalString(jsExpr: String): String {
        val result = context.evaluateString(scope, jsExpr, "dom-stub-eval", 1, null)
        return result as? String
            ?: error("dom-stub-eval 결과가 String 이 아니다: '$jsExpr' -> $result (${result?.let { it::class.java.name } ?: "null"})")
    }

    companion object {
        private fun jsStrLit(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

        private fun nodeLiteral(node: DomStubTreeParser.DomStubNode, sb: StringBuilder) {
            sb.append("{cls:[")
            node.classes.forEachIndexed { index, c ->
                if (index > 0) sb.append(',')
                sb.append(jsStrLit(c))
            }
            sb.append("],style:{top:").append(jsStrLit(node.styleTop))
            sb.append(",height:").append(jsStrLit(node.styleHeight))
            sb.append(",lineHeight:").append(jsStrLit(node.styleLineHeight))
            sb.append("},children:[")
            node.children.forEachIndexed { index, child ->
                if (index > 0) sb.append(',')
                nodeLiteral(child, sb)
            }
            sb.append("]}")
        }

        /**
         * [root] 리터럴 + `getElementsByClassName` 노드 메서드([GEC], `this.children` 기준
         * 후손 전수 탐색 — 클래스 토큰 정확 일치) + `document.getElementsByClassName` 위임
         * (`__domRoot` 의 자식들을 그 시작점으로 삼는다, `document` 자신은 노드가 아니므로
         * 별도 위임 함수) 를 정의하는 setup 스크립트.
         */
        private fun domSetupScript(root: DomStubTreeParser.DomStubNode): String {
            val literal = StringBuilder()
            nodeLiteral(root, literal)
            return """
                function GEC(cls) {
                  var result = [];
                  function walk(children) {
                    var i, c, k, has;
                    for (i = 0; i < children.length; i++) {
                      c = children[i];
                      has = false;
                      for (k = 0; k < c.cls.length; k++) { if (c.cls[k] === cls) { has = true; break; } }
                      if (has) { result.push(c); }
                      walk(c.children);
                    }
                  }
                  walk(this.children);
                  return result;
                }
                function decorate(node) {
                  node.getElementsByClassName = GEC;
                  var i;
                  for (i = 0; i < node.children.length; i++) { decorate(node.children[i]); }
                }
                var __domRoot = $literal;
                decorate(__domRoot);
                var document = { getElementsByClassName: function(cls) { return GEC.call(__domRoot, cls); } };
            """.trimIndent()
        }

        /**
         * [root] 로 스텁 DOM 을 세우고 [engineBlockText] 를 이어 평가한 뒤 [block] 을 실행하고
         * 컨텍스트를 정리한다 — [RhinoGeometryEngineBridge.withEngine] 과 동형의 lifecycle
         * (interpreted 모드, 종료 시 `Context.exit()`).
         */
        fun <T> withStub(
            root: DomStubTreeParser.DomStubNode,
            engineBlockText: String = GeometryEngineBlockExtractor.extractEngineBlock(),
            block: (DomStubApplyHarness) -> T
        ): T {
            val context = Context.enter()
            try {
                context.optimizationLevel = -1
                val scope = context.initStandardObjects()
                context.evaluateString(scope, domSetupScript(root), "dom-stub-setup", 1, null)
                context.evaluateString(scope, engineBlockText, "geometry-engine-extract", 1, null)
                return block(DomStubApplyHarness(context, scope))
            } finally {
                Context.exit()
            }
        }
    }
}
