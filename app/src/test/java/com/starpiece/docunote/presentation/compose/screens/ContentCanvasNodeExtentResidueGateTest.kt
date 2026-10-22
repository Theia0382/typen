package com.starpiece.docunote.presentation.compose.screens

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 콘텐츠 캔버스 노드 extent 예산 clamp(`ContentCanvasNodeExtentBudget`)가 도입한 원값 / 노드
 * 바인딩 파생값 두 계보의 분리가 무너지지 않았음을 상시 검사하는 구조 게이트다.
 *
 * # F1~F8 여덟 축
 *
 * - **F1** — 원값(`cumulativeContentWidthPx`/`cumulativeContentHeightPx`/`firstPageContentHeightPx`)이
 *   `.toDp()` 로 직접 노드에 바인딩되는 형태가 `app/src/main` 전역에 하나도 없어야 한다. 원값은
 *   좌표·pan·입력·컬링 전용이고 노드 치수는 [ContentCanvasNodeExtentBudget.clampNodeExtentPx] 를
 *   거친 파생값만 받는다.
 * - **F2** — 제거된 `EditorInputLayer` 크기 modifier `layerWidthHeightModifier` 가 `main`·`test`
 *   어디에도 남지 않아야 한다(입력 레이어는 viewport 전체를 hit-test 한다).
 * - **F3** — 제거된 `CoordinateValidator.MAX_SCREEN_DIMENSION` DEBUG 상한 방어와 제거된
 *   `requireValidPixelCoordinate` 선언이 `main` 에 남지 않아야 한다(px 좌표 값 검증은
 *   [com.starpiece.docunote.domain.layout.CoordinateSystem.pixelToEMU] 의 인라인 NaN/Infinite 검사가 맡는다).
 * - **F4** — 자식 시각 Layer 전부 + 콘텐츠 레이어(`EditorContentLayers.kt`)의 CONTENT_CANVAS 본문이 자기 노드의 DrawScope
 *   크기(`size`/`drawContext`/`center`/`clipRect`/`clipOutRect`/`clipPath`)를 읽지 않는다는 구조 family 판정.
 *   denylist 가 아니라 family 정규식이며, 허용 예외는 개수까지 pin 한다. 자식 시각 Layer 는 고정
 *   목록이 아니라 `presentation/compose/screens/layers/` 의 `*Layer.kt` 를 스캔 우주에서 발견해
 *   얻는다(입력 어댑터 `EditorInputLayer.kt` 는 그리지 않으므로 제외). 발견된 집합은 실측 이름
 *   목록으로 pin 해, 레이어가 늘거나 줄면 그 시점에 목록과 허용 예외를 함께 다시 본다. 이름 규칙에만
 *   기대지 않도록 같은 디렉터리에서 그리기 구문(`Canvas(`/`DrawScope`/`drawBehind`/`drawWithContent`/
 *   `drawWithCache`)을 가진 파일 집합이 발견 집합과 같은지도 대조한다 — 이름이 `*Layer.kt` 가 아닌
 *   그리기 파일이나 제외한 입력 어댑터가 그리기 시작하면 판정 밖으로 새지 않고 여기서 실패한다.
 * - **F5** — 절사 helper `clampNodeExtentPx(` 호출 4회·상수 `MAX_NODE_EXTENT_PX` 참조 1회가
 *   콘텐츠 캔버스 조립 단위(`EditorCanvas.kt` · `EditorContentLayers.kt`) 안에만 있고, `.toDp()` 호출은 그 안에서만(6행) 일어나며 그 밖(main)
 *   에는 0행이라는 소유자 pin. 심볼명이 아니라 `32_766` 원값을 그대로 인라인하는 회귀는 예산
 *   상수 선언 파일(`ContentCanvasNodeExtentBudget.kt`) 밖 0행으로 별도 봉인한다 — 이 리터럴
 *   축의 우주에는 조립 단위 두 파일도 포함된다(값의 소유자는 상수 선언 파일 하나뿐이다).
 * - **F6** — domain 산출점 `TransformState.graphicsLayerSpec` 의 호출형(`.graphicsLayerSpec(`)이
 *   `main` 전역에서 정확히 1곳(콘텐츠 레이어)뿐이라는 단일 호출부 pin. 선언 `fun graphicsLayerSpec(`
 *   은 앞에 `.` 이 없어 이 정규식에 걸리지 않는다.
 * - **F7 (역방향 pin, F1 대칭)** — 파생값이 좌표·pan 산식으로 새지 않았음을 F1과 반대 방향으로
 *   확인한다: 노드 바인딩 전용 파생 지역값 4종의 `main` 전역 출현이 콘텐츠 캔버스 조립 단위(`EditorCanvas.kt` · `EditorContentLayers.kt`) 소유로 정확한
 *   개수(선언 + 코드 바인딩 + KDoc 서술을 모두 포함한 실측 총합)이고, `gfx.padded*` 의 **코드**
 *   출현(주석 제외)이 노드 ① 바인딩 2행 정확이어야 한다.
 * - **F8 (domain 순수성 pin)** — 예산 상수·객체가 `domain` 하위 어디에도 나타나지
 *   않고, `TransformState.kt` 가 `androidx.compose`/`android.` import 를 하나도 갖지 않아야 한다.
 *   domain 은 `Float` 인자 하나만 알고 Compose·density 를 모른다.
 *
 * # 계수 단위 — 행(line) 기준, 주석 포함이 기본
 *
 * 각 판정은 `grep -an` 과 동형으로 **매치가 있는 줄의 개수**를 센다(한 줄에 여러 매치가 있어도
 * 1행). 기본은 주석 줄도 포함해서 센다 — F1~F3·F5·F6·F7 의 변수명 축이 그렇다. F4(구조 family)와
 * F7 의 `gfx.padded` 코드 축만 예외로 주석 줄(`//` 또는 `*` 로 시작)을 우주에서 제외한다 —
 * 조립 단위 두 파일 자신의 설명 주석이 판정 대상 코드와 같은 토큰을 쓰기 때문이다.
 *
 * # 우주 정의와 vacuous-green 방지
 *
 * `git ls-files`(추적 + 무시 대상이 아닌 미추적)로 `app/src/main`(`MIN_SCANNED_MAIN_KT_FILES`
 * 하한) · `app/src/test`(F2 전용, `MIN_SCANNED_TEST_KT_FILES` 하한) · `domain` 하위 전체(F8 전용,
 * `MIN_SCANNED_DOMAIN_KT_FILES` 하한)를 각각의 우주로 삼는다 —
 * [com.starpiece.docunote.domain.document.model.PageExtentResidueSourceGateTest] ·
 * [com.starpiece.docunote.testing.compose.ViewportClipGuardResidueGateTest] 선례와 동일한 구조다.
 * 이 파일 자신은 F2 판별 리터럴을 본문에 담고 있어 `SELF_FILE_NAME` 으로 세 우주 전부에서
 * 제외한다(사유는 companion 의 `SELF_FILE_NAME` KDoc).
 *
 * # pin 갱신 규율
 *
 * 정확 개수 pin 은 그 시점 실측과 일치해야 한다. 조립 단위의 관련 KDoc·코드가 정당하게
 * 바뀌면 그 시점 실측으로 pin 을 갱신한다 — 이 마찰은 원값·파생값 계보 분리가 조용히 무너지지
 * 않게 하려는 의도된 설계다.
 */
class ContentCanvasNodeExtentResidueGateTest {

    private val repoRoot: File by lazy { findRepoRoot() }

    private val mainFiles: List<File> by lazy { trackedKotlinFiles(MAIN_GLOB) }
    private val testFiles: List<File> by lazy { trackedKotlinFiles(TEST_GLOB) }
    private val domainFiles: List<File> by lazy { trackedKotlinFiles(DOMAIN_GLOB) }

    /** 콘텐츠 캔버스 조립 단위 — `EditorCanvas.kt`(노드 바인딩 파생값 산출) + `EditorContentLayers.kt`(그 값을 바인딩하는 노드). */
    private val canvasOwnerFiles: List<File> by lazy {
        CANVAS_OWNER_FILE_NAMES.map { name ->
            mainFiles.firstOrNull { it.name == name }
                ?: error("$name 을 app/src/main 스캔 우주에서 찾지 못했다 — 파일이 옮겨졌을 수 있다")
        }
    }

    private val contentLayersFile: File by lazy { canvasOwnerFiles.single { it.name == CONTENT_LAYERS_FILE_NAME } }

    private fun ownerLinesMatching(regex: Regex): List<Hit> = canvasOwnerFiles.flatMap { linesMatching(it, regex) }

    private val transformStateFile: File by lazy {
        mainFiles.firstOrNull { it.name == TRANSFORM_STATE_FILE_NAME }
            ?: error("$TRANSFORM_STATE_FILE_NAME 을 app/src/main 스캔 우주에서 찾지 못했다 — 파일이 옮겨졌을 수 있다")
    }

    private fun findRepoRoot(): File {
        val process = ProcessBuilder("git", "rev-parse", "--show-toplevel")
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "git rev-parse --show-toplevel 실행 실패(exit=$exitCode): $output" }
        return File(output)
    }

    private fun trackedKotlinFiles(glob: String): List<File> {
        val process = ProcessBuilder(
            "git", "ls-files", "--cached", "--others", "--exclude-standard",
            "--full-name", "-z", "--", ":(top,glob)$glob"
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "git ls-files 실행 실패(exit=$exitCode, glob=$glob): $output" }
        val paths = output.split(Char(0)).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        check(paths.isNotEmpty()) { "git ls-files 산출이 비었다(glob=$glob) — 스캔 우주 정의가 성립하지 않는다" }
        return paths.map { File(repoRoot, it) }
            .filter { it.isFile && it.name != SELF_FILE_NAME }
            .sortedBy { it.path }
    }

    private fun relativePath(file: File): String =
        file.absolutePath.removePrefix(repoRoot.absolutePath).trimStart('/')

    private data class Hit(val file: File, val line: Int, val text: String)

    private fun Hit.describe(): String = "${relativePath(file)}:$line — $text"

    private fun isCommentLine(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith("//") || trimmed.startsWith("*")
    }

    /** `grep -an` 동형 — 매치가 있는 줄마다 1개 [Hit], 주석 줄도 포함한다. */
    private fun linesMatching(file: File, regex: Regex): List<Hit> =
        file.readLines(Charsets.UTF_8).withIndex()
            .filter { (_, line) -> regex.containsMatchIn(line) }
            .map { (idx, line) -> Hit(file, idx + 1, line.trim()) }

    /** [linesMatching] 과 같되 주석 줄(`//`·`*` 시작)을 우주에서 제외한다(F4·F7 gfx.padded 전용). */
    private fun nonCommentLinesMatching(file: File, regex: Regex): List<Hit> =
        file.readLines(Charsets.UTF_8).withIndex()
            .filter { (_, line) -> !isCommentLine(line) && regex.containsMatchIn(line) }
            .map { (idx, line) -> Hit(file, idx + 1, line.trim()) }

    private fun residueMessage(axisLabel: String, strayHits: List<Hit>): String =
        "$axisLabel 축이 잔존을 검출했다 — $DISPOSITION_GUIDANCE\n" +
            strayHits.joinToString("\n") { it.describe() }

    private fun countMessage(axisLabel: String, expected: Int, hits: List<Hit>): String =
        "$axisLabel 축의 개수가 기대(${expected})와 다르다 — $DISPOSITION_GUIDANCE\n" +
            hits.joinToString("\n") { it.describe() }.ifEmpty { "(hit 없음)" }

    /**
     * 콘텐츠 레이어(`EditorContentLayers.kt`)의 CONTENT_CANVAS `Canvas { ... }` 본문만 추출한다 — 파일 전체를 F4 로
     * 스캔하면 클래스 KDoc 의 "viewport size" · "center" 같은 자연어 서술이 대량으로 걸려
     * 게이트가 무의미해진다(우주를 이 본문으로 한정하는 근거). `.testTag(EditorCanvasTestTags.CONTENT_CANVAS)`
     * 마커 직후 첫 `{` 를 Canvas 람다의 여는 중괄호로 보고, 중괄호 깊이 균형으로 닫는 지점까지
     * 스캔한다 — 줄 번호 하드코딩 없이 리팩터에도 견딘다.
     */
    private fun contentCanvasBody(file: File): Pair<Int, String> {
        val text = file.readText(Charsets.UTF_8)
        val markerIndex = text.indexOf(CONTENT_CANVAS_TEST_TAG_MARKER)
        check(markerIndex >= 0) {
            "${relativePath(file)} 에서 CONTENT_CANVAS testTag 마커를 찾지 못했다 — 구조가 바뀌었을 수 있다"
        }
        val braceStart = text.indexOf('{', markerIndex + CONTENT_CANVAS_TEST_TAG_MARKER.length)
        check(braceStart >= 0) { "CONTENT_CANVAS Canvas 블록의 여는 중괄호를 찾지 못했다" }
        var depth = 0
        var index = braceStart
        while (index < text.length) {
            when (text[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        val bodyStartLine = text.take(braceStart).count { it == '\n' } + 1
                        val body = text.substring(braceStart, index + 1)
                        check(body.contains("drawIntoCanvas") && body.contains("renderViewport(")) {
                            "${relativePath(file)} 에서 추출한 CONTENT_CANVAS 본문에 drawIntoCanvas/" +
                                "renderViewport( 가 없다 — 마커 뒤에 람다를 받는 modifier 가 끼어들어 " +
                                "추출 우주가 축소됐을 수 있다"
                        }
                        return bodyStartLine to body
                    }
                }
            }
            index++
        }
        error("CONTENT_CANVAS Canvas 블록의 닫는 중괄호를 찾지 못했다 — 블록이 끝나지 않았다")
    }

    private fun contentCanvasBodyHits(file: File, regex: Regex): List<Hit> {
        val (bodyStartLine, body) = contentCanvasBody(file)
        return body.split("\n").withIndex()
            .filter { (_, line) -> !isCommentLine(line) && regex.containsMatchIn(line) }
            .map { (idx, line) -> Hit(file, bodyStartLine + idx, line.trim()) }
    }

    @Test
    fun `게이트 우주가 vacuous-green 방지 하한 이상이다`() {
        assertWithMessage("app/src/main 우주가 하한(${MIN_SCANNED_MAIN_KT_FILES}) 미만이다")
            .that(mainFiles.size).isAtLeast(MIN_SCANNED_MAIN_KT_FILES)
        assertWithMessage("app/src/test 우주가 하한(${MIN_SCANNED_TEST_KT_FILES}) 미만이다")
            .that(testFiles.size).isAtLeast(MIN_SCANNED_TEST_KT_FILES)
        assertWithMessage("app/src/main/**/domain 우주가 하한(${MIN_SCANNED_DOMAIN_KT_FILES}) 미만이다")
            .that(domainFiles.size).isAtLeast(MIN_SCANNED_DOMAIN_KT_FILES)
    }

    @Test
    fun `F1 - 원값이 toDp 로 직접 노드에 바인딩되는 형태가 main 전역에 없다`() {
        val hits = mainFiles.flatMap { linesMatching(it, RAW_VALUE_TO_DP_REGEX) }
        assertWithMessage(residueMessage("F1 원값→노드 직접 바인딩", hits)).that(hits).isEmpty()
    }

    @Test
    fun `F2 - layerWidthHeightModifier 가 main test 어디에도 없다`() {
        val mainHits = mainFiles.flatMap { linesMatching(it, LAYER_WIDTH_HEIGHT_MODIFIER_REGEX) }
        val testHits = testFiles.flatMap { linesMatching(it, LAYER_WIDTH_HEIGHT_MODIFIER_REGEX) }
        assertWithMessage(residueMessage("F2 layerWidthHeightModifier(main)", mainHits)).that(mainHits).isEmpty()
        assertWithMessage(residueMessage("F2 layerWidthHeightModifier(test)", testHits)).that(testHits).isEmpty()
    }

    @Test
    fun `F3 - MAX_SCREEN_DIMENSION 과 requireValidPixelCoordinate 선언이 main 에 없다`() {
        val maxScreenDimensionHits = mainFiles.flatMap { linesMatching(it, MAX_SCREEN_DIMENSION_REGEX) }
        assertWithMessage(residueMessage("F3 MAX_SCREEN_DIMENSION", maxScreenDimensionHits))
            .that(maxScreenDimensionHits).isEmpty()

        val declarationHits = mainFiles.flatMap { linesMatching(it, REQUIRE_VALID_PIXEL_COORDINATE_DECL_REGEX) }
        assertWithMessage(residueMessage("F3 requireValidPixelCoordinate 선언", declarationHits))
            .that(declarationHits).isEmpty()
    }

    @Test
    fun `F4 - 자식 시각 Layer 전부와 CONTENT_CANVAS 본문은 허용 예외 외 자기 노드 크기를 읽지 않는다`() {
        val layerFiles = mainFiles.filter { file ->
            relativePath(file).startsWith(LAYER_DIRECTORY_PREFIX) &&
                file.name.endsWith(LAYER_FILE_SUFFIX) &&
                file.name !in NON_DRAWING_LAYER_FILE_NAMES
        }
        assertWithMessage(
            "F4 자식 시각 Layer 발견 집합이 실측 목록과 다르다 — 레이어가 늘거나 줄었으면 " +
                "EXPECTED_F4_LAYER_FILE_NAMES 와 허용 예외를 함께 다시 본다\n" +
                layerFiles.joinToString("\n") { relativePath(it) }
        ).that(layerFiles.map { it.name }).containsExactlyElementsIn(EXPECTED_F4_LAYER_FILE_NAMES)
        // 발견 우주의 완전성 — 같은 디렉터리에서 그리기 구문을 가진 파일 집합이 발견 집합과 같아야 한다.
        //   이름 규칙 밖의 그리기 파일 · 제외 목록 파일의 그리기는 여기서, 그리지 않는 `*Layer.kt` 의
        //   신설은 여기서 걸려 제외 목록을 다시 보게 한다.
        val drawingFileNames = mainFiles
            .filter { relativePath(it).startsWith(LAYER_DIRECTORY_PREFIX) }
            .filter { nonCommentLinesMatching(it, DRAWING_CONSTRUCT_REGEX).isNotEmpty() }
            .map { it.name }
        assertWithMessage(
            "F4 발견 집합과 layers/ 의 그리기 구문 보유 파일 집합이 다르다 — 그리기 코드가 발견 우주 밖에 " +
                "있거나 그리지 않는 *Layer.kt 가 생겼다(NON_DRAWING_LAYER_FILE_NAMES 를 함께 다시 본다)\n" +
                drawingFileNames.joinToString("\n")
        ).that(drawingFileNames).containsExactlyElementsIn(layerFiles.map { it.name })
        val layerHits = layerFiles.flatMap { nonCommentLinesMatching(it, DRAWSCOPE_SIZE_FAMILY_REGEX) }
        val contentCanvasHits = contentCanvasBodyHits(contentLayersFile, DRAWSCOPE_SIZE_FAMILY_REGEX)
        val allHits = layerHits + contentCanvasHits

        val unexpected = allHits.filterNot { hit -> isAllowedF4Exception(hit.file.name, hit.text) }
        assertWithMessage(residueMessage("F4 DrawScope 자기 노드 크기 read(허용 예외 밖)", unexpected)).that(unexpected).isEmpty()

        assertWithMessage(
            countMessage("F4 총 hit 수(허용 예외 포함)", ALLOWED_F4_EXCEPTIONS.size, allHits)
        ).that(allHits).hasSize(ALLOWED_F4_EXCEPTIONS.size)

        // 허용 예외 각 항목이 실제로 하나씩 관측됐는지 — 우주 축소로 인한 vacuous 통과 방지.
        ALLOWED_F4_EXCEPTIONS.forEach { (fileName, text) ->
            val found = allHits.any { it.file.name == fileName && it.text == text }
            assertWithMessage("F4 허용 예외 \"$fileName: $text\" 를 관측하지 못했다 — 예외가 사라졌으면 pin 을 낮춰야 한다")
                .that(found).isTrue()
        }
    }

    private fun isAllowedF4Exception(fileName: String, text: String): Boolean =
        ALLOWED_F4_EXCEPTIONS.any { (allowedFile, allowedText) -> allowedFile == fileName && allowedText == text }

    @Test
    fun `F5 - clampNodeExtentPx 와 MAX_NODE_EXTENT_PX 참조 및 toDp 호출은 콘텐츠 캔버스 조립 단위 소유다`() {
        val clampCalls = ownerLinesMatching(CLAMP_NODE_EXTENT_CALL_REGEX)
        assertWithMessage(countMessage("F5 clampNodeExtentPx( 호출", EXPECTED_CLAMP_CALLS_IN_EDITOR_CANVAS, clampCalls))
            .that(clampCalls).hasSize(EXPECTED_CLAMP_CALLS_IN_EDITOR_CANVAS)

        val budgetConstantRefs = ownerLinesMatching(MAX_NODE_EXTENT_PX_REGEX)
        assertWithMessage(
            countMessage("F5 MAX_NODE_EXTENT_PX 참조", EXPECTED_BUDGET_CONSTANT_REFS_IN_EDITOR_CANVAS, budgetConstantRefs)
        ).that(budgetConstantRefs).hasSize(EXPECTED_BUDGET_CONSTANT_REFS_IN_EDITOR_CANVAS)

        val toDpInEditorCanvas = ownerLinesMatching(TO_DP_CALL_REGEX)
        assertWithMessage(countMessage("F5 조립 단위 안 .toDp()", EXPECTED_TO_DP_LINES_IN_EDITOR_CANVAS, toDpInEditorCanvas))
            .that(toDpInEditorCanvas).hasSize(EXPECTED_TO_DP_LINES_IN_EDITOR_CANVAS)

        val toDpOutsideEditorCanvas = mainFiles.filter { it.name !in CANVAS_OWNER_FILE_NAMES }
            .flatMap { linesMatching(it, TO_DP_CALL_REGEX) }
        assertWithMessage(residueMessage("F5 조립 단위 밖 .toDp()", toDpOutsideEditorCanvas))
            .that(toDpOutsideEditorCanvas).isEmpty()

        // 소유자 우주(조립 단위 두 파일·선언 파일) 밖에서 절사 helper 를 직접 호출하거나 예산
        // 상수를 참조해 원값 계보를 새로 절사하는 경로가 뚫려도 위 두 카운트는 걸리지 않는다 —
        // stray 단언으로 그 방향을 별도 봉인한다.
        val ownerFileNames = CANVAS_OWNER_FILE_NAMES + BUDGET_DECLARATION_FILE_NAME
        val strayClampCalls = mainFiles.filter { it.name !in ownerFileNames }
            .flatMap { linesMatching(it, CLAMP_NODE_EXTENT_CALL_REGEX) }
        assertWithMessage(residueMessage("F5 소유자 밖 clampNodeExtentPx(", strayClampCalls))
            .that(strayClampCalls).isEmpty()

        val strayBudgetConstantRefs = mainFiles.filter { it.name !in ownerFileNames }
            .flatMap { linesMatching(it, MAX_NODE_EXTENT_PX_REGEX) }
        assertWithMessage(residueMessage("F5 소유자 밖 MAX_NODE_EXTENT_PX", strayBudgetConstantRefs))
            .that(strayBudgetConstantRefs).isEmpty()

        // 예산 상수를 심볼이 아니라 원값 그대로 인라인해도 위 두 카운트(심볼명 참조)는 걸리지
        // 않는다 — 리터럴 인라인 회귀는 값의 유일한 소유자인 상수 선언 파일
        // (`ContentCanvasNodeExtentBudget.kt`) 하나만 제외하고 봉인한다(조립 단위 두 파일도 이
        // 리터럴 축의 검사 우주에 포함된다). `RAW_BUDGET_LITERAL_REGEX` 는 F8 의
        // `BUDGET_SYMBOL_REGEX` 와 `BUDGET_LITERAL_PATTERN` 조각을 공유한다.
        val strayRawBudgetLiterals = mainFiles.filter { it.name != BUDGET_DECLARATION_FILE_NAME }
            .flatMap { linesMatching(it, RAW_BUDGET_LITERAL_REGEX) }
        assertWithMessage(residueMessage("F5 소유자(상수 선언 파일) 밖 32_766 리터럴", strayRawBudgetLiterals))
            .that(strayRawBudgetLiterals).isEmpty()
    }

    @Test
    fun `F6 - graphicsLayerSpec 호출형은 main 전역에서 콘텐츠 캔버스 조립 단위 한 곳뿐이다`() {
        val callSites = mainFiles.flatMap { linesMatching(it, GRAPHICS_LAYER_SPEC_CALL_REGEX) }
        assertWithMessage(countMessage("F6 .graphicsLayerSpec( 호출", EXPECTED_GRAPHICS_LAYER_SPEC_CALLS, callSites))
            .that(callSites).hasSize(EXPECTED_GRAPHICS_LAYER_SPEC_CALLS)
        val strayCallSites = callSites.filterNot { it.file.name in CANVAS_OWNER_FILE_NAMES }
        assertWithMessage(residueMessage("F6 소유자 밖 호출", strayCallSites)).that(strayCallSites).isEmpty()
    }

    @Test
    fun `F7 역방향 pin - 노드 바인딩 파생값은 main 전역에서 콘텐츠 캔버스 조립 단위 소유로만 정확 개수 존재한다`() {
        val nameHits = mainFiles.flatMap { linesMatching(it, NODE_BOUND_DERIVED_NAME_REGEX) }
        assertWithMessage(countMessage("F7 파생 지역값 이름 출현", EXPECTED_NODE_BOUND_DERIVED_NAME_HITS, nameHits))
            .that(nameHits).hasSize(EXPECTED_NODE_BOUND_DERIVED_NAME_HITS)
        val strayNameHits = nameHits.filterNot { it.file.name in CANVAS_OWNER_FILE_NAMES }
        assertWithMessage(residueMessage("F7 소유자 밖 호출", strayNameHits)).that(strayNameHits).isEmpty()

        val paddedCodeHits = canvasOwnerFiles.flatMap { nonCommentLinesMatching(it, GFX_PADDED_REGEX) }
        assertWithMessage(countMessage("F7 gfx.padded 코드 출현(주석 제외)", EXPECTED_GFX_PADDED_CODE_HITS, paddedCodeHits))
            .that(paddedCodeHits).hasSize(EXPECTED_GFX_PADDED_CODE_HITS)
    }

    @Test
    fun `F8 domain 순수성 pin - 예산 상수 객체는 domain 아래 없고 TransformState 는 Compose android import 가 없다`() {
        val domainLeaks = domainFiles.flatMap { linesMatching(it, BUDGET_SYMBOL_REGEX) }
        assertWithMessage(residueMessage("F8 domain 아래 예산 상수/객체 누수", domainLeaks)).that(domainLeaks).isEmpty()

        val frameworkImports = linesMatching(transformStateFile, FRAMEWORK_IMPORT_REGEX)
        assertWithMessage(residueMessage("F8 TransformState.kt 의 Compose/Android import", frameworkImports))
            .that(frameworkImports).isEmpty()
    }

    /**
     * 위장 주입 양성·음성 대조 — F4 구조 family 정규식이 denylist 로는 놓치는 형태(예:
     * `size.minDimension` · bare `size` 인자 전달 · `center` 프로퍼티)를 실제로 잡고, 무관한
     * 식별자(`pageSize` 처럼 `size` 를 부분 문자열로 포함하는 이름)는 지나치는지 검증한다. 발견 우주
     * 완전성 대조의 그리기 구문 판별식도 Compose `Canvas(` · `DrawScope` 인자 · `drawBehind` 를 잡고
     * native Canvas 획득(`drawContext.canvas.nativeCanvas`) · `canvas` 를 포함하는 이름은 지나치는지 본다.
     */
    @Test
    fun `F4 판별식이 위조 양성 샘플을 매치하고 음성 샘플은 미매치한다`() {
        assertThat(DRAWING_CONSTRUCT_REGEX.containsMatchIn("Canvas(modifier = modifier) {")).isTrue()
        assertThat(DRAWING_CONSTRUCT_REGEX.containsMatchIn("internal fun drawMark(scope: DrawScope, color: Color) {")).isTrue()
        assertThat(DRAWING_CONSTRUCT_REGEX.containsMatchIn("modifier.drawBehind {")).isTrue()
        assertThat(DRAWING_CONSTRUCT_REGEX.containsMatchIn("canvas = drawContext.canvas.nativeCanvas,")).isFalse()
        assertThat(DRAWING_CONSTRUCT_REGEX.containsMatchIn("val canvasSize = 0")).isFalse()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("val half = size.minDimension / 2f")).isTrue()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("drawRoundRect(color, size = size)")).isTrue()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("val mid = center")).isTrue()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("drawContext.canvas.save()")).isTrue()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("clipRect(0f, 0f, w, h) { }")).isTrue()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("clipPath(outline) { }")).isTrue()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("canvas.clipOutRect(0f, 0f, w, h)")).isTrue()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("val pageSize = PageSize.A4")).isFalse()
        assertThat(DRAWSCOPE_SIZE_FAMILY_REGEX.containsMatchIn("val recenter = false")).isFalse()
    }

    /**
     * 위장 주입 양성·음성 대조 — F8 의 프레임워크 import 판별식이 실제 import 문을 잡고 domain
     * 심볼은 지나치는지 검증한다.
     */
    @Test
    fun `F8 판별식이 위조 양성 샘플을 매치하고 음성 샘플은 미매치한다`() {
        assertThat(FRAMEWORK_IMPORT_REGEX.containsMatchIn("import androidx.compose.ui.unit.Density")).isTrue()
        assertThat(FRAMEWORK_IMPORT_REGEX.containsMatchIn("import android.graphics.Canvas")).isTrue()
        assertThat(FRAMEWORK_IMPORT_REGEX.containsMatchIn("import com.starpiece.docunote.domain.layout.PointEMU")).isFalse()
    }

    /**
     * 위장 주입 양성·음성 대조 — F5 의 `RAW_BUDGET_LITERAL_REGEX`(`BUDGET_LITERAL_PATTERN` 공유)가
     * 예산 원값 인라인을 실제로 잡고, 숫자 경계 밖 부분 일치(`132766`)는 지나치는지 검증한다.
     */
    @Test
    fun `F5 판별식이 위조 양성 샘플을 매치하고 음성 샘플은 미매치한다`() {
        assertThat(RAW_BUDGET_LITERAL_REGEX.containsMatchIn("val budget = 32_766f")).isTrue()
        assertThat(RAW_BUDGET_LITERAL_REGEX.containsMatchIn("maxAllowedForSize = 32766")).isTrue()
        assertThat(RAW_BUDGET_LITERAL_REGEX.containsMatchIn("val other = 32_767")).isFalse()
        assertThat(RAW_BUDGET_LITERAL_REGEX.containsMatchIn("val x = 132766")).isFalse()
    }

    private companion object {

        /**
         * 이 게이트 자신은 모든 스캔 우주에서 제외한다 — F2 판별 리터럴 `layerWidthHeightModifier`
         * 를 KDoc·상수 선언·테스트 함수 이름에 그대로 담고 있어, 포함하면 F2(test) 축이 자기
         * 자신만 보고 상시 RED 가 된다 — 실제로 이 예외가 없어 처음 실행에서 RED 로 확인됐다.
         */
        private const val SELF_FILE_NAME = "ContentCanvasNodeExtentResidueGateTest.kt"

        private const val MAIN_GLOB = "app/src/main/**/*.kt"
        private const val TEST_GLOB = "app/src/test/**/*.kt"
        private const val DOMAIN_GLOB = "app/src/main/java/**/domain/**/*.kt"

        /** `app/src/main` 스캔 우주 하한(2026-09 실측 291) — vacuous-green 방지. */
        private const val MIN_SCANNED_MAIN_KT_FILES = 200

        /** `app/src/test` 스캔 우주 하한(2026-09 실측 560) — F2 test 축의 vacuous-green 방지. */
        private const val MIN_SCANNED_TEST_KT_FILES = 400

        /** `app/src/main` 아래 `domain` 하위 전체 스캔 우주 하한(2026-09 실측 112) — F8 축의 vacuous-green 방지. */
        private const val MIN_SCANNED_DOMAIN_KT_FILES = 80

        private const val EDITOR_CANVAS_FILE_NAME = "EditorCanvas.kt"
        private const val CONTENT_LAYERS_FILE_NAME = "EditorContentLayers.kt"

        /** 콘텐츠 캔버스 조립 단위의 파일 — 아래 소유자 판정의 우주. */
        private val CANVAS_OWNER_FILE_NAMES = setOf(EDITOR_CANVAS_FILE_NAME, CONTENT_LAYERS_FILE_NAME)
        private const val TRANSFORM_STATE_FILE_NAME = "TransformState.kt"

        /** 절사 helper·예산 상수 선언 파일 — F5 소유자 우주에 `EditorCanvas.kt` 와 함께 포함한다. */
        private const val BUDGET_DECLARATION_FILE_NAME = "ContentCanvasNodeExtentBudget.kt"

        private const val CONTENT_CANVAS_TEST_TAG_MARKER = ".testTag(EditorCanvasTestTags.CONTENT_CANVAS)"

        /** F4 자식 시각 Layer 의 발견 우주 — 이 디렉터리의 `*Layer.kt`. */
        private const val LAYER_DIRECTORY_PREFIX =
            "app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/"
        private const val LAYER_FILE_SUFFIX = "Layer.kt"

        /**
         * 발견 우주에서 빼는 파일 — 포인터 입력 어댑터라 DrawScope 로 그리지 않는다. 그리기 구문이 0 임은
         * F4 의 발견 우주 완전성 대조([DRAWING_CONSTRUCT_REGEX])가 함께 확인한다.
         */
        private val NON_DRAWING_LAYER_FILE_NAMES = setOf("EditorInputLayer.kt")

        /** F4 자식 시각 Layer 실측 목록(2026-10 — 14종, 올가미 경로 · 묶음 선택 층 · 경계 막힘 하이라이트 포함). 발견 집합과 정확히 같아야 한다. */
        private val EXPECTED_F4_LAYER_FILE_NAMES = listOf(
            "BoundaryHighlightLayer.kt",
            "ComposingUnderlineLayer.kt", "CursorLayer.kt", "ImageLayer.kt", "ImagePlacementDimLayer.kt",
            "ImagePlacementGhostLayer.kt", "InkPreviewLayer.kt", "LassoPreviewLayer.kt", "LassoSelectionLayer.kt",
            "PageChromeLayer.kt", "RevealHighlightLayer.kt", "SelectionHandleLayer.kt", "SelectionLayer.kt", "ShapeLayer.kt"
        )

        // ---- F1 ----
        private val RAW_VALUE_TO_DP_REGEX =
            Regex("""(cumulativeContent(Width|Height)Px|firstPageContentHeightPx)[\s]*\.toDp\(\)""")

        // ---- F2 ----
        private val LAYER_WIDTH_HEIGHT_MODIFIER_REGEX = Regex("""layerWidthHeightModifier""")

        // ---- F3 ----
        private val MAX_SCREEN_DIMENSION_REGEX = Regex("""MAX_SCREEN_DIMENSION""")
        private val REQUIRE_VALID_PIXEL_COORDINATE_DECL_REGEX = Regex("""fun requireValidPixelCoordinate""")

        // ---- F4 ----
        /**
         * DrawScope 자기 노드 크기 읽기의 구조 family — denylist(`size.width|size.height|
         * drawContext.size|clipRect(`)가 놓치는 `center` · `size.minDimension` · bare `size` 전달을
         * 함께 잡는다. `[^.A-Za-z0-9_]size\b` 는 앞이 `.`·영숫자·`_` 가 아닌 위치의 단어 경계
         * `size` 만 잡아 `pageSize`(대문자 S, 단어 경계 무관하게 앞이 알파벳) 같은 무관 식별자를
         * 지나친다.
         */
        private val DRAWSCOPE_SIZE_FAMILY_REGEX =
            Regex("""[^.A-Za-z0-9_]size\b|\bdrawContext\.|[^.A-Za-z0-9_]center\b|clip(?:Out)?(?:Rect|Path)\(""")

        /**
         * 그리기 구문 — Compose `Canvas(` 노드 · `DrawScope` 수신 · `drawBehind`/`drawWithContent`/
         * `drawWithCache` modifier. F4 발견 우주의 완전성 대조에 쓴다(layers/ 에서 이 구문을 가진 파일 집합 =
         * 발견 집합). native Canvas 획득(`nativeCanvas`)은 `Canvas(` 가 아니라 걸리지 않는다.
         */
        private val DRAWING_CONSTRUCT_REGEX =
            Regex("""\bCanvas\(|\bDrawScope\b|\bdrawBehind\b|\bdrawWithContent\b|\bdrawWithCache\b""")

        /** F4 허용 예외 — (파일명, trim 된 줄 텍스트) 쌍. 개수까지 pin 한다. */
        private val ALLOWED_F4_EXCEPTIONS: List<Pair<String, String>> = listOf(
            // drawRect 의 명명 인자 `size =` — DrawScope 크기 read 가 아니다.
            "SelectionLayer.kt" to "size = Size(rect.width, rect.height)",
            // native Canvas 획득 — `drawContext.size` 가 아니다.
            "ShapeLayer.kt" to "canvas = drawContext.canvas.nativeCanvas,",
            // native Canvas 획득 — `drawContext.size` 가 아니다.
            "ImageLayer.kt" to "canvas = drawContext.canvas.nativeCanvas,",
            // native Canvas 획득 — `drawContext.size` 가 아니다(바깥 사각형은 문서 누적 치수 provider).
            "ImagePlacementDimLayer.kt" to "drawContext.canvas.nativeCanvas,",
            // native Canvas 의 clip — 인자는 owner page 사각형(`resolveOwnerPageClipPx` → `toMediaRectF`),
            // DrawScope `size` 파생이 아니다.
            "InkPreviewLayer.kt" to "canvas.clipRect(ownerPageClipPx)",
            // native Canvas 의 clip-out(`drawOffPageStrokeBodies`) — 인자는 묶음 기준 page 사각형(`toMediaRectF` — 위와 같은 산출점),
            // DrawScope `size` 파생이 아니다.
            "LassoSelectionLayer.kt" to "canvas.clipOutRect(pageRectEmu.toMediaRectF(dpi))",
            // drawCircle 의 명명 인자 `center =` — 인자는 핸들 원 중심(page-local 앵커 환산), DrawScope `center` read 가 아니다.
            "SelectionHandleLayer.kt" to "scope.drawCircle(color = color, radius = spec.radiusPx, center = spec.circleCenter)",
            // drawRect 의 명명 인자 `size =` — DrawScope 크기 read 가 아니다.
            "SelectionHandleLayer.kt" to "size = Size(spec.cornerSquareSize, spec.cornerSquareSize)"
        )

        // ---- F5 ----
        private val CLAMP_NODE_EXTENT_CALL_REGEX = Regex("""clampNodeExtentPx\(""")
        /**
         * 노드 ②(content origin 배치 — 콘텐츠 Canvas 와 content anchor 가 같은 배치 값 하나를 쓴다)의 누적 폭 · 높이
         * 2회 + 노드 ③(fit 상자 측정 앵커)의 fit 상자 폭 · 높이 2회 = 4.
         */
        private const val EXPECTED_CLAMP_CALLS_IN_EDITOR_CANVAS = 4
        private val MAX_NODE_EXTENT_PX_REGEX = Regex("""MAX_NODE_EXTENT_PX""")
        private const val EXPECTED_BUDGET_CONSTANT_REFS_IN_EDITOR_CANVAS = 1
        private val TO_DP_CALL_REGEX = Regex("""\.toDp\(\)""")

        /**
         * 콘텐츠 캔버스 조립 단위 안 `.toDp()` 출현 행 수(전부 `EditorContentLayers.kt`) — 노드 ①(padded 고정 크기 layout 블록의 `paddedWidth/Height.toDp()`)
         * 2행 + ② `.size`(`nodeContentWidthPx/HeightPx.toDp()`) 2행 + ③ `.size`
         * (`nodeFitBoxWidthPx.toDp()`·`nodeFitBoxHeightPx.toDp()`) 2행 = 6. ② 의 content origin 배치는 정수 px 여백을 그대로
         * `placeRelative` 에 넘겨 dp 를 거치지 않는다. 노드 ①·② 배치는 변환을 layout 단계에서 읽는 블록이다(값형
         * `requiredSize` · `offset` 은 composition 에서 변환을 읽어 pan · pinch 프레임마다 캔버스를 다시 구성했다).
         */
        private const val EXPECTED_TO_DP_LINES_IN_EDITOR_CANVAS = 6

        /**
         * `32_?766` 원값 리터럴 조각 — 숫자 경계 앵커(`(?<![0-9_])`·`(?![0-9_])`)로 `132766`·
         * `327660`·`1.32766` 같은 부분 일치를 배제한다. F5 `RAW_BUDGET_LITERAL_REGEX` 와 F8
         * `BUDGET_SYMBOL_REGEX` 가 이 한 조각을 공유해 예산값이 바뀌어도 정의처가 하나다.
         */
        private const val BUDGET_LITERAL_PATTERN = """(?<![0-9_])32_?766(?![0-9_])"""

        /** 예산 상수의 원값 인라인 회귀 검출 — [BUDGET_LITERAL_PATTERN] 을 그대로 쓴다(F8 과 조각 공유). */
        private val RAW_BUDGET_LITERAL_REGEX = Regex(BUDGET_LITERAL_PATTERN)

        // ---- F6 ----
        private val GRAPHICS_LAYER_SPEC_CALL_REGEX = Regex("""\.graphicsLayerSpec\(""")
        private const val EXPECTED_GRAPHICS_LAYER_SPEC_CALLS = 1

        // ---- F7 ----
        private val NODE_BOUND_DERIVED_NAME_REGEX =
            Regex("""nodeContentWidthPx|nodeContentHeightPx|nodeFitBoxWidthPx|nodeFitBoxHeightPx""")

        /**
         * `nodeContentWidthPx`/`nodeContentHeightPx`/`nodeFitBoxWidthPx`/`nodeFitBoxHeightPx` 의
         * `app/src/main` 전역 출현 행 수(전부 콘텐츠 캔버스 조립 단위 — `EditorCanvas.kt` · `EditorContentLayers.kt`) — 선언부
         * 4행(`EditorCanvas.kt`) + 콘텐츠 레이어 호출 인자 4행(`EditorCanvas.kt`) + 콘텐츠 레이어 파라미터 4행 + 노드②(content
         * origin 배치의 누적 폭 · 높이) · 노드③(fit 상자 폭 · 높이) 바인딩 4행 + 노드③ 절사 서술 주석 2행(주석도 포함해서 센다 —
         * 클래스 상단 규율 참고) = 18. 노드③ 의 폭은 fit 상자 폭이다 — 상하에서는 문서 최대 폭(노드②의 폭과
         * 같은 값), 좌우에서는 첫 page 폭이라 노드②의 폭을 재사용할 수 없다.
         * 역할명으로만 지목한다 — 구체 행 번호는 리팩터마다 stale 해지므로 담지 않는다.
         */
        private const val EXPECTED_NODE_BOUND_DERIVED_NAME_HITS = 18

        private val GFX_PADDED_REGEX = Regex("""gfx\.padded""")

        /** 노드 ①(`GRAPHICS_LAYER_BOX`) padded 치수 파생 상태의 2행(`gfx.paddedWidth`/`gfx.paddedHeight` — 고정 크기 layout 블록이 읽는다). */
        private const val EXPECTED_GFX_PADDED_CODE_HITS = 2

        // ---- F8 ----
        private val BUDGET_SYMBOL_REGEX =
            Regex("""MAX_NODE_EXTENT_PX|ContentCanvasNodeExtentBudget|""" + BUDGET_LITERAL_PATTERN)
        private val FRAMEWORK_IMPORT_REGEX = Regex("""^import\s+(androidx\.compose|android\.)""")

        private const val DISPOSITION_GUIDANCE =
            "정당한 신규 정의처면 pin 을 갱신하라 — 사본/회귀면 원값·노드 바인딩 파생값 단일 관문으로 되돌려라."
    }
}
