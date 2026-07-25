package com.starpiece.docunote.presentation.compose.preview

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.mozilla.javascript.Context
import org.mozilla.javascript.Scriptable
import java.io.File

/**
 * 커밋본 `docs/design-preview/index.html` 에서 `<script id="geometry-engine">` 블록 텍스트를
 * byte 단위로 추출한다 — EN-1/EN-3/EN-4/EN-5/EN-6 게이트가 공유하는 단일 추출 경로다(추출
 * 로직 중복 제거, SSoT).
 */
internal object GeometryEngineBlockExtractor {

    /** 커밋본 전문을 읽는다 — [DesignPreviewGeneratorTest] 가 선행 실행되어 최신 상태임을 전제. */
    fun committedHtml(): String {
        val file = File(DesignPreviewFontEmbed.findRepoRoot(), "docs/design-preview/index.html")
        check(file.exists()) { "커밋본 index.html 이 없다 — DesignPreviewGeneratorTest 선행 실행 필요" }
        return file.readText(Charsets.UTF_8)
    }

    /** [html] 에서 `<script id="geometry-engine">` 블록 내부 텍스트만 잘라낸다(태그 자체는 제외). */
    fun extractEngineBlock(html: String = committedHtml()): String {
        val start = html.indexOf("<script id=\"geometry-engine\">")
        check(start >= 0) { "geometry-engine 스크립트 블록을 찾지 못했다" }
        val contentStart = html.indexOf('>', start) + 1
        val end = html.indexOf("</script>", contentStart)
        check(end >= 0) { "geometry-engine 스크립트 블록 종료를 찾지 못했다" }
        return html.substring(contentStart, end)
    }
}

@Serializable
internal data class JsRowText(val r: String, val l: String? = null)

/**
 * 행이 emit 한 패널-직속 자식 div 하나의 GEO 노출 — [RowElement.ordinal]([o])·
 * [RowElement.dyDp]([dy])·[RowElement.heightMode] 를 압축 문자열로 인코딩한 [m]("n"=`None`,
 * "r"=`Row`, "t:<role>"=`Text(role)`, "s"=`SwitchRowSpecial` — switchRow 4요소 전용, apply()
 * 가 별도 산식으로 처리하므로 이 문자열 자체를 소비하지 않는다)로 구성된다. [k]([RowRecord.kind])
 * 와 무관하게 **모든 행**이 자신이 등록한 요소 전수를 이 배열로 노출한다("(라) apply 전 요소
 * 전파"의 데이터 기반 — `addr`/`titleAddr`/`subAddr` 처럼 특정 kind 로 노출을 제한하지 않는다).
 */
@Serializable
internal data class JsElement(val o: Int, val dy: Double, val m: String)

/**
 * `n` 은 이 행이 emit 한 패널-직속 자식 div 총수([RowRecord.elements] 크기 그대로) — 성장
 * 여부·주소화 여부와 무관하게 실 DOM 등록 개수를 노출해, EN-4 가 GEO 등록 총량과 실 DOM 직속
 * 자식 총수를 대조할 수 있게 한다. `addr`(단일 요소 주소, -1 은 미주소)/`titleAddr`+`subAddr`
 * (switchRow 전용)는 positional order-manifest 서수 — `apply()` 가 `panelEl.children[addr]`
 * 로 직접 해석한다(EN-4/EN-6 이 소비하는 레거시 축소 노출). [els] 는 그 상위 집합 —
 * [RowRecord.elements] 전수를 kind 무관하게 노출하는 전 요소 노출이다(EN-8 이 소비).
 */
@Serializable
internal data class JsRow(
    val k: String,
    val g: Boolean,
    val c: String,
    val texts: List<JsRowText>,
    val minH: Double,
    val fix: Double,
    val gap: Double,
    val n: Int = 0,
    val addr: Int = -1,
    val titleAddr: Int = -1,
    val subAddr: Int = -1,
    val els: List<JsElement> = emptyList()
)

@Serializable
internal data class JsSection(
    val s: Double? = null,
    val mode: String,
    val pad: Double? = null,
    val centerY: Double? = null,
    val tabs: List<JsRow>? = null,
    val rows: List<JsRow>? = null
)

/** [JsRow.els] 의 원소별 `compute()` 산출 — [top]/[height]는 이미 `section.s` 로 스케일된 px, [o] 는 [JsElement.o] 그대로(주소 재해석 없이 바로 소비). [height] 는 `None` 모드 요소는 `null`("top 만 재기입"). */
@Serializable
internal data class JsComputedElement(val o: Int, val top: Double, val height: Double? = null)

@Serializable
internal data class JsComputedRow(
    val top: Double,
    val height: Double,
    val titleTop: Double? = null,
    val titleH: Double? = null,
    val subTop: Double? = null,
    val subH: Double? = null,
    val trackTop: Double? = null,
    val thumbTop: Double? = null,
    val els: List<JsComputedElement> = emptyList()
)

@Serializable
internal data class JsComputedSection(val bandH: Double? = null, val rows: List<JsComputedRow>)

/**
 * 커밋본에서 추출한 `geometry-engine` 블록을 Rhino 로 1회 평가하고, `GEO.sections`/
 * `DocunoteGeometryEngine.compute(fsToken)` 을 JVM 값(kotlinx.serialization 역직렬화)으로
 * 가교한다 — EN-1/EN-3/EN-4/EN-6 이 공유하는 추출→평가→역직렬화 경로다(중복 제거).
 *
 * `compute()` 만 호출한다 — `apply()` DOM 재기입은 이 브릿지의 대상이 아니다(EN 스위트
 * 전체의 공통 경계 — apply 의 라이브 DOM 정합은 브라우저 재열람이 1차 게이트다).
 */
internal class RhinoGeometryEngineBridge private constructor(
    private val context: Context,
    private val scope: Scriptable
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** `GEO.sections` 전문(밀도-major/변형-minor 순서, 60항목) — 최초 접근 시 1회만 evaluate. */
    val sections: List<JsSection> by lazy {
        val raw = context.evaluateString(scope, "JSON.stringify(GEO.sections);", "geo-sections", 1, null) as String
        json.decodeFromString(raw)
    }

    /** `DocunoteGeometryEngine.compute(fsToken)` 산출(섹션 순서, static 섹션은 `null`). */
    fun compute(fsToken: Int): List<JsComputedSection?> {
        val raw = context.evaluateString(
            scope,
            "JSON.stringify(DocunoteGeometryEngine.compute($fsToken));",
            "compute-call",
            1,
            null
        ) as String
        return json.decodeFromString(raw)
    }

    companion object {
        /**
         * [engineBlockText] 를 Rhino 컨텍스트에서 1회 평가한 뒤 [block] 을 실행하고 컨텍스트를
         * 정리한다 — interpreted 모드(`optimizationLevel = -1`)로 런타임 bytecode 생성을 피한다.
         */
        fun <T> withEngine(
            engineBlockText: String = GeometryEngineBlockExtractor.extractEngineBlock(),
            block: (RhinoGeometryEngineBridge) -> T
        ): T {
            val context = Context.enter()
            try {
                context.optimizationLevel = -1
                val scope = context.initStandardObjects()
                context.evaluateString(scope, engineBlockText, "geometry-engine-extract", 1, null)
                return block(RhinoGeometryEngineBridge(context, scope))
            } finally {
                Context.exit()
            }
        }
    }
}
