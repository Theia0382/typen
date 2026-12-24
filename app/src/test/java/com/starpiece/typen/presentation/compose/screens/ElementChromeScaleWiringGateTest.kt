package com.starpiece.typen.presentation.compose.screens

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 선택 chrome 의 **배율 배선** 이 상수로 퇴화하지 않음을 상시 검사하는 구조 게이트다(AC1).
 *
 * # 왜 행위 오라클로는 덮이지 않는가
 *
 * 화면 상수 크기는 `dp → px ÷ scale` 로 성립하고, 그 `scale` 은
 * `EditorCanvas` → `ShapeLayer`/`ImageLayer` 의 `scaleProvider` 를 타고 draw 시점에 읽힌다.
 * 그런데 이 사슬의 어느 단위 테스트도 배율 ≠ 1 을 구동하지 못한다 —
 * `drawShapeLayerContent`/`drawImageLayerContent` 는 chrome 을 **직접** 주입받는 순수 함수라
 * `scaleProvider` 를 우회하고, Layer 를 호스팅하는 androidTest 는 전부 `{ 1f }` 를 넘기며,
 * Compose 호스팅 가드는 draw 단계를 구동하지 않는다. 그래서 누군가
 * `scaleProvider = { 1f }` 로 되돌리거나 `elementHandleChrome(this, 1f, dpi)` 로 고정해도
 * 단위·androidTest 는 전건 GREEN 인 채 zoom 비례 확대 증상만 되살아난다.
 *
 * 이 게이트는 그 구멍을 **배선 형태** 로 봉인한다. 값이 아니라 "배율 인자가 살아 있는 소스에서
 * 온다"는 구조를 검사하므로, 규격 수치가 바뀌어도 게이트는 흔들리지 않는다.
 *
 * # ①②③④ 네 축
 *
 * - **①** — `app/src/main` 전역에서 `scaleProvider = <식>` **바인딩** 코드 행(선언
 *   `scaleProvider: () -> Float` 는 우주 밖)이 정확히 [EXPECTED_SCALE_PROVIDER_BINDINGS] 행이고,
 *   전부 `EditorContentLayers.kt`(편집 캔버스의 콘텐츠 레이어) 안에서 [LIVE_SCALE_BINDING] 하나로 수렴한다 — 여섯 소비자
 *   (`SelectionHandleLayer` 텍스트 핸들 · `ShapeLayer` · `ImageLayer` · 올가미 묶음 선택 · 올가미 경로 점선 · 경계 막힘 하이라이트)가 같은 라이브 배율 SSoT
 *   (`transformState().scale` — 콘텐츠 레이어가 받는 변환 읽기 람다, 편집 캔버스가 뷰포트 중재기의 변환으로 결선)를 공유한다는 뜻이다. 상수·리터럴 바인딩이 하나라도 생기면 RED.
 * - **②** — `elementHandleChrome(`/`elementCropChrome(` **호출형** 코드 행(선언 `fun element…`
 *   제외)이 정확히 [EXPECTED_CHROME_CALL_SITES] 행이고 소유부 2파일(`ShapeLayer.kt` 1 ·
 *   `ImageLayer.kt` 2)에만 있으며, 어느 행도 배율 인자를 숫자 리터럴로 주지 않는다. 두 Layer 는
 *   각자 `scaleProvider()` 를 draw 시점에 읽는 코드 행을 가진다.
 * - **③** — hit 축도 같은 dp SSoT 에서만 온다: `EditorInputLayer.kt` 가 `HIT_RADIUS_DP` /
 *   `ROTATION_HANDLE_OFFSET_DP` 를 각각 자기 이름의 지역 px 값으로 1회 환산하고, hit 크기 묶음(`HitMetricsPx`)을
 *   만들 때 **같은 이름끼리** 넘긴다. 두 인자는 둘 다 `Float` 라 맞바꾸거나 텍스트 핸들의
 *   `SelectionHandleMetrics` 를 넘겨도 컴파일·단위 테스트가 통과하므로, 이름 항등 배선을
 *   구조로 고정해 그 교차를 RED 로 만든다.
 * - **④** — 스캔 우주는 `git ls-files`(추적 + 무시 대상이 아닌 미추적)로 산출하고,
 *   [MIN_SCANNED_MAIN_KT_FILES] 하한으로 vacuous-green(우주가 비어 항상 GREEN)을 막는다.
 *   이 파일 자신은 판별 리터럴을 상수·대조 샘플에 그대로 담고 있어 [SELF_FILE_NAME] 으로
 *   우주에서 제외한다.
 *
 * # 신설 봉인
 *
 * 올바른 배선은 이미 성립해 있다 — 이 게이트는 그 상태가 조용히 무너지는 회귀를 잡는 상시
 * 검사이며 pre-fix RED 관측 대상이 아니다([ElementChromeMediaResidueGateTest] 와 동형 골격).
 */
class ElementChromeScaleWiringGateTest {

    private val repoRoot: File by lazy { findRepoRoot() }

    private val mainFiles: List<File> by lazy { trackedKotlinFiles(MAIN_GLOB) }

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
        return paths.map { File(repoRoot, it) }
            .filter { it.isFile && it.name != SELF_FILE_NAME }
    }

    private fun relativePath(file: File): String =
        file.absolutePath.removePrefix(repoRoot.absolutePath).trimStart('/')

    private data class Hit(val file: File, val line: Int, val text: String)

    private fun Hit.describe(): String = "${relativePath(file)}:$line — $text"

    private fun isCommentLine(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith("//") || trimmed.startsWith("*")
    }

    /** 주석 줄(`//`·`*` 시작)을 제외한 코드 행만 우주에 담는다. */
    private fun nonCommentLinesMatching(file: File, regex: Regex): List<Hit> =
        file.readLines(Charsets.UTF_8).withIndex()
            .filter { (_, line) -> !isCommentLine(line) && regex.containsMatchIn(line) }
            .map { (idx, line) -> Hit(file, idx + 1, line.trim()) }

    @Test
    fun `게이트 우주가 vacuous-green 방지 하한 이상이다`() {
        assertWithMessage("app/src/main 우주가 하한(${MIN_SCANNED_MAIN_KT_FILES}) 미만이다")
            .that(mainFiles.size).isAtLeast(MIN_SCANNED_MAIN_KT_FILES)
    }

    @Test
    fun `① scaleProvider 바인딩이 편집 캔버스의 라이브 배율 하나로 수렴한다`() {
        val hits = mainFiles.flatMap { nonCommentLinesMatching(it, SCALE_PROVIDER_BINDING_REGEX) }

        assertWithMessage(
            "scaleProvider 바인딩 코드 행 총수가 기대(${EXPECTED_SCALE_PROVIDER_BINDINGS})와 다르다\n" +
                hits.joinToString("\n") { it.describe() }.ifEmpty { "(hit 없음)" }
        ).that(hits).hasSize(EXPECTED_SCALE_PROVIDER_BINDINGS)

        val strayFiles = hits.map { it.file.name }.filterNot { it == SCALE_PROVIDER_OWNER_FILE }
        assertWithMessage(
            "$SCALE_PROVIDER_OWNER_FILE 밖에서 scaleProvider 를 바인딩한다 — 라이브 배율 SSoT 는" +
                " 이 한 곳이어야 한다\n" + hits.joinToString("\n") { it.describe() }
        ).that(strayFiles).isEmpty()

        val boundExpressions = hits.map { hit ->
            SCALE_PROVIDER_BINDING_REGEX.find(hit.text)!!.groupValues[1].trim()
        }.toSet()
        assertWithMessage(
            "scaleProvider 가 라이브 배율(`$LIVE_SCALE_BINDING`)이 아닌 식에 바인딩됐다 — 상수로" +
                " 되돌리면 핸들이 다시 zoom 비례로 확대된다\n" +
                hits.joinToString("\n") { it.describe() }
        ).that(boundExpressions).containsExactly(LIVE_SCALE_BINDING)

        // 두 번째 홉 — 콘텐츠 레이어의 변환 읽기 람다는 편집 캔버스가 뷰포트 중재기의 변환으로 결선한다.
        val canvas = mainFiles.single { it.name == CANVAS_FILE }
        val canvasText = canvas.readText(Charsets.UTF_8)
        val layersCall = Regex("""EditorContentLayers\(([\s\S]*?)\n {8}\)""").find(canvasText)?.groupValues?.get(1)
        assertWithMessage("$CANVAS_FILE 에서 EditorContentLayers( 호출 블록을 찾지 못했다(닫는 괄호 8칸)")
            .that(layersCall).isNotNull()
        assertWithMessage(
            "$CANVAS_FILE 이 콘텐츠 레이어의 변환 읽기 람다를 라이브 변환(`transformState = { transformState }`)으로 넘기지 않는다"
        ).that(layersCall).containsMatch("""(?m)^\s*transformState = \{ transformState \},$""")
        assertWithMessage("$CANVAS_FILE 의 transformState 가 뷰포트 중재기 변환의 위임이 아니다")
            .that(canvasText).contains("val transformState by arbiter::transformState")
    }

    @Test
    fun `② chrome 해상 호출이 소유부 2파일에만 있고 배율 인자가 리터럴이 아니다`() {
        val hits = mainFiles.flatMap { nonCommentLinesMatching(it, CHROME_CALL_SITE_REGEX) }

        assertWithMessage(
            "elementHandleChrome(/elementCropChrome( 호출형 코드 행 총수가 기대" +
                "(${EXPECTED_CHROME_CALL_SITES})와 다르다\n" +
                hits.joinToString("\n") { it.describe() }.ifEmpty { "(hit 없음)" }
        ).that(hits).hasSize(EXPECTED_CHROME_CALL_SITES)

        EXPECTED_CHROME_CALL_SITE_COUNT_BY_FILE.forEach { (fileName, expectedCount) ->
            val countInFile = hits.count { it.file.name == fileName }
            assertWithMessage(
                "$fileName 의 chrome 해상 호출 수가 기대($expectedCount)와 다르다\n" +
                    hits.filter { it.file.name == fileName }.joinToString("\n") { it.describe() }
                        .ifEmpty { "(hit 없음)" }
            ).that(countInFile).isEqualTo(expectedCount)
        }

        val strayHits = hits.filterNot { it.file.name in EXPECTED_CHROME_CALL_SITE_COUNT_BY_FILE }
        assertWithMessage(
            "소유부(${EXPECTED_CHROME_CALL_SITE_COUNT_BY_FILE.keys}) 밖에서 chrome 을 해상한다\n" +
                strayHits.joinToString("\n") { it.describe() }
        ).that(strayHits).isEmpty()

        val literalScaleHits = hits.filter { LITERAL_SCALE_ARGUMENT_REGEX.containsMatchIn(it.text) }
        assertWithMessage(
            "chrome 해상의 배율 인자가 숫자 리터럴이다 — 배율은 draw 시점 scaleProvider() 에서만 온다\n" +
                literalScaleHits.joinToString("\n") { it.describe() }
        ).that(literalScaleHits).isEmpty()

        // 두 Layer 는 각자 draw 시점에 scaleProvider() 를 읽는 코드 행을 가진다(직접 값 전달 아님).
        EXPECTED_CHROME_CALL_SITE_COUNT_BY_FILE.keys.forEach { fileName ->
            val layerFile = mainFiles.single { it.name == fileName }
            val reads = nonCommentLinesMatching(layerFile, SCALE_PROVIDER_READ_REGEX)
            assertWithMessage("$fileName 에 draw 시점 scaleProvider() 읽기가 없다").that(reads).isNotEmpty()
        }
    }

    @Test
    fun `③ hit 축 dp 환산과 HitMetricsPx 배선이 element dp SSoT 에 이름 항등으로 묶인다`() {
        val adapter = mainFiles.single { it.name == HIT_WIRING_OWNER_FILE }

        ELEMENT_HIT_DP_DERIVATION.forEach { (localName, dpConstant) ->
            val derivations = nonCommentLinesMatching(
                adapter,
                Regex("""\bval\s+""" + localName + """\s*=\s*""" +
                    Regex.escape(dpConstant) + """\.dp\.toPx\(\)""")
            )
            assertWithMessage(
                "$HIT_WIRING_OWNER_FILE 의 `$localName` 이 `$dpConstant` 에서 1회 환산되지 않는다 —" +
                    " element hit 축의 dp 원천이 바뀌었거나 텍스트 핸들 상수로 교차됐을 수 있다"
            ).that(derivations).hasSize(1)

            val passThrough = nonCommentLinesMatching(
                adapter,
                Regex("""\b""" + localName + """\s*=\s*""" + localName + """\s*,""")
            )
            assertWithMessage(
                "$HIT_WIRING_OWNER_FILE 의 HitMetricsPx 생성이 `$localName` 을 같은 이름으로 넘기지" +
                    " 않는다 — 두 인자가 같은 Float 타입이라 맞바꿔도 컴파일되므로 이름 항등을 고정한다"
            ).that(passThrough).hasSize(1)
        }
    }

    /**
     * 위장 주입 양성·음성 대조 — 판별식이 실제 형태를 잡고 선언·무관 식별자는 지나치는지 검증한다.
     */
    @Test
    fun `①②의 판별식이 위조 양성 샘플을 매치하고 음성 샘플은 미매치한다`() {
        assertThat(SCALE_PROVIDER_BINDING_REGEX.containsMatchIn("scaleProvider = { 1f },")).isTrue()
        assertThat(
            SCALE_PROVIDER_BINDING_REGEX.find("    scaleProvider = { transformState().scale },")!!
                .groupValues[1].trim()
        ).isEqualTo(LIVE_SCALE_BINDING)
        // 선언(파라미터 타입)은 바인딩이 아니다.
        assertThat(SCALE_PROVIDER_BINDING_REGEX.containsMatchIn("    scaleProvider: () -> Float,")).isFalse()

        assertThat(CHROME_CALL_SITE_REGEX.containsMatchIn("x = elementHandleChrome(this, s, dpi)")).isTrue()
        assertThat(CHROME_CALL_SITE_REGEX.containsMatchIn("y = elementCropChrome(this, s)")).isTrue()
        assertThat(
            CHROME_CALL_SITE_REGEX.containsMatchIn("internal fun elementHandleChrome(density: Density)")
        ).isFalse()

        assertThat(LITERAL_SCALE_ARGUMENT_REGEX.containsMatchIn("elementHandleChrome(this, 1f, dpi)")).isTrue()
        assertThat(LITERAL_SCALE_ARGUMENT_REGEX.containsMatchIn("elementCropChrome(this, 1.0f)")).isTrue()
        assertThat(LITERAL_SCALE_ARGUMENT_REGEX.containsMatchIn("elementHandleChrome(this, scale, dpi)")).isFalse()
        assertThat(
            LITERAL_SCALE_ARGUMENT_REGEX.containsMatchIn("elementHandleChrome(this, scaleProvider(), dpi)")
        ).isFalse()
    }

    private companion object {

        /**
         * 이 게이트 자신은 스캔 우주에서 제외한다 — ①②의 판별 리터럴(`scaleProvider = { … }`,
         * `elementHandleChrome(`)을 상수·대조 샘플에 그대로 담고 있어, 포함하면 두 축이 자기
         * 자신만으로 vacuous 하게 갈린다.
         */
        private const val SELF_FILE_NAME = "ElementChromeScaleWiringGateTest.kt"

        private const val MAIN_GLOB = "app/src/main/**/*.kt"

        /** `app/src/main` 스캔 우주 하한(2026-09 실측 310) — vacuous-green 방지. */
        private const val MIN_SCANNED_MAIN_KT_FILES = 250

        /** 라이브 배율 SSoT 바인딩 — Viewport 변환 keystone 의 `TransformState.scale`. */
        private const val LIVE_SCALE_BINDING = "{ transformState().scale }"

        /** scaleProvider 바인딩 소유 파일 — 소비자 Layer 가 전부 여기서 배선된다. */
        private const val SCALE_PROVIDER_OWNER_FILE = "EditorContentLayers.kt"

        /** 콘텐츠 레이어의 변환 읽기 람다를 결선하는 편집 캔버스 파일. */
        private const val CANVAS_FILE = "EditorCanvas.kt"

        /**
         * SelectionHandleLayer 1 + ShapeLayer 1 + ImageLayer 1 + LassoSelectionLayer 1 + LassoPreviewLayer 1 + BoundaryHighlightLayer 1
         * = 6 (2026-10 실측).
         */
        private const val EXPECTED_SCALE_PROVIDER_BINDINGS = 6

        /** ShapeLayer 1(handle) + ImageLayer 2(handle + crop) = 3 (2026-09 실측). */
        private const val EXPECTED_CHROME_CALL_SITES = 3

        private val EXPECTED_CHROME_CALL_SITE_COUNT_BY_FILE = mapOf(
            "ShapeLayer.kt" to 1,
            "ImageLayer.kt" to 2
        )

        /** `scaleProvider = <람다식>` 바인딩 — 그룹 1 이 바인딩된 식. 선언(`scaleProvider:`)은 미매치. */
        private val SCALE_PROVIDER_BINDING_REGEX = Regex("""scaleProvider\s*=\s*(\{[^}]*\})""")

        /** `elementHandleChrome(`/`elementCropChrome(` 호출형 — 앞이 `fun ` 이면(선언) 미매치. */
        private val CHROME_CALL_SITE_REGEX = Regex("""(?<!fun )element(Handle|Crop)Chrome\(""")

        /** chrome 해상의 배율 인자(2번째)가 숫자 리터럴인 형태. */
        private val LITERAL_SCALE_ARGUMENT_REGEX =
            Regex("""element(Handle|Crop)Chrome\([^,)]+,\s*[0-9]""")

        /** draw 시점 배율 읽기 — Layer 가 값이 아니라 provider 를 호출해야 한다. */
        private val SCALE_PROVIDER_READ_REGEX = Regex("""scaleProvider\(\)""")

        /** hit 축 dp → px 환산과 `resolveHit` 배선을 소유하는 어댑터. */
        private const val HIT_WIRING_OWNER_FILE = "EditorInputLayer.kt"

        /** element hit 축 지역 px 값 ← dp SSoT 상수(텍스트 핸들의 SelectionHandleMetrics 와 별개 계약). */
        private val ELEMENT_HIT_DP_DERIVATION = mapOf(
            "elementHandleHitRadiusPx" to "ElementHandleMetrics.HIT_RADIUS_DP",
            "elementRotationHandleOffsetPx" to "ElementHandleMetrics.ROTATION_HANDLE_OFFSET_DP"
        )
    }
}
