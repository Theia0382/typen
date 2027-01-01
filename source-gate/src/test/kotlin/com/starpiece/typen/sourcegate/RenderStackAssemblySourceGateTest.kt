package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 렌더 스택 조립 단일성 게이트 — 생산 코드에서 렌더 그래프 부품을 생성하는 자리가 조립 함수 파일
 * (`RenderStackAssembler`) 하나뿐이고, 세 매체(편집 화면 · PDF 내보내기 · 썸네일 생성)가 모두 그 조립 함수를 부르는가를
 * 소스 구조로 본다.
 *
 * 조립이 한 곳이면 매체마다 다른 sub-renderer 구성이 생길 자리가 없다 — 매체 사이 구성 동등성을 값으로 비교하는 대신
 * 구성이 갈릴 수 있는 자리 자체가 없음을 고정한다. 세 매체의 줄바꿈 사슬이 같은지는
 * `CrossMediaLayoutChainGuardTest` 가 실조립으로 본다.
 *
 * # 판정
 *
 * - **생성 자리 하나**: 주석을 걷은 main 소스에서 조립 토큰의 생성 호출형(`X(` · 후행 람다 `X {` · 생성자
 *   참조 `::X`, 선언 `class X(` · import 줄 제외)이나 렌더 인터페이스를 즉석 구현하는 익명 객체(`object : I`)를 가진 파일
 *   집합이 조립 함수 파일 하나와 같다. 조립 토큰 = 렌더 인터페이스 구현 클래스(main 선언에서 뽑는다 — 상위 타입 목록의 어느
 *   자리에 렌더 인터페이스가 있든 새 렌더러 구현이 생기면 자동으로 들어온다) + 측정 사슬(`LayoutEngineImpl` ·
 *   `AndroidTextMeasurement` · `LineBreaker` · `PaintPool.measurement(`) + 렌더 스택(`RenderStack` — 생성자가 `internal` 이어도 같은
 *   Gradle 모듈 안에서는 막히지 않으므로 여기서 본다)
 * - **소비 결선**: PDF 내보내기 · 썸네일 생성이 `assembleIsolated(` 를, 편집 스코프가 앱 수명 비트맵 캐시를 넘기는
 *   `assemble(document, imageBitmapCache)` 를 부른다
 * - **재-layout 문서**: 조립 함수가 렌더러를 만들기 전에 문서를 다시 레이아웃해 그 결과를 돌려주고, 편집 스코프가 디스크의 원본이
 *   아니라 그 문서를 넘긴다. 어긋나면 화면이 다른 엔진의 배치를 그린다
 *
 * 대조 leg 가 판정식의 공허함을 막는다 — 스캔 파일 수 하한, 뽑은 구현 클래스 집합이 알려진 7개를 포함, 각 토큰이 조립
 * 함수 파일에서 실제로 잡힘, 주석 · 선언 표본은 잡지 않음.
 */
class RenderStackAssemblySourceGateTest {

    private val mainSources: Map<String, String> by lazy {
        RepositorySources.repository.run { mainKotlin().associate { packagePathOf(it) to stripKotlinComments(it.readText()) } }
    }

    /** main 선언에서 뽑은 렌더 인터페이스 구현 클래스 이름. */
    private val rendererImplementations: Set<String> by lazy {
        mainSources.values.flatMap { code -> RENDERER_IMPLEMENTATION.findAll(code).map { it.groupValues[1] }.toList() }.toSet()
    }

    private val constructionTokens: List<Regex> by lazy {
        (rendererImplementations + MEASUREMENT_CHAIN_CLASSES + RENDER_STACK_CLASS).map(::constructionOf) + PAINT_POOL_MEASUREMENT
    }

    @Test
    fun `스캔 범위가 비어 있지 않다`() {
        assertWithMessage("main 소스 스캔 파일 수").that(mainSources.size).isAtLeast(MIN_SCANNED_FILES)
    }

    @Test
    fun `렌더 부품을 생성하는 생산 파일은 조립 함수 파일 하나다`() {
        val constructingFiles = mainSources
            .filterValues { code -> constructionTokens.any { it.containsMatchIn(code) } || ANONYMOUS_RENDERER.containsMatchIn(code) }
            .keys
        assertWithMessage(
            "렌더 부품 생성 호출을 가진 생산 파일 — 조립 함수 밖에서 렌더 그래프를 조립하면 매체마다 구성이 갈릴 수 있다"
        ).that(constructingFiles).containsExactly(ASSEMBLER_FILE)
    }

    @Test
    fun `PDF 내보내기와 썸네일 생성은 격리 조립을 부른다`() {
        listOf(PDF_EXPORTER_FILE, THUMBNAIL_GENERATOR_FILE).forEach { file ->
            assertWithMessage("$file 의 격리 조립 호출")
                .that(mainSources.getValue(file)).containsMatch(ASSEMBLE_ISOLATED_CALL.pattern)
        }
    }

    @Test
    fun `편집 스코프는 앱 수명 비트맵 캐시를 넘겨 조립한다`() {
        assertWithMessage("$VIEW_MODEL_MODULE_FILE 의 조립 호출")
            .that(mainSources.getValue(VIEW_MODEL_MODULE_FILE)).containsMatch(EDITOR_ASSEMBLE_CALL.pattern)
    }

    @Test
    fun `조립 함수는 수식의 폰트 정체를 줄바꿈기와 레이아웃 엔진에 · 수식 렌더러를 텍스트 렌더러에 넘기고 DI 가 둘을 준다`() {
        val assemblerCode = mainSources.getValue(ASSEMBLER_FILE)
        assertWithMessage("$ASSEMBLER_FILE 의 줄바꿈기 생성 — 수식 저장 결과의 유효 판정 폰트")
            .that(assemblerCode).containsMatch(LINE_BREAKER_WITH_FORMULA_FONTS.pattern)
        assertWithMessage("$ASSEMBLER_FILE 의 레이아웃 엔진 생성 — 줄 안 X 기하의 수식 폭에 쓰는 폰트")
            .that(assemblerCode).containsMatch(LAYOUT_ENGINE_WITH_FORMULA_FONTS.pattern)
        assertWithMessage("$ASSEMBLER_FILE 의 텍스트 렌더러 생성 — 수식 segment 를 그리는 렌더러")
            .that(assemblerCode).containsMatch(TEXT_RENDERER_WITH_FORMULA_RENDERER.pattern)
        val diCode = mainSources.getValue(PRESENTATION_MODULE_FILE)
        assertWithMessage("$PRESENTATION_MODULE_FILE 의 조립기 등록").that(diCode).containsMatch(DI_ASSEMBLER_FORMULA_ARGS.pattern)
    }

    /**
     * 렌더 스택 조립 함수가 `layoutEngine.layoutDocument(document)` 산출을 렌더러 생성보다 먼저 만들어
     * `RenderStack(document = ...)` 로 반환하고, `ViewModelModule` EditorDependencies scoped factory 가 그 조립 산출의
     * 문서를 `EditorDependencies(document = ...)` 로 넘기는 결선.
     */
    @Test
    fun `조립 함수는 재-layout 문서를 만들어 돌려주고 편집 스코프가 그것을 넘긴다`() {
        val assemblerCode = mainSources.getValue(ASSEMBLER_FILE)
        val viewModelModuleCode = mainSources.getValue(VIEW_MODEL_MODULE_FILE)
        val relayout = Regex("""val\s+laidOutDocument\s*=\s*layoutEngine\.layoutDocument\(\s*document\s*\)""")
            .find(assemblerCode)
        assertWithMessage(
            "RenderStackAssembler 소스에서 layoutEngine.layoutDocument(document) 호출을 찾지 못했다 —" +
                " 조립 함수가 재-layout 산출을 만들지 않는다"
        ).that(relayout).isNotNull()

        val firstRendererConstruction = Regex(
            """\b(?:TextRendererImpl\s*\{|(?:HandwritingRenderer|ShapeRendererImpl|ImageRendererImpl|BackgroundRendererImpl|""" +
                """DefaultPageRenderer|RenderingPipelineImpl)\s*\()"""
        ).find(assemblerCode)
        assertWithMessage("RenderStackAssembler 소스에서 렌더러 생성을 찾지 못했다")
            .that(firstRendererConstruction).isNotNull()
        assertWithMessage(
            "재-layout 이 렌더러 생성보다 뒤에 있다 — 렌더러를 조립하기 전에 렌더 대상 문서를 확정해야 한다"
        ).that(relayout!!.range.first).isLessThan(firstRendererConstruction!!.range.first)

        assertWithMessage(
            "RenderStackAssembler 소스에서 RenderStack(document = laidOutDocument, 결선을 찾지 못했다 — 재-layout" +
                " 산출을 만들어도 스택이 입력 document 를 그대로 반환하면 그 산출은 폐기된 계산이다"
        )
            .that(assemblerCode)
            .containsMatch("""RenderStack\(\s*document\s*=\s*laidOutDocument\s*,""")

        assertWithMessage(
            "ViewModelModule 소스에서 EditorDependencies(document = stack.document, 결선을 찾지 못했다 —" +
                " 조립 산출의 재-layout 문서를 버리고 디스크 원본 document 를 넘기면 화면이 다른 엔진의 chain 을 그린다"
        )
            .that(viewModelModuleCode)
            .containsMatch("""EditorDependencies\(\s*document\s*=\s*stack\.document\s*,""")
    }

    @Test
    fun `대조 - 뽑은 렌더러 구현은 알려진 일곱 클래스를 포함한다`() {
        assertWithMessage("main 선언에서 뽑은 렌더 인터페이스 구현 클래스")
            .that(rendererImplementations).containsAtLeastElementsIn(KNOWN_RENDERER_IMPLEMENTATIONS)
    }

    @Test
    fun `대조 - 모든 조립 토큰이 조립 함수 파일에서 잡힌다`() {
        val assemblerCode = mainSources.getValue(ASSEMBLER_FILE)
        val unmatched = constructionTokens.filterNot { it.containsMatchIn(assemblerCode) }.map { it.pattern }
        assertWithMessage("조립 함수 파일에서 잡히지 않은 토큰 — 토큰 정규식이 공허하거나 조립이 빠졌다")
            .that(unmatched).isEmpty()
    }

    @Test
    fun `대조 - 판정식은 생성 호출형만 잡고 선언 · 주석 · import 는 잡지 않는다`() {
        val token = constructionOf("ShapeRendererImpl")
        assertThat(token.containsMatchIn("val shapeRenderer = ShapeRendererImpl()")).isTrue()
        assertThat(constructionOf("TextRendererImpl").containsMatchIn("val t = TextRendererImpl { dpi -> pool(dpi) }")).isTrue()
        assertThat(token.containsMatchIn("class ShapeRendererImpl : ShapeRenderer {")).isFalse()
        assertThat(constructionOf("LayoutEngineImpl").containsMatchIn("class LayoutEngineImpl(\n    val x: Int\n)")).isFalse()
        assertThat(token.containsMatchIn("import com.starpiece.typen.core.rendering.shape.rendering.ShapeRendererImpl\n")).isFalse()
        assertThat(token.containsMatchIn(stripKotlinComments("/** [ShapeRendererImpl()] 예시 */ val y = 1"))).isFalse()
        assertThat(token.containsMatchIn("val s: ShapeRendererImpl = get()")).isFalse()
        assertThat(token.containsMatchIn("val s = com.starpiece.typen.core.rendering.shape.rendering.ShapeRendererImpl()")).isTrue()
        assertThat(token.containsMatchIn("factoryOf(::ShapeRendererImpl)")).isTrue()
        assertThat(token.containsMatchIn("val k = ShapeRendererImpl::class")).isFalse()
        assertThat(ANONYMOUS_RENDERER.containsMatchIn("val r = object : ShapeRenderer {")).isTrue()
        assertThat(ANONYMOUS_RENDERER.containsMatchIn("companion object : Foo {")).isFalse()
        assertThat(ANONYMOUS_RENDERER.containsMatchIn("object Renderers : Foo, ShapeRenderer {")).isFalse()
        assertThat(constructionOf(RENDER_STACK_CLASS).containsMatchIn("return RenderStack(document = laidOutDocument,")).isTrue()
        assertThat(constructionOf(RENDER_STACK_CLASS).containsMatchIn("class RenderStack internal constructor(")).isFalse()
        assertThat(constructionOf(RENDER_STACK_CLASS).containsMatchIn("val stack: RenderStack = assembler.assemble(document)")).isFalse()
        assertThat(PAINT_POOL_MEASUREMENT.containsMatchIn("PaintPool.measurement(fontResolver)")).isTrue()
        assertThat(PAINT_POOL_MEASUREMENT.containsMatchIn(stripKotlinComments("// PaintPool.measurement(x)\n"))).isFalse()
        assertThat(RENDERER_IMPLEMENTATION.find("class Foo(\n    val a: Int,\n) : TextRenderer {")?.groupValues?.get(1)).isEqualTo("Foo")
        assertThat(RENDERER_IMPLEMENTATION.find("class Bar : StrokeRenderer {")?.groupValues?.get(1)).isEqualTo("Bar")
        assertThat(RENDERER_IMPLEMENTATION.find("class Baz : Base(), ImageRenderer {")?.groupValues?.get(1)).isEqualTo("Baz")
        assertThat(RENDERER_IMPLEMENTATION.find("class Qux(val r: TextRenderer) : Foo {")).isNull()
        assertThat(
            RENDERER_IMPLEMENTATION.findAll("class Plain : Foo\nclass Quux : TextRenderer {").map { it.groupValues[1] }.toList()
        ).containsExactly("Quux")
    }

    private companion object {
        /** 스캔 파일 수 하한 — 실측(약 480)의 여유. 범위가 통째로 비는 공허 통과만 막는다. */
        const val MIN_SCANNED_FILES = 200

        const val ASSEMBLER_FILE = "core/rendering/assembly/RenderStackAssembler.kt"
        const val PDF_EXPORTER_FILE = "presentation/export/PdfExporterImpl.kt"
        const val THUMBNAIL_GENERATOR_FILE = "presentation/library/thumbnail/CanvasThumbnailGenerator.kt"
        const val VIEW_MODEL_MODULE_FILE = "di/ViewModelModule.kt"

        /** 렌더 sub-renderer · 페이지 렌더러 · 파이프라인 인터페이스. */
        val RENDERER_INTERFACES = listOf(
            "TextRenderer", "StrokeRenderer", "ShapeRenderer", "ImageRenderer",
            "BackgroundRenderer", "PageRenderer", "RenderingPipeline",
        )

        val RENDERER_INTERFACE_ALTERNATION = RENDERER_INTERFACES.joinToString("|")

        /**
         * 렌더 인터페이스를 구현하는 클래스 선언 — 한 줄 `class X : I {`, 다중 줄 생성자 뒤 `) : I {`, 상위 타입 목록의 뒤 자리
         * `class X : Base(), I {` 모두. 상위 타입 목록은 한 줄 안에서만 읽어 다음 선언으로 넘어가지 않는다.
         */
        val RENDERER_IMPLEMENTATION = Regex(
            """\bclass\s+(\w+)\s*(?:\((?:[^()]|\([^()]*\))*\))?\s*:\s*(?:[^{}\n=]*?[\s,])?(?:$RENDERER_INTERFACE_ALTERNATION)\b"""
        )

        /** 렌더 인터페이스를 즉석 구현하는 익명 객체 — 구현 클래스 없이 렌더 부품을 만드는 형태. */
        val ANONYMOUS_RENDERER = Regex("""\bobject\s*:\s*(?:[^{}\n=]*?[\s,])?(?:$RENDERER_INTERFACE_ALTERNATION)\b""")

        val KNOWN_RENDERER_IMPLEMENTATIONS = listOf(
            "TextRendererImpl", "HandwritingRenderer", "ShapeRendererImpl", "ImageRendererImpl",
            "BackgroundRendererImpl", "DefaultPageRenderer", "RenderingPipelineImpl",
        )

        val MEASUREMENT_CHAIN_CLASSES = listOf("LayoutEngineImpl", "AndroidTextMeasurement", "LineBreaker")

        /** 조립 산출 — 렌더 대상 문서와 렌더 부품 묶음. 조립 함수 밖에서 만들면 조립을 우회한다. */
        const val RENDER_STACK_CLASS = "RenderStack"

        val PAINT_POOL_MEASUREMENT = Regex("""\bPaintPool\.measurement\(""")

        const val PRESENTATION_MODULE_FILE = "di/PresentationModule.kt"

        val LINE_BREAKER_WITH_FORMULA_FONTS = Regex("""LineBreaker\(\s*textMeasurement\s*,\s*formulaFonts\s*\)""")
        val LAYOUT_ENGINE_WITH_FORMULA_FONTS = Regex("""(?s)LayoutEngineImpl\(.*?\bformulaFonts\s*=\s*formulaFonts\b""")
        val TEXT_RENDERER_WITH_FORMULA_RENDERER = Regex("""TextRendererImpl\(.*\bformulaRenderer\s*=\s*formulaRenderer\s*\)""")
        val DI_ASSEMBLER_FORMULA_ARGS = Regex("""(?s)RenderStackAssembler\(.*?formulaFonts\s*=\s*get\(\)\s*,\s*formulaRenderer\s*=\s*get\(\)""")

        val ASSEMBLE_ISOLATED_CALL = Regex("""\.assembleIsolated\(\s*document\s*\)""")
        val EDITOR_ASSEMBLE_CALL = Regex("""get<RenderStackAssembler>\(\)\.assemble\(\s*document\s*,\s*imageBitmapCache\s*\)""")

        /** 클래스 `name` 의 생성 호출형과 생성자 참조(`::X`) — 선언(`class X`) · import · 타입 표기 · `X::class` 는 잡지 않는다. */
        fun constructionOf(name: String): Regex = Regex("""(?<!class\s)(?<!\w)$name\s*[({]|::$name\b""")
    }
}
