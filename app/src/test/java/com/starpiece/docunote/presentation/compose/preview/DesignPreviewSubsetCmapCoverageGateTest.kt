package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * 커밋 `docs/design-preview/index.html` `.stage` 서브트리가 실제로 쓰는 문자 전수가 커밋
 * 서브셋 폰트의 cmap(사이드카 `docs/design-preview/fonts/subset-cmap.txt` 경유, 라벨 파일
 * 신뢰 금지)에 포함되는지 검증한다.
 *
 * **사이드카 형식**: `face=<regular|bold>` 행 다음 `sha256=<hex>` 행, 그 뒤로 그 면의
 * 코드포인트를 4자리 이상 대문자 hex 로 1행 1항 나열한다. 두 면을 순서대로 반복한다.
 * fonttools(`fontTools.ttLib.TTFont.getBestCmap()`)로 커밋 woff2 를 직접 읽어 산출한
 * 손전사 자산이다(폰트 자산 예외 지위 — `preview-contract.md` C5 절, `pyftsubset` 계열
 * 수동 절차와 동형).
 *
 * **네 축 전건**:
 * - **축①** — regular/bold 각 면에 대해 각각 census ⊆ (그 면의 cmap ∪ [FALLBACK_ALLOWLIST]).
 * - **축②** — regular/bold 면별 코드포인트 목록 2개의 동일성(면간 동일성) + 면별 SHA-256 을
 *   커밋 woff2 실 바이트의 `MessageDigest` 해시와 대조(재추출 후 사이드카 미갱신·스테일
 *   상위집합의 통과 누수 봉쇄).
 * - **축③** — 서브셋 패밀리('Noto Sans KR')를 지정하는 모든 선언(규칙 선택자 + 인라인 attr)의
 *   적용 대상이 `.stage` 서브트리 안임을 구조 단언한다. 인라인 `font-family: var(--md-sys-
 *   typescale-*-font)` 선언 30건이 `.stage` 밖으로 새지 않는지, `@font-face` 를 제외한 나머지
 *   `font-family: 'Noto Sans KR'` 선언이 `.stage` 규칙 하나뿐인지 확인한다.
 * - 위장 주입(자기검증 RED) — 네 축 각각의 판정 로직이 실제로 위반을 검출하는지 확인한다.
 *
 * **[FALLBACK_ALLOWLIST]**: 현재 공집합이다 — `.stage` 우주 문자 전수가 커밋 서브셋 cmap 에
 * 빠짐없이 포함된 상태다. 이 상수는 신규 진입 즉시 RED 인 폐쇄 allowlist 지위를 갖는다
 * (denylist 아님) — census 밖 문자가 새로 생기면 사유와 함께 이 목록에 등재하고, 서브셋
 * 재추출로 소거하는 것이 목표다.
 */
class DesignPreviewSubsetCmapCoverageGateTest {

    private val repoRoot: File by lazy { DesignPreviewFontEmbed.findRepoRoot() }
    private val indexHtml: String by lazy { File(repoRoot, INDEX_HTML_PATH).readText(Charsets.UTF_8) }
    private val sidecarText: String by lazy { File(repoRoot, SIDECAR_PATH).readText(Charsets.UTF_8) }
    private val faces: Map<String, FaceCmap> by lazy { parseSidecar(sidecarText) }

    // ========== 축① : census ⊆ (사이드카 cmap ∪ FALLBACK_ALLOWLIST), 면별 각각 ==========

    @Test
    fun `축① census가 regular 면 cmap 및 허용목록 안에 있다`() {
        assertMissing("regular")
    }

    @Test
    fun `축① census가 bold 면 cmap 및 허용목록 안에 있다`() {
        assertMissing("bold")
    }

    private fun assertMissing(face: String) {
        val census = DesignPreviewSubsetCensus.stageCodePoints(indexHtml)
        val missing = missingFor(census, face)
        assertWithMessage(
            "cmap 우주 폐쇄 위반($face) — 사이드카 cmap 과 FALLBACK_ALLOWLIST 어디에도 없는 문자 " +
                "${missing.size}건: ${missing.joinToString(", ") { "U+%04X".format(it) }}"
        ).that(missing).isEmpty()
    }

    /**
     * `census ⊆ (그 면의 cmap ∪ [FALLBACK_ALLOWLIST])` 판정 본체 — 실 테스트와 자기검증이
     * 공유하는 단일 구현이다(판정식을 테스트 안에 복제하면 실 판정이 약해져도 자기검증이
     * GREEN 을 유지한다).
     */
    private fun missingFor(census: Set<Int>, face: String): List<Int> {
        val faceCmap = requireNotNull(faces[face]) { "사이드카에 face=$face 항목이 없음" }
        return census.filterNot { it in faceCmap.codePoints || it in FALLBACK_ALLOWLIST }
    }

    /**
     * [FALLBACK_ALLOWLIST] 가 현재 공집합임을 리터럴 pin 으로 고정한다. 이 상수는 escape
     * hatch 다 — census 밖 문자가 생기면 재추출 없이도 이 목록에 등재하는 것만으로 축①이
     * 통과해 버린다. 공집합이 아니게 되는 모든 변경은(등재 사유가 무엇이든) 이 pin 을 깨뜨려
     * 의식적 재확인을 강제한다. 값 자체(공집합)는 census 가 서브셋 cmap 을 이미 완전히
     * 덮는다는, 위 축① 이 이미 실측으로 확인하는 사실의 재확인이 아니라, "폐쇄 상태를 유지할
     * 책임"을 이 pin 하나로 명시한다.
     */
    @Test
    fun `FALLBACK_ALLOWLIST 는 현재 공집합이다`() {
        assertWithMessage(
            "FALLBACK_ALLOWLIST 가 공집합이 아니게 됐다 — escape hatch 재확대는 의식적 " +
                "등재·재추출 계획이 동반돼야 한다"
        ).that(FALLBACK_ALLOWLIST).isEmpty()
    }

    @Test
    fun `축① 위장 문자 주입은 검출된다(자기검증 RED)`() {
        // 실 census 에 cmap·허용목록 어디에도 없는 위장 코드포인트(U+E000, 사설 영역) 하나를
        // 더해 **실 판정 함수**에 통과시킨다 — 위장 문자 정확히 1건만 보고돼야 한다.
        val realCensus = DesignPreviewSubsetCensus.stageCodePoints(indexHtml)
        assertWithMessage("실 census 가 이미 폐쇄 위반 상태다 — 자기검증 기준선이 성립하지 않는다")
            .that(missingFor(realCensus, "regular")).isEmpty()

        val forgedCensus = realCensus + 0xE000
        assertWithMessage("위장 코드포인트 주입이 검출되지 않음 — 판정이 vacuous 하다")
            .that(missingFor(forgedCensus, "regular"))
            .containsExactly(0xE000)
    }

    // ========== 축② : 면간 동일성 + woff2 SHA-256 결속 ==========

    @Test
    fun `축② regular bold 면 코드포인트 목록이 동일하다(면간 동일성)`() {
        val regular = requireNotNull(faces["regular"]) { "사이드카에 face=regular 항목이 없음" }.codePoints
        val bold = requireNotNull(faces["bold"]) { "사이드카에 face=bold 항목이 없음" }.codePoints
        val (regularOnly, boldOnly) = faceMismatch(regular, bold)
        assertWithMessage(
            "regular/bold 면 코드포인트 목록 불일치 — 두 면이 서로 다른 문자 집합을 커버한다 " +
                "(regular 전용: ${regularOnly.joinToString { "U+%04X".format(it) }}, " +
                "bold 전용: ${boldOnly.joinToString { "U+%04X".format(it) }})"
        ).that(regularOnly + boldOnly).isEmpty()
    }

    /** 면간 동일성 판정 본체 — `(regular 전용, bold 전용)`. 실 테스트와 자기검증이 공유한다. */
    private fun faceMismatch(regular: Set<Int>, bold: Set<Int>): Pair<Set<Int>, Set<Int>> =
        (regular - bold) to (bold - regular)

    @Test
    fun `축② 위장 면간 불일치는 검출된다(자기검증 RED)`() {
        val regular = requireNotNull(faces["regular"]).codePoints
        // 실 사이드카에 실재하는 코드포인트('A', U+0041) 하나를 제거한 위장 bold 목록을 실
        // 판정 함수에 통과시켜, 차이가 정확히 그 1건으로 보고되는지 확인한다.
        assertWithMessage("위장 대상 코드포인트가 실 사이드카에 없다 — 자기검증 기준선 미성립")
            .that(regular).contains(0x0041)
        val forgedBold = regular.filterNot { it == 0x0041 }.toSet()

        val (regularOnly, boldOnly) = faceMismatch(regular, forgedBold)
        assertWithMessage("면간 불일치 위장 주입이 검출되지 않음 — 판정이 vacuous 하다")
            .that(regularOnly).containsExactly(0x0041)
        assertWithMessage("위장 방향과 반대쪽에 잔여 차이가 보고됐다").that(boldOnly).isEmpty()
    }

    @Test
    fun `축② 사이드카 SHA-256이 커밋 woff2 실 바이트와 일치한다`() {
        for (face in listOf("regular", "bold")) {
            val faceCmap = requireNotNull(faces[face]) { "사이드카에 face=$face 항목이 없음" }
            val fontFile = File(repoRoot, "$FONT_DIR/notosans-kr-subset-$face.woff2")
            check(fontFile.isFile) { "서브셋 폰트 파일을 찾지 못함: ${fontFile.path}" }
            val actualSha = sha256Hex(fontFile.readBytes())
            assertWithMessage(
                "$face 면 SHA-256 불일치 — 사이드카가 커밋 woff2 실 바이트와 다르다(재추출 후 " +
                    "사이드카 미갱신 또는 스테일 상위집합 상태를 의미)"
            ).that(faceCmap.sha256).isEqualTo(actualSha)
        }
    }

    @Test
    fun `축② 위장 SHA 불일치는 검출된다(자기검증 RED)`() {
        // 실 사이드카 텍스트의 regular sha256 행만 위장 값(전부 0)으로 치환해 parseSidecar 를
        // 그대로 재통과시킨다 — production 파싱·비교 경로 자체로 불일치를 검출하는지 확인한다.
        val lines = sidecarText.lines().toMutableList()
        val faceLineIndex = lines.indexOfFirst { it.trim() == "face=regular" }
        check(faceLineIndex >= 0) { "사이드카에 face=regular 행이 없음" }
        val shaLineIndex = faceLineIndex + 1
        check(lines[shaLineIndex].trim().startsWith("sha256=")) {
            "face=regular 다음 행이 sha256= 이 아님 — 사이드카 형식 가정이 깨짐"
        }
        lines[shaLineIndex] = "sha256=" + "0".repeat(64)
        val forgedFaces = parseSidecar(lines.joinToString("\n"))
        val forgedRegular = requireNotNull(forgedFaces["regular"])

        val fontFile = File(repoRoot, "$FONT_DIR/notosans-kr-subset-regular.woff2")
        val actualSha = sha256Hex(fontFile.readBytes())
        assertWithMessage("위장 SHA 불일치가 검출되지 않음 — SHA 결속 판정이 vacuous 하다")
            .that(forgedRegular.sha256)
            .isNotEqualTo(actualSha)
    }

    // ========== 축③ : 서브셋 패밀리 적용 표면의 `.stage` 폐쇄 ==========

    @Test
    fun `축③ 인라인 typescale font-family var 선언 30건이 전건 stage 서브트리 안에 있다`() {
        val totalInline = INLINE_FONT_FAMILY_VAR.findAll(indexHtml).count()
        val sections = DesignPreviewSubsetCensus.stageSections(indexHtml)
        val inStage = sections.sumOf { INLINE_FONT_FAMILY_VAR.findAll(it).count() }

        assertWithMessage("인라인 typescale font-family var 선언 총량 pin 위반")
            .that(totalInline).isEqualTo(EXPECTED_INLINE_FONT_FAMILY_COUNT)
        assertWithMessage(
            "인라인 typescale font-family var 선언 중 stage 서브트리 밖 존재 " +
                "(전체 $totalInline 건, stage 안 $inStage 건) — 서브셋 패밀리가 census 비대상 표면에 적용됨"
        ).that(inStage).isEqualTo(totalInline)
    }

    @Test
    fun `축③ 위장 stage 밖 인라인 font-family는 검출된다(자기검증 RED)`() {
        val forged = indexHtml.replaceFirst(
            "<body>",
            "<body><div style=\"font-family: var(--md-sys-typescale-body-large-font);\"></div>"
        )
        val totalInline = INLINE_FONT_FAMILY_VAR.findAll(forged).count()
        val sections = DesignPreviewSubsetCensus.stageSections(forged)
        val inStage = sections.sumOf { INLINE_FONT_FAMILY_VAR.findAll(it).count() }
        assertWithMessage("stage 밖 위장 인라인 선언이 검출되지 않음 — 폐쇄 판정이 vacuous 하다")
            .that(totalInline)
            .isGreaterThan(inStage)
    }

    @Test
    fun `축③ 서브셋 패밀리를 지정하는 규칙 선택자 선언이 stage 하나뿐이다`() {
        val withoutFontFace = FONT_FACE_BLOCK.replace(extractStyleBlock(indexHtml), "")
        val declarations = SUBSET_FAMILY_LITERAL.findAll(withoutFontFace).toList()

        assertWithMessage(
            "font-face 를 제외한 서브셋 패밀리(font-family: 'Noto Sans KR') 선언이 1건이 아니다 " +
                "(${declarations.size}건) — .stage 폐쇄 밖 규칙이 생겼거나 규칙이 소실됨"
        ).that(declarations).hasSize(1)

        val selector = ruleSelectorOf(withoutFontFace, declarations.single().range.first)
        assertWithMessage("서브셋 패밀리 선언 규칙의 선택자가 '.stage' 가 아니다(실제: '$selector')")
            .that(selector)
            .isEqualTo(".stage")
    }

    @Test
    fun `축③ 위장 CSS 규칙 주입은 검출된다(자기검증 RED)`() {
        val withoutFontFace = FONT_FACE_BLOCK.replace(extractStyleBlock(indexHtml), "")
        val forged = withoutFontFace + "\n.rogue { font-family: 'Noto Sans KR'; }\n"
        val declarations = SUBSET_FAMILY_LITERAL.findAll(forged).count()
        assertWithMessage("위장 CSS 규칙 주입이 검출되지 않음 — 유일성 판정이 vacuous 하다")
            .that(declarations)
            .isGreaterThan(1)
    }

    private fun extractStyleBlock(html: String): String {
        val start = html.indexOf("<style>").let {
            check(it >= 0) { "<style> 태그를 찾지 못함" }
            it + "<style>".length
        }
        val end = html.indexOf("</style>", start)
        check(end >= 0) { "</style> 태그를 찾지 못함" }
        return html.substring(start, end)
    }

    /** [text] 안에서 [declarationStart] 위치를 감싸는 CSS 규칙의 선택자(트림된 텍스트)를 역탐색한다. */
    private fun ruleSelectorOf(text: String, declarationStart: Int): String {
        val braceIndex = text.lastIndexOf('{', declarationStart)
        check(braceIndex >= 0) { "선언을 감싸는 규칙의 여는 '{' 를 찾지 못함" }
        val priorClose = text.lastIndexOf('}', braceIndex)
        val selectorStart = if (priorClose >= 0) priorClose + 1 else 0
        return text.substring(selectorStart, braceIndex).trim()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private data class FaceCmap(val sha256: String, val codePoints: Set<Int>)

    private fun parseSidecar(text: String): Map<String, FaceCmap> {
        val result = mutableMapOf<String, FaceCmap>()
        var currentFace: String? = null
        var currentSha: String? = null
        var currentPoints: MutableSet<Int>? = null

        fun flush() {
            val face = currentFace ?: return
            result[face] = FaceCmap(
                sha256 = requireNotNull(currentSha) { "면 $face 의 sha256 헤더가 없음" },
                codePoints = currentPoints.orEmpty()
            )
        }

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("face=") -> {
                    flush()
                    currentFace = line.removePrefix("face=")
                    currentSha = null
                    currentPoints = mutableSetOf()
                }
                line.startsWith("sha256=") -> currentSha = line.removePrefix("sha256=")
                else -> {
                    val points = requireNotNull(currentPoints) { "face= 헤더 이전에 코드포인트 행이 나타남: $line" }
                    points += line.toInt(16)
                }
            }
        }
        flush()
        return result
    }

    companion object {
        private const val INDEX_HTML_PATH = "docs/design-preview/index.html"
        private const val SIDECAR_PATH = "docs/design-preview/fonts/subset-cmap.txt"
        private const val FONT_DIR = "docs/design-preview/fonts"
        private const val EXPECTED_INLINE_FONT_FAMILY_COUNT = 30

        private val INLINE_FONT_FAMILY_VAR =
            Regex("""font-family:\s*var\(--md-sys-typescale-[a-z]+(?:-[a-z]+)*-font\)""")
        private val FONT_FACE_BLOCK = Regex("""@font-face\s*\{[^}]*\}""")
        private val SUBSET_FAMILY_LITERAL = Regex("""font-family:\s*'Noto Sans KR'""")

        private val FALLBACK_ALLOWLIST: Set<Int> = emptySet()
    }
}
