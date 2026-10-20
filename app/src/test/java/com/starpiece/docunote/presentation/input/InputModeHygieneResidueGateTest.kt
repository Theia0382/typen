package com.starpiece.docunote.presentation.input

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `InputMode` 위생 잔존 게이트 — 죽은 `InputMode` 전환 콜백과 존재하지 않는 패키지
 * 참조, 제거된 손글씨 전용 `InputMode` 값의 문자열 잔존을 `git ls-files` 우주 전체에서
 * 구조적으로 검사한다.
 *
 * # 세 축
 *
 * - **`onInputModeChanged` 부재** — `DrawTab`/`ToolbarPanel`/`EditorScreen` 결선이 전량
 *   제거된 뒤 `app/src/main` 어디도 이 식별자를 참조하지 않는다(주석·KDoc 포함 — 코드 행으로
 *   좁히는 완화는 denylist 성이라 택하지 않는다).
 * - **존재하지 않는 패키지 참조 부재** — [InputMode] KDoc `@see` 가 과거 가리키던 `ui.editor`/
 *   `ui.toolbar` 패키지 오지목을 실제 패키지로 정정한 뒤, `app/src/main` 전체에서 이 죽은
 *   패키지 접두사가 사라졌음을 검사한다.
 * - **손글씨 전용 값 부재** — sealed 계층(`TextInput`/`ShapeDrawing` 2값)에서 그 값 자체를 제거했으므로 `app/src/main`·
 *   `app/src/test`·`app/src/androidTest` 전 우주에서 그 식별자가 0 회 출현한다(주석·KDoc·
 *   문자열 리터럴 포함 — 재도입 유혹을 막기 위해 코드 행으로 좁히지 않는다).
 *
 * # 오라클 성격
 *
 * 부재는 동작 오라클로 증명할 수 없으므로(구조적 정규식 선례 —
 * [com.starpiece.docunote.presentation.compose.screens.editor.HwKeyboardReadResidueGateTest])
 * `git ls-files` 우주를 전량 스캔해 0 을 직접 확인한다. 세 식별자 모두 오탐 여지가 없는 고유
 * 토큰이라 family 완화 없이 리터럴 그대로 쓴다.
 *
 * 이 파일 자신은 그 제거된 값의 문자열을 리터럴로 직접 적지 않는다 — 적으면 이 파일 자신이
 * 스캔 우주 안에서 잔존을 증언하는 모순이 되기 때문이다. 양성 대조 샘플은 런타임 문자열
 * 결합으로 조립한다.
 */
class InputModeHygieneResidueGateTest {

    private val repoRoot: File by lazy { findRepoRoot() }

    private val mainFiles: List<File> by lazy { trackedKotlinFiles("app/src/main") }
    private val fullUniverseFiles: List<File> by lazy {
        trackedKotlinFiles("app/src/main") +
            trackedKotlinFiles("app/src/test") +
            trackedKotlinFiles("app/src/androidTest")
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

    private fun trackedKotlinFiles(prefix: String): List<File> {
        val process = ProcessBuilder(
            "git", "ls-files", "--cached", "--others", "--exclude-standard",
            "--full-name", "-z", "--", ":(top,glob)$prefix/**/*.kt"
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "git ls-files 실행 실패(exit=$exitCode, prefix=$prefix): $output" }
        return output.split(Char(0)).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .map { File(repoRoot, it) }
            .filter { it.isFile }
    }

    private fun relativePath(file: File): String =
        file.absolutePath.removePrefix(repoRoot.absolutePath).trimStart('/')

    private data class Hit(val file: File, val line: Int, val text: String)

    private fun linesMatchingIn(file: File, regex: Regex): List<Hit> {
        val text = file.readText(Charsets.UTF_8)
        return text.lineSequence().mapIndexedNotNull { index, line ->
            if (regex.containsMatchIn(line)) Hit(file, index + 1, line.trim()) else null
        }.toList()
    }

    private fun Hit.describe(): String = "${relativePath(file)}:$line — $text"

    @Test
    fun `스캔 우주가 vacuous-green 방지 하한 이상이다`() {
        assertWithMessage(
            "app/src/main 스캔 우주가 하한($MIN_SCANNED_MAIN_KT_FILES) 미만이다 — git ls-files" +
                " 경로 정의가 실제 트리와 어긋났을 수 있다(vacuous green 방지)"
        ).that(mainFiles.size).isAtLeast(MIN_SCANNED_MAIN_KT_FILES)

        assertWithMessage(
            "main+test+androidTest 전 우주가 하한($MIN_SCANNED_FULL_UNIVERSE_KT_FILES) 미만이다" +
                " — git ls-files 경로 정의가 실제 트리와 어긋났을 수 있다(vacuous green 방지)"
        ).that(fullUniverseFiles.size).isAtLeast(MIN_SCANNED_FULL_UNIVERSE_KT_FILES)
    }

    @Test
    fun `onInputModeChanged 가 main 전역에서 0행이다`() {
        val hits = mainFiles.flatMap { linesMatchingIn(it, ON_INPUT_MODE_CHANGED_REGEX) }

        assertWithMessage(
            "죽은 onInputModeChanged 콜백 잔존을 검출했다(C-3(a) 위반) — DrawTab/ToolbarPanel/" +
                "EditorScreen 결선이 전량 제거됐어야 한다\n" +
                hits.joinToString("\n") { it.describe() }
        ).that(hits).isEmpty()
    }

    @Test
    fun `존재하지 않는 ui 패키지 참조가 main 전역에서 0행이다`() {
        val hits = mainFiles.flatMap { linesMatchingIn(it, STALE_UI_PACKAGE_REGEX) }

        assertWithMessage(
            "존재하지 않는 com.starpiece.docunote.ui. 패키지 오지목이 남아 있다\n" +
                hits.joinToString("\n") { it.describe() }
        ).that(hits).isEmpty()
    }

    @Test
    fun `제거된 손글씨 전용 InputMode 값의 식별자가 main-test-androidTest 전 우주에서 0행이다`() {
        val hits = fullUniverseFiles.flatMap { linesMatchingIn(it, REMOVED_HANDWRITING_VALUE_REGEX) }

        assertWithMessage(
            "제거된 손글씨 전용 InputMode 값의 문자열 잔존을 검출했다(sealed 2값 계층 위반)\n" +
                hits.joinToString("\n") { it.describe() }
        ).that(hits).isEmpty()
    }

    @Test
    fun `세 판별식이 위조 양성 샘플을 매치하고 음성 샘플은 미매치한다`() {
        assertThat(
            ON_INPUT_MODE_CHANGED_REGEX.containsMatchIn("    onInputModeChanged: (InputMode) -> Unit,")
        ).isTrue()
        assertThat(
            ON_INPUT_MODE_CHANGED_REGEX.containsMatchIn("    onShapeTypeChanged: (ShapeType) -> Unit,")
        ).isFalse()

        assertThat(STALE_UI_PACKAGE_REGEX.containsMatchIn(" * @see com.starpiece.docunote.ui.editor.EditorScreen")).isTrue()
        assertThat(
            STALE_UI_PACKAGE_REGEX.containsMatchIn(
                " * @see com.starpiece.docunote.presentation.compose.screens.editor.EditorScreen"
            )
        ).isFalse()

        // 리터럴을 직접 적지 않기 위해 런타임 문자열 결합으로 조립한다 — 이 파일 자신이
        // main-test-androidTest 스캔 우주의 일부라, 문자 그대로 적으면 위 게이트 자신이
        // 잔존을 증언하는 모순이 된다.
        val removedValueSample = "InputMode." + "Handwriting" + "Input"
        assertThat(REMOVED_HANDWRITING_VALUE_REGEX.containsMatchIn(removedValueSample)).isTrue()
        assertThat(REMOVED_HANDWRITING_VALUE_REGEX.containsMatchIn("InputMode.ShapeDrawing")).isFalse()
        assertThat(REMOVED_HANDWRITING_VALUE_REGEX.containsMatchIn("InputMode.TextInput")).isFalse()
    }

    private companion object {
        private const val MIN_SCANNED_MAIN_KT_FILES = 250
        private const val MIN_SCANNED_FULL_UNIVERSE_KT_FILES = 800

        private val ON_INPUT_MODE_CHANGED_REGEX = Regex("""onInputModeChanged""")
        private val STALE_UI_PACKAGE_REGEX = Regex("""com\.starpiece\.docunote\.ui\.""")

        /** 제거된 손글씨 전용 [InputMode] 값의 식별자 — family 완화 없이 리터럴 그대로. */
        private val REMOVED_HANDWRITING_VALUE_REGEX = Regex("Handwriting" + "Input")
    }
}
