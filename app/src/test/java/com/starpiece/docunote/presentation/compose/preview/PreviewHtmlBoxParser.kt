package com.starpiece.docunote.presentation.compose.preview

/**
 * 프리뷰 산출물 HTML 문자열에서 positioned 박스 트리를 복원하는 hand-rolled tag-stack 파서
 * (의존성 0 — 외부 HTML 파싱 라이브러리를 쓰지 않는다).
 *
 * [parse] 는 전체 산출물 문자열에서 `<section class="stage...">...</section>` 스코프를 순서대로
 * 찾아 각 스코프만 파싱한다(뷰어 툴바·배너·문서 말미 스크립트는 콘텐츠 레이어가 아니므로 스코프
 * 밖). 태그 인식은 문자열 인덱스를 따라가는 정규식 순회이며 행 단위로 자르지 않는다 — 단일 행에
 * 여러 태그가 중첩된 subtree(예: appbar 안에 icon-btn 이 한 줄로 emit 되는 경우)도 정확히 처리된다.
 *
 * **허용 태그**: `div` / `span` / `h2` / `h3` / `svg` / `path` (+ void `<br>`). 이 집합 밖의
 * 태그나 형식 이상(닫는 태그 불일치, 기하 프로퍼티의 비 px 값 등)은 즉시 예외를 던진다 —
 * 관용적으로 건너뛰면 결함이 조용히 은폐된다. `svg`/`path` 는 인라인 좌표도 class 기하
 * 오버레이도 갖지 않아(SVG 아이콘은 항상 non-positioned) 항상 in-flow 로 분류돼
 * 투과한다 — 위치 판정에 영향을 주지 않고 부모 positioned 박스의 시각 콘텐츠로만 존재한다.
 *
 * **positioned 판별과 검출 완전성**: 박스는 (a) 인라인 `style` 에 `left`/`top`/`right` 중 하나라도
 * 있거나 (b) 자신의 class 중 하나가 호출자가 주입한 [BoxGeometry] 오버레이 테이블에 등재되어
 * 있으면 positioned 다. 그 외(in-flow) 박스는 좌표 검사 대상이 아니며 트리에 나타나지 않고
 * 투과한다 — 그 박스의 (손)자식 중 positioned 인 것들은 가장 가까운 positioned 조상에 직접
 * 귀속된다. **불변식**: 실제로 `position: absolute|relative` 를 갖는 콘텐츠 class 는 반드시
 * 인라인 좌표 또는 이 오버레이 테이블 중 하나로 검출 가능해야 한다 — 인라인 좌표 없이 CSS 로만
 * 위치를 지정하는 class 를 새로 추가할 때는 오버레이 테이블 등재가 선행 조건이다. 이를 어기면
 * 그 컨테이너는 in-flow 로 오분류되어 실 자식이 조상에게 조용히 오귀속되고(오프셋 누락), 실제
 * containment 위반이 false-green 으로 통과하는 표면이 생긴다.
 *
 * **근사 모델**: 오프셋 누적([Box.parentChain])은 부모의 border/padding 이 만드는 containing
 * block(padding box) 원점 이동을 무시하고 border-box 원점을 그대로 사용하는 근사다. 예컨대
 * `.chrome-segmented` 는 1.75px 테두리 + `overflow:hidden` 으로 세그먼트 합이 padding box 를
 * 의도적으로 초과·클리핑하는데, 엄밀 모델이면 이를 위반으로 오판한다. 근사 오차 상한은 중첩
 * 계층당 수 px 수준으로 프레임 여유·봉인 대상 결함 규모보다 훨씬 작다.
 */
object PreviewHtmlBoxParser {

    private val ALLOWED_TAGS = setOf("div", "span", "h2", "h3", "svg", "path")
    private const val VOID_TAG = "br"

    private val TAG_TOKEN = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9]*)([^>]*)>""")
    private val CLASS_ATTR = Regex("""class="([^"]*)"""")
    private val STYLE_ATTR = Regex("""style="([^"]*)"""")
    private val PX_VALUE = Regex("""^(-?[0-9]+(?:\.[0-9]+)?)px$""")

    private val SECTION_OPEN = Regex("""<section class="stage[^"]*"[^>]*>""")
    private const val SECTION_CLOSE = "</section>"
    private const val CHROME_MARKER = "<div class=\"viewer-chrome\">"

    private val GRID_REPEAT = Regex("""^repeat\((\d+),\s*(-?[0-9]+(?:\.[0-9]+)?)px\)$""")
    private val GRID_TRACK_TOKEN = Regex("""^(-?[0-9]+(?:\.[0-9]+)?)px$""")

    /**
     * 박스 하나의 좌표/치수(px, 미지정 축은 `null`). `left`/`top`/`right`/`width`/`height` 만
     * 인식하고 그 외 CSS 프로퍼티(`background` 등)는 기하 판단과 무관하므로 보유하지 않는다.
     */
    data class BoxGeometry(
        val left: Double? = null,
        val top: Double? = null,
        val right: Double? = null,
        val width: Double? = null,
        val height: Double? = null,
        val leftAuto: Boolean = false
    ) {
        /** `left:auto` 와 함께 `right` 가 지정된 우측-기준 배치(예: 카드 우상단 아이콘 버튼). */
        val isRightAnchored: Boolean get() = leftAuto && right != null

        /** [inline] 이 지정한 축만 override 하고 나머지는 [this](class 기하 테이블 제공값)를 유지한다. */
        internal fun overlaidBy(inline: BoxGeometry): BoxGeometry = BoxGeometry(
            left = inline.left ?: left,
            top = inline.top ?: top,
            right = inline.right ?: right,
            width = inline.width ?: width,
            height = inline.height ?: height,
            leftAuto = inline.leftAuto || leftAuto
        )

        companion object {
            val EMPTY = BoxGeometry()
        }
    }

    /**
     * 파싱된 positioned 박스 하나.
     *
     * [children] 은 DOM 상의 직계 자식이 아니라 **positioned 자식**이다 — 사이에 낀 in-flow
     * 래퍼는 몇 겹이든 투과되어 트리에 나타나지 않는다. [parentChain] 은 가장 가까운 positioned
     * 조상부터 스테이지 루트(프레임) 방향으로 나열한 조상 기하 목록(자신 제외, 스테이지
     * 직속이면 빈 목록)이다 — 조상 `left` 누적 합 + 자신 `left` 로 실효좌표를 트리 재순회 없이
     * 계산할 수 있다.
     */
    class Box(
        val tag: String,
        val classes: List<String>,
        val geometry: BoxGeometry,
        val children: List<Box>,
        val parentChain: List<BoxGeometry>
    ) {
        /** 자신과 모든 후손 positioned 박스를 평평하게 나열한다(총수 집계·전수 스캔에 사용). */
        fun flatten(): List<Box> = listOf(this) + children.flatMap { it.flatten() }
    }

    /** `<section class="stage...">` 스코프 하나의 파싱 결과. */
    data class StageBoxes(
        val stageIndex: Int,
        val isChrome: Boolean,
        val rootBoxes: List<Box>
    ) {
        /** [rootBoxes] 전체를 후손까지 평평하게 나열한다. */
        fun flatten(): List<Box> = rootBoxes.flatMap { it.flatten() }
    }

    /**
     * 전체 HTML 문자열에서 스테이지(섹션)별 박스 트리를 파싱한다.
     *
     * `<div class="viewer-chrome">` 마커 진입 이전에 시작하는 섹션은 갤러리([StageBoxes.isChrome]
     * = false), 이후는 chrome 목업(true)으로 분류한다(마커 부재 시 전건 false).
     *
     * @param classGeometry class 명 → 그 class 가 CSS 로 제공하는 기본 기하(positioned 판별·
     *   인라인 오버레이 기준값에 사용). 파서는 이 테이블을 소비만 할 뿐 어떤 class 가 positioned
     *   인지 스스로 판단하지 않는다(호출자가 실 CSS 근거로 채운 독립 리터럴 테이블 — SRP).
     */
    fun parse(html: String, classGeometry: Map<String, BoxGeometry> = emptyMap()): List<StageBoxes> {
        val chromeMarkerIndex = html.indexOf(CHROME_MARKER)
        val stages = mutableListOf<StageBoxes>()
        var searchFrom = 0
        var stageIndex = 0
        while (true) {
            val openMatch = SECTION_OPEN.find(html, searchFrom) ?: break
            val contentStart = openMatch.range.last + 1
            val closeIndex = html.indexOf(SECTION_CLOSE, contentStart)
            check(closeIndex >= 0) {
                "섹션 $stageIndex 의 닫는 </section> 을 찾을 수 없음 (open at ${openMatch.range.first})"
            }
            val content = html.substring(contentStart, closeIndex)
            val isChrome = chromeMarkerIndex >= 0 && openMatch.range.first > chromeMarkerIndex
            stages.add(StageBoxes(stageIndex, isChrome, parseBoxes(content, classGeometry)))
            stageIndex++
            searchFrom = closeIndex + SECTION_CLOSE.length
        }
        return stages
    }

    /**
     * HTML 조각(섹션 내부 콘텐츠 또는 그 자체로 완결된 태그 조각) 하나를 최상위 positioned
     * 박스 목록으로 파싱한다. [parse] 가 섹션별로 위임 호출하는 핵심 엔진이며, 파서 유닛 테스트가
     * 합성 스니펫을 직접 넣어 검증하는 지점이기도 하다.
     */
    fun parseBoxes(fragmentHtml: String, classGeometry: Map<String, BoxGeometry> = emptyMap()): List<Box> {
        // 현재 열려 있는 각 태그의 파싱 중간 상태 — geometry/positioned 여부는 여는 태그 시점에
        // 이미 확정되고(자신의 class/style 만으로 결정, 자식 유무 무관), children 은 자식이
        // 닫힐 때마다 채워진다.
        class OpenFrame(
            val tag: String,
            val classes: List<String>,
            val positioned: Boolean,
            val geometry: BoxGeometry,
            val parentChain: List<BoxGeometry>
        ) {
            val gathered = mutableListOf<Box>()
        }

        val root = OpenFrame(
            tag = "#fragment-root",
            classes = emptyList(),
            positioned = false,
            geometry = BoxGeometry.EMPTY,
            parentChain = emptyList()
        )
        val stack = ArrayDeque<OpenFrame>()
        stack.addLast(root)
        // 현재 열려 있는 positioned 조상의 기하 — outermost 가 앞, innermost(가장 최근 연) 가 뒤.
        val openPositionedGeometries = ArrayDeque<BoxGeometry>()

        for (match in TAG_TOKEN.findAll(fragmentHtml)) {
            val isClose = match.groupValues[1] == "/"
            val tagName = match.groupValues[2].lowercase()
            val attrs = match.groupValues[3]

            if (isClose) {
                check(stack.size > 1 && stack.last().tag == tagName) {
                    "닫는 태그 불일치: </$tagName> (열린 태그 스택: ${stack.map { it.tag }})"
                }
                val frame = stack.removeLast()
                if (frame.positioned) {
                    openPositionedGeometries.removeLast()
                }
                val contributed = if (frame.positioned) {
                    listOf(
                        Box(
                            tag = frame.tag,
                            classes = frame.classes,
                            geometry = frame.geometry,
                            children = frame.gathered,
                            parentChain = frame.parentChain
                        )
                    )
                } else {
                    frame.gathered
                }
                stack.last().gathered.addAll(contributed)
                continue
            }

            if (tagName == VOID_TAG) {
                continue // <br> — 투과, Box 미생성, 스택 조작 없음
            }
            check(tagName in ALLOWED_TAGS) {
                "허용되지 않은 태그: <$tagName> (허용 집합: $ALLOWED_TAGS ∪ {$VOID_TAG})"
            }

            val classes = extractClasses(attrs)
            val inlineGeometry = parseStyleGeometry(extractStyle(attrs))
            val classGeometries = classes.mapNotNull { classGeometry[it] }
            val overlaid = classGeometries
                .fold(BoxGeometry.EMPTY) { acc, table -> acc.overlaidBy(table) }
                .overlaidBy(inlineGeometry)
            val positioned = inlineGeometry.left != null || inlineGeometry.top != null ||
                inlineGeometry.right != null || inlineGeometry.leftAuto || classGeometries.isNotEmpty()
            val parentChain = if (openPositionedGeometries.isEmpty()) {
                emptyList()
            } else {
                openPositionedGeometries.asReversed().toList()
            }
            val frame = OpenFrame(tagName, classes, positioned, overlaid, parentChain)
            stack.addLast(frame)
            if (positioned) {
                openPositionedGeometries.addLast(overlaid)
            }
        }

        check(stack.size == 1) { "닫히지 않은 태그 존재: ${stack.drop(1).map { it.tag }}" }
        return root.gathered
    }

    private fun extractClasses(attrs: String): List<String> =
        CLASS_ATTR.find(attrs)?.groupValues?.get(1)
            ?.split(Regex("""\s+"""))
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

    private fun extractStyle(attrs: String): String =
        STYLE_ATTR.find(attrs)?.groupValues?.get(1) ?: ""

    private fun parseStyleGeometry(style: String): BoxGeometry {
        var left: Double? = null
        var top: Double? = null
        var right: Double? = null
        var width: Double? = null
        var height: Double? = null
        var leftAuto = false
        for (rawDecl in style.split(';')) {
            val decl = rawDecl.trim()
            if (decl.isEmpty()) continue
            val sep = decl.indexOf(':')
            check(sep >= 0) { "스타일 선언 형식 이상 — 콜론 없음: '$decl' (전체: '$style')" }
            val prop = decl.substring(0, sep).trim()
            val value = decl.substring(sep + 1).trim()
            when (prop) {
                "left" -> if (value == "auto") leftAuto = true else left = parsePx(prop, value, style)
                "top" -> top = parsePx(prop, value, style)
                "right" -> right = parsePx(prop, value, style)
                "width" -> width = parsePx(prop, value, style)
                "height" -> height = parsePx(prop, value, style)
                else -> Unit // 기하 외 프로퍼티(background 등)는 무시
            }
        }
        return BoxGeometry(left, top, right, width, height, leftAuto)
    }

    private fun parsePx(prop: String, value: String, styleForError: String): Double {
        val match = PX_VALUE.matchEntire(value)
            ?: error("기하 프로퍼티 '$prop' 의 값이 px 리터럴이 아님: '$value' (전체: '$styleForError')")
        return match.groupValues[1].toDouble()
    }

    /**
     * CSS `grid-template-columns` 트랙 목록의 전체 폭(px)을 [gapPx] 를 반영해 파생한다
     * (트랙 사이 간격 수 = 트랙 수 − 1, 표준 CSS grid `gap` 의미와 동일).
     *
     * `repeat(N, Wpx)` 형과 개별 px 트랙 열거(`"W1px W2px ..."`) 형만 허용한다. `1fr` 등 가변
     * 트랙이 하나라도 섞이면 폭을 파생할 수 없으므로 즉시 예외를 던진다 — 그런 컨테이너는
     * 호출자가 명시 `width` 를 별도로 제공해야 한다(조용한 근사값 산출 금지).
     *
     * 게이트는 이 함수의 결과만 소비할 뿐 스스로 기하 판단을 하지 않는다 — 이 함수 자체도
     * 문자열을 수치로 변환할 뿐 containment 여부를 판정하지 않는다.
     */
    fun deriveGridColumnsWidth(gridTemplateColumns: String, gapPx: Double): Double {
        val trimmed = gridTemplateColumns.trim()
        val repeatMatch = GRID_REPEAT.matchEntire(trimmed)
        if (repeatMatch != null) {
            val count = repeatMatch.groupValues[1].toInt()
            val cellWidth = repeatMatch.groupValues[2].toDouble()
            return count * cellWidth + (count - 1) * gapPx
        }
        val tokens = trimmed.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        check(tokens.isNotEmpty()) { "grid-template-columns 폭 파생 불가 — 빈 값: '$gridTemplateColumns'" }
        val widths = tokens.map { token ->
            GRID_TRACK_TOKEN.matchEntire(token)?.groupValues?.get(1)?.toDouble()
                ?: error(
                    "grid-template-columns 폭 파생 불가 — px 고정 폭이 아닌 트랙: '$token' " +
                        "(전체: '$gridTemplateColumns')"
                )
        }
        return widths.sum() + (widths.size - 1) * gapPx
    }
}
