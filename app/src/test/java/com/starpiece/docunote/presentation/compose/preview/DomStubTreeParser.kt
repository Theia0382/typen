package com.starpiece.docunote.presentation.compose.preview

/**
 * 커밋 산출물 `<body>` 마크업 전체를 리터럴 DOM 트리로 파싱하는 범용 tag-stack 파서 — EN-8
 * (`DesignPreviewGeometryEngineApplyStubGateTest`)의 Rhino DOM 스텁 재현이 소비한다.
 *
 * [PreviewHtmlBoxParser] 와의 차이: 저 파서는 positioned 박스만 골라 담고 in-flow 래퍼를
 * 투과시키지만(containment 판정용 근사), 이 파서는 **문서에 등장하는 태그를 하나도 빠짐없이
 * 실 DOM 자식 순서 그대로** 보존한다 — `apply()` 의 `panelEl.children[ord]` positional 주소
 * 해석이 실 브라우저 DOM 과 동일한 자식 개수·순서를 전제하므로, in-flow 래퍼를 투과시키면
 * 서수가 실제 자식 인덱스와 어긋난다. `<br>` 도 자식 없는 element 노드로 트리에 남긴다 —
 * 실 브라우저 `Element.children` 은 `<br>` 를 포함하므로, 폐기하면 그 뒤 형제들의 스텁 서수가
 * 브라우저 서수와 어긋난 채 GREEN 이 되는 seam 이 생긴다.
 *
 * 스타일 속성에서는 `top`/`height`/`line-height` 세 프로퍼티의 원문 문자열만 뽑는다(다른
 * 프로퍼티는 apply() 왕복 복원의 대상이 아니다) — 값을 px 숫자로 파싱하지 않고 원문 그대로
 * 보존해, 스텁의 `style.top`/`style.height`/`style.lineHeight` 문자열 round-trip 이 커밋
 * 파일의 실제 표기(`"12.00px"` 등)를 그대로 되돌리는지 검증할 수 있게 한다(`line-height` 는
 * 다중 줄 잉크 인라인 기입의 캐시/복원 대상 — 정적 커밋 리터럴에 없으면 빈 문자열이다).
 *
 * `svg`/`path` 는 self-closing 없이 항상 명시 종료 태그(`<path ...></path>`)로 emit 된다는
 * 전제로 취급한다 — 이 파서의 태그 토큰 정규식은 `/>` 자기 종료를 인식하지 않으므로(여는
 * 태그로 push 후 대응하는 닫는 태그를 요구), self-closing 을 허용하는 대신 생성기가 항상
 * 명시 종료 태그를 emit 하는 쪽을 택했다(SVG 아이콘 전환의 파서 우주 증설 선택).
 */
internal object DomStubTreeParser {

    /** 커밋 산출물 `<body>` 마크업에 실제 등장하는 태그 전수 — 이 집합 밖 태그는 형식 이상으로 간주해 즉시 예외를 던진다. */
    private val ALLOWED_TAGS = setOf("body", "div", "span", "h2", "h3", "p", "button", "section", "svg", "path")
    private const val VOID_TAG = "br"

    private val TAG_TOKEN = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9]*)([^>]*)>""")
    private val CLASS_ATTR = Regex("""class="([^"]*)"""")
    private val STYLE_ATTR = Regex("""style="([^"]*)"""")

    /** DOM 스텁 노드 하나 — [classes] 는 순서 무관 토큰 집합, [children] 은 문서 순서 그대로다. */
    data class DomStubNode(
        val tag: String,
        val classes: List<String>,
        val styleTop: String,
        val styleHeight: String,
        val styleLineHeight: String,
        val children: List<DomStubNode>
    )

    /**
     * [html] 전체에서 `<body>` 마크업을 잘라 파싱한다. `<script`/`<style` 태그는 시각 DOM
     * 구조가 아니므로(`<body>` 안에서도 `<script id="geometry-engine">` 블록이 `</body>` 직전에
     * 온다) 첫 `<script` 등장 지점에서 마크업을 끊는다 — 그 뒤로는 파싱 대상이 아니다.
     */
    fun parseBody(html: String): DomStubNode {
        val bodyOpenEnd = html.indexOf("<body>").let {
            check(it >= 0) { "<body> 태그를 찾지 못했다" }
            it + "<body>".length
        }
        val scriptStart = html.indexOf("<script", bodyOpenEnd).let {
            if (it < 0) html.length else it
        }
        val markup = html.substring(bodyOpenEnd, scriptStart)
        val children = parseFragment(markup)
        return DomStubNode(
            tag = "body", classes = emptyList(), styleTop = "", styleHeight = "", styleLineHeight = "",
            children = children
        )
    }

    /** [fragmentHtml] 하나를 최상위 [DomStubNode] 목록으로 파싱한다(positioned 필터 없음). */
    fun parseFragment(fragmentHtml: String): List<DomStubNode> {
        class OpenFrame(
            val tag: String,
            val classes: List<String>,
            val styleTop: String,
            val styleHeight: String,
            val styleLineHeight: String
        ) {
            val gathered = mutableListOf<DomStubNode>()
        }

        val root = OpenFrame(
            tag = "#fragment-root", classes = emptyList(), styleTop = "", styleHeight = "", styleLineHeight = ""
        )
        val stack = ArrayDeque<OpenFrame>()
        stack.addLast(root)

        for (match in TAG_TOKEN.findAll(fragmentHtml)) {
            val isClose = match.groupValues[1] == "/"
            val tagName = match.groupValues[2].lowercase()
            val attrs = match.groupValues[3]

            if (isClose) {
                check(stack.size > 1 && stack.last().tag == tagName) {
                    "닫는 태그 불일치: </$tagName> (열린 태그 스택: ${stack.map { it.tag }})"
                }
                val frame = stack.removeLast()
                stack.last().gathered += DomStubNode(
                    tag = frame.tag,
                    classes = frame.classes,
                    styleTop = frame.styleTop,
                    styleHeight = frame.styleHeight,
                    styleLineHeight = frame.styleLineHeight,
                    children = frame.gathered
                )
                continue
            }

            if (tagName == VOID_TAG) {
                // <br> — void element: 자식 없는 노드로 즉시 적재(닫는 태그·스택 조작 없음).
                // 실 브라우저 Element.children 과 동일한 서수 공간을 유지하기 위해 폐기하지 않는다.
                stack.last().gathered += DomStubNode(
                    tag = VOID_TAG, classes = emptyList(), styleTop = "", styleHeight = "", styleLineHeight = "",
                    children = emptyList()
                )
                continue
            }

            check(tagName in ALLOWED_TAGS) {
                "허용되지 않은 태그: <$tagName> (허용 집합: $ALLOWED_TAGS ∪ {$VOID_TAG})"
            }

            val classes = extractClasses(attrs)
            val style = extractStyle(attrs)
            stack.addLast(
                OpenFrame(
                    tagName,
                    classes,
                    extractStyleProp(style, "top"),
                    extractStyleProp(style, "height"),
                    extractStyleProp(style, "line-height")
                )
            )
        }

        check(stack.size == 1) { "닫히지 않은 태그 존재: ${stack.drop(1).map { it.tag }}" }
        return root.gathered
    }

    private fun extractClasses(attrs: String): List<String> =
        CLASS_ATTR.find(attrs)?.groupValues?.get(1)
            ?.split(Regex("""\s+"""))
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

    private fun extractStyle(attrs: String): String = STYLE_ATTR.find(attrs)?.groupValues?.get(1) ?: ""

    /** [style] 선언 목록에서 [prop] 값 원문(단위 포함, 예: `"12.00px"`)만 뽑는다 — 없으면 빈 문자열(실 DOM 부재 표현과 동일). */
    private fun extractStyleProp(style: String, prop: String): String {
        for (rawDecl in style.split(';')) {
            val decl = rawDecl.trim()
            if (decl.isEmpty()) continue
            val sep = decl.indexOf(':')
            check(sep >= 0) { "스타일 선언 형식 이상 — 콜론 없음: '$decl' (전체: '$style')" }
            if (decl.substring(0, sep).trim() == prop) return decl.substring(sep + 1).trim()
        }
        return ""
    }
}
