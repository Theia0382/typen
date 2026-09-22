package com.starpiece.docunote.presentation.rendering

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 선택 element chrome(핸들·crop 프리뷰 렌더)이 매체(PDF Export·썸네일) 경로에 잔존하지 않음을
 * 상시 검사하는 구조 게이트다(AC6). [com.starpiece.docunote.presentation.rendering.util.HandleRenderer] / `ResolvedHandleChrome` /
 * `ResolvedCropChrome` 은 화면 편집 뷰(EditorCanvas 의 ShapeLayer/ImageLayer)에서 zoom 배율로
 * 역보정한 값을 매 호출 주입받는 메서드 인자 경로 전용이다. `ShapeRendererImpl`/
 * `ImageRendererImpl` 의 생성자(`dpi` 인자)는 화면과 매체가 같은 클래스를 다른 DPI 로
 * 인스턴스화할 뿐([com.starpiece.docunote.presentation.export.PdfRenderingStackFactory],
 *   [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory])
 * `renderHandles`/`renderCropPreview` 를 호출하지 않는다 — chrome 이 생성자가 아니라 메서드
 * 인자이기 때문에 성립하는 구조다.
 *
 * # ①②③ 세 축
 *
 * - **①** — 매체 경로 우주(`presentation/export/` 4파일 + `presentation/library/` 2파일 +
 *   `presentation/rendering/RenderingPipeline*.kt` 2파일 + `presentation/rendering/
 *   DefaultPageRenderer*.kt` 1파일 = 실측 9파일)에 구조 family 정규식
 *   `HandleRenderer|renderHandles|renderCropPreview|ResolvedHandleChrome|ResolvedCropChrome`
 *   매치가 0행이다(주석 포함 — denylist 가 아니라 family 정규식이며, 현재 0이므로 더 엄격한
 *   기준을 그대로 채택한다).
 * - **②** — `app/src/main` 전역에서 `.renderHandles(`/`.renderCropPreview(` 호출형 **코드**
 *   행(주석 줄 `//`·`*` 시작 제외)이 정확히 5행이라는 소유부 pin이다 — `ShapeLayer.kt` 1 ·
 *   `ImageLayer.kt` 2(crop 프리뷰 1 + 핸들 1) · `ShapeRendererImpl.kt` 1(HandleRenderer 위임) ·
 *   `ImageRendererImpl.kt` 1(HandleRenderer 위임). Impl 두 곳은 화면 편집 뷰가 호출하는 자신의
 *   공개 메서드 안에서 [com.starpiece.docunote.presentation.rendering.util.HandleRenderer] 로 위임하는 축이며, 그 안쪽 위임 자체는 매체 경로가
 *   아니다(①이 검사하는 우주 밖).
 * - **③** — 위 두 우주 모두 `git ls-files`(추적 + 무시 대상이 아닌 미추적)로 산출한다.
 *   `app/src/main` 스캔 우주가 `MIN_SCANNED_MAIN_KT_FILES` 하한 이상임을 검사해
 *   vacuous-green(우주 산출이 비어 항상 GREEN 이 되는 상황)을 막는다. 이 파일 자신은 ②의
 *   판별 리터럴 `renderHandles(`·`renderCropPreview(` 를 companion 상수·양성 대조 샘플에
 *   그대로 담고 있어 `SELF_FILE_NAME` 으로 두 스캔 우주 모두에서 제외한다.
 *
 * # 신설 봉인
 *
 * 매체 경로에 chrome 이 잔존하지 않는 상태는 이미 성립해 있다(①은 도입 시점부터 GREEN) —
 * 이 게이트는 그 상태가 조용히 무너지는 회귀를 잡는 상시 검사이며, pre-fix RED 관측 대상이
 * 아니다([com.starpiece.docunote.presentation.compose.screens.ContentCanvasNodeExtentResidueGateTest]
 * 의 신설 봉인 선례와 동형 골격이다).
 */
class ElementChromeMediaResidueGateTest {

    private val repoRoot: File by lazy { findRepoRoot() }

    private val mediaUniverseFiles: List<File> by lazy {
        (trackedKotlinFiles(EXPORT_GLOB) +
            trackedKotlinFiles(LIBRARY_GLOB) +
            trackedKotlinFiles(RENDERING_PIPELINE_GLOB) +
            trackedKotlinFiles(DEFAULT_PAGE_RENDERER_GLOB))
            .distinct()
            .sortedBy { it.path }
    }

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

    /** `grep -an` 동형 — 매치가 있는 줄마다 1개 [Hit], 주석 줄도 포함한다(① 전용). */
    private fun linesMatching(file: File, regex: Regex): List<Hit> =
        file.readLines(Charsets.UTF_8).withIndex()
            .filter { (_, line) -> regex.containsMatchIn(line) }
            .map { (idx, line) -> Hit(file, idx + 1, line.trim()) }

    /** [linesMatching] 과 같되 주석 줄(`//`·`*` 시작)을 우주에서 제외한다(② 전용). */
    private fun nonCommentLinesMatching(file: File, regex: Regex): List<Hit> =
        file.readLines(Charsets.UTF_8).withIndex()
            .filter { (_, line) -> !isCommentLine(line) && regex.containsMatchIn(line) }
            .map { (idx, line) -> Hit(file, idx + 1, line.trim()) }

    private fun residueMessage(axisLabel: String, hits: List<Hit>): String =
        "$axisLabel 축이 잔존을 검출했다 — HandleRenderer/renderHandles/renderCropPreview/" +
            "ResolvedHandleChrome/ResolvedCropChrome 은 화면 편집 뷰 전용이고 매체(PDF·썸네일)" +
            " 경로엔 나타나지 않아야 한다\n" +
            hits.joinToString("\n") { it.describe() }.ifEmpty { "(hit 없음)" }

    @Test
    fun `게이트 우주가 vacuous-green 방지 하한 이상이고 매체 경로 우주가 실측 9파일이다`() {
        assertWithMessage("app/src/main 우주가 하한(${MIN_SCANNED_MAIN_KT_FILES}) 미만이다")
            .that(mainFiles.size).isAtLeast(MIN_SCANNED_MAIN_KT_FILES)
        assertWithMessage(
            "매체 경로 우주가 실측 개수(${EXPECTED_MEDIA_UNIVERSE_FILE_COUNT})와 다르다 — " +
                "export/library/RenderingPipeline*/DefaultPageRenderer* 글롭이 실제 트리와 " +
                "어긋났을 수 있다\n" + mediaUniverseFiles.joinToString("\n") { relativePath(it) }
        ).that(mediaUniverseFiles).hasSize(EXPECTED_MEDIA_UNIVERSE_FILE_COUNT)
    }

    @Test
    fun `① 매체 경로 우주에 선택 chrome 구조 family 매치가 0행이다`() {
        val hits = mediaUniverseFiles.flatMap { linesMatching(it, ELEMENT_CHROME_FAMILY_REGEX) }
        assertWithMessage(residueMessage("① 매체 경로", hits)).that(hits).isEmpty()
    }

    @Test
    fun `② renderHandles renderCropPreview 호출형 코드 행이 소유부 4파일에 정확히 5행이다`() {
        val hits = mainFiles.flatMap { nonCommentLinesMatching(it, HANDLE_CHROME_CALL_SITE_REGEX) }

        assertWithMessage(
            "renderHandles(/renderCropPreview( 호출형 코드 행 총수가 기대" +
                "(${EXPECTED_TOTAL_CALL_SITES})와 다르다\n" +
                hits.joinToString("\n") { it.describe() }.ifEmpty { "(hit 없음)" }
        ).that(hits).hasSize(EXPECTED_TOTAL_CALL_SITES)

        val strayHits = hits.filterNot { it.file.name in EXPECTED_CALL_SITE_COUNT_BY_FILE }
        assertWithMessage(residueMessage("② 소유부 밖 호출", strayHits)).that(strayHits).isEmpty()

        EXPECTED_CALL_SITE_COUNT_BY_FILE.forEach { (fileName, expectedCount) ->
            val countInFile = hits.count { it.file.name == fileName }
            assertWithMessage(
                "$fileName 의 renderHandles(/renderCropPreview( 호출 수가 기대" +
                    "($expectedCount)와 다르다\n" +
                    hits.filter { it.file.name == fileName }.joinToString("\n") { it.describe() }
                        .ifEmpty { "(hit 없음)" }
            ).that(countInFile).isEqualTo(expectedCount)
        }
    }

    /**
     * 위장 주입 양성·음성 대조 — ①②가 실제 형태를 잡고, 선언(`fun renderHandles(` 등, 앞에
     * `.` 이 없음)이나 무관 식별자는 지나치는지 검증한다.
     */
    @Test
    fun `①②의 두 판별식이 위조 양성 샘플을 매치하고 음성 샘플은 미매치한다`() {
        assertThat(ELEMENT_CHROME_FAMILY_REGEX.containsMatchIn("val r = HandleRenderer()")).isTrue()
        assertThat(ELEMENT_CHROME_FAMILY_REGEX.containsMatchIn("chrome: ResolvedHandleChrome")).isTrue()
        assertThat(ELEMENT_CHROME_FAMILY_REGEX.containsMatchIn("cropChrome: ResolvedCropChrome")).isTrue()
        assertThat(ELEMENT_CHROME_FAMILY_REGEX.containsMatchIn("// see renderHandles() above")).isTrue()
        assertThat(ELEMENT_CHROME_FAMILY_REGEX.containsMatchIn("fun renderViewport(dpi: Float)")).isFalse()
        assertThat(ELEMENT_CHROME_FAMILY_REGEX.containsMatchIn("val pipeline = RenderingPipelineImpl()")).isFalse()

        assertThat(
            HANDLE_CHROME_CALL_SITE_REGEX.containsMatchIn("    shapeRenderer.renderHandles(canvas, el, chrome)")
        ).isTrue()
        assertThat(
            HANDLE_CHROME_CALL_SITE_REGEX.containsMatchIn(
                "imageRenderer.renderCropPreview(canvas, el, ctx, chrome)"
            )
        ).isTrue()
        assertThat(HANDLE_CHROME_CALL_SITE_REGEX.containsMatchIn("fun renderHandles(canvas: Canvas) {")).isFalse()
        assertThat(HANDLE_CHROME_CALL_SITE_REGEX.containsMatchIn("fun renderCropPreview(canvas: Canvas) {")).isFalse()
    }

    private companion object {

        /**
         * 이 게이트 자신은 두 스캔 우주 전부에서 제외한다 — ②의 판별 리터럴
         * `renderHandles(`·`renderCropPreview(` 를 companion 상수·양성 대조 샘플에 그대로
         * 담고 있어, 포함하면 ② 축이 자기 자신만으로 vacuous 하게 GREEN/RED 가 갈린다.
         */
        private const val SELF_FILE_NAME = "ElementChromeMediaResidueGateTest.kt"

        private const val MAIN_GLOB = "app/src/main/**/*.kt"

        private const val EXPORT_GLOB =
            "app/src/main/java/com/starpiece/docunote/presentation/export/**/*.kt"
        private const val LIBRARY_GLOB =
            "app/src/main/java/com/starpiece/docunote/presentation/library/**/*.kt"
        private const val RENDERING_PIPELINE_GLOB =
            "app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline*.kt"
        private const val DEFAULT_PAGE_RENDERER_GLOB =
            "app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer*.kt"

        /** `app/src/main` 스캔 우주 하한(2026-09 실측 310) — vacuous-green 방지. */
        private const val MIN_SCANNED_MAIN_KT_FILES = 250

        /** 매체 경로 우주 실측 개수(export 4 + library 2 + RenderingPipeline* 2 + DefaultPageRenderer* 1). */
        private const val EXPECTED_MEDIA_UNIVERSE_FILE_COUNT = 9

        private const val EXPECTED_TOTAL_CALL_SITES = 5

        /** `.renderHandles(`/`.renderCropPreview(` 호출형 코드 행의 파일별 기대 개수(소유부 4파일). */
        private val EXPECTED_CALL_SITE_COUNT_BY_FILE = mapOf(
            "ShapeLayer.kt" to 1,
            "ImageLayer.kt" to 2,
            "ShapeRendererImpl.kt" to 1,
            "ImageRendererImpl.kt" to 1
        )

        private val ELEMENT_CHROME_FAMILY_REGEX = Regex(
            "HandleRenderer|renderHandles|renderCropPreview|ResolvedHandleChrome|ResolvedCropChrome"
        )

        private val HANDLE_CHROME_CALL_SITE_REGEX = Regex("""\.renderHandles\(|\.renderCropPreview\(""")
    }
}
