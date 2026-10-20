package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * HW 키보드 연결 여부 무판독(editor Spec §18.8 "HW 연결 무판독") 소스 구조 잔존 게이트 —
 * `LocalConfiguration`/`hardKeyboardHidden`/`InputDevice`/`KeyCharacterMap`/`InputManager`
 * 계열 API 를 `app/src/main` 어디도 읽지 않음을 상시 검사한다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 이 계약은 "판독 코드 0" 이라는 **부재**를 계약으로 삼는다 — 부재는 동작 오라클로 증명할 수
 * 없으므로([com.starpiece.docunote.domain.document.model.PageExtentResidueSourceGateTest] 류
 * 선례와 동일하게) `git ls-files` 우주 전체를 구조적 정규식으로 스캔해 0 을 직접 확인한다.
 *
 * # 두 축
 *
 * - **HW 판독 family** — [HW_READ_FAMILY_REGEX](대소문자 무시) hit 0행, 주석 포함(주석에 남아도
 *   재도입 유혹이 되므로 제외하지 않는다). `InputDevice` 는 단어 경계 없이 매치해
 *   `InputDeviceCompat` 등 파생 식별자도 잡고, `configuration\.keyboard\b` 가지가 대소문자 무시라
 *   수신자 소문자 형태(`resources.configuration.keyboard`)도 부분 문자열로 함께 잡는다.
 * - **`nativeKeyEvent.repeatCount` pin** — 파일별 정확히 1행([EXPECTED_REPEAT_COUNT_HITS_BY_FILE]).
 *   `EditorKeyRouting.kt` 는 `handleEditorPreviewKey` 의 Ctrl 갈래 1행, `EditorScreen.kt` 는 element 경로 · 비활성 세션
 *   처분이 함께 쓰도록 조상 Box 람다가 `resolveCtrlShortcut` 를 한 번 더 호출하는 선행 블록 1행 — 두 행 모두 `isRepeat =` 인자
 *   위치 문맥으로 앵커한다(단순 텍스트 출현이 아니라 실제 `isRepeat` 인자로 쓰이는 지점만
 *   센다). `repeatCount` 자체는 이 family 가 금지하는 HW 연결 판독이 아니라 — key-repeat
 *   여부(같은 키의 반복 발화)는 연결된 키보드 종류/유무와 무관한 정보다.
 *
 * # vacuous-green 방지
 *
 * 스캔 우주 크기 하한([MIN_SCANNED_MAIN_KT_FILES])을 둔다. 이 게이트 자신은 `app/src/test` 라
 * 우주 밖이므로 자기 파일 제외는 불필요하다(판별 정규식 리터럴이 우주에 섞이지 않는다).
 */
class HwKeyboardReadResidueGateTest {

    private val repoRoot: File by lazy { findRepoRoot() }

    private val scannedFiles: List<File> by lazy {
        gitTrackedMainKotlinPaths()
            .map { File(repoRoot, it) }
            .filter { it.isFile }
            .sortedBy { it.path }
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

    private fun gitTrackedMainKotlinPaths(): List<String> {
        val process = ProcessBuilder(
            "git", "ls-files", "--cached", "--others", "--exclude-standard",
            "--full-name", "-z", "--", ":(top,glob)app/src/main/**/*.kt"
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "git ls-files 실행 실패(exit=$exitCode): $output" }
        val paths = output.split(Char(0)).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        check(paths.isNotEmpty()) { "git ls-files 산출이 비었다 — 스캔 우주 정의가 성립하지 않는다" }
        return paths
    }

    private fun relativePath(file: File): String =
        file.absolutePath.removePrefix(repoRoot.absolutePath).trimStart('/')

    private data class Hit(val file: File, val line: Int, val text: String)

    private fun regexHitsIn(file: File, regex: Regex): List<Hit> {
        val text = file.readText(Charsets.UTF_8)
        return regex.findAll(text).map { match -> Hit(file, lineOf(text, match.range.first), match.value) }.toList()
    }

    private fun lineOf(text: String, offset: Int): Int = text.take(offset).count { it == '\n' } + 1

    private fun linesMatchingIn(file: File, regex: Regex): List<Hit> {
        val text = file.readText(Charsets.UTF_8)
        return text.lineSequence().mapIndexedNotNull { index, line ->
            if (regex.containsMatchIn(line)) Hit(file, index + 1, line.trim()) else null
        }.toList()
    }

    private fun Hit.describe(): String = "${relativePath(file)}:$line — $text"

    @Test
    fun `게이트 우주가 vacuous-green 방지 하한 이상이다`() {
        assertWithMessage(
            "app/src/main 스캔 우주가 하한(${MIN_SCANNED_MAIN_KT_FILES}) 미만이다 — git ls-files 경로" +
                " 정의가 실제 트리와 어긋났을 수 있다(vacuous green 방지)"
        ).that(scannedFiles.size).isAtLeast(MIN_SCANNED_MAIN_KT_FILES)
    }

    @Test
    fun `HW 키보드 연결 판독 family 가 main 전역에서 0행이다`() {
        val hits = scannedFiles.flatMap { regexHitsIn(it, HW_READ_FAMILY_REGEX) }

        assertWithMessage(
            "HW 키보드 연결 판독 family 잔존을 검출했다(editor Spec §18.8 위반) — HW 키보드 연결 여부를 읽지" +
                " 않는다는 계약이 깨졌다. 읽기가 정당하면 이 게이트의 family 정규식을 갱신하라\n" +
                hits.joinToString("\n") { it.describe() }
        ).that(hits).isEmpty()
    }

    @Test
    fun `nativeKeyEvent repeatCount 가 키 결선 두 파일에 isRepeat 인자 위치로 1행씩이다`() {
        // 비활성 세션 처분 선행 블록은 EditorScreen 의 조상 Box 결선에, handleEditorPreviewKey 의 Ctrl
        //   갈래는 EditorKeyRouting 에 있다 — 파일마다 정확히 1행이어야 한다(어느 쪽이 사라지거나 늘어도 RED).
        EXPECTED_REPEAT_COUNT_HITS_BY_FILE.forEach { (fileName, expected) ->
            val file = scannedFiles.firstOrNull { it.name == fileName }
                ?: error("$fileName 을 app/src/main 스캔 우주에서 찾지 못했다 — 파일이 옮겨졌을 수 있다")

            val hits = linesMatchingIn(file, REPEAT_COUNT_ISREPEAT_ARG_REGEX)

            assertWithMessage(
                "$fileName 안 isRepeat 인자 위치의 nativeKeyEvent.repeatCount 출현 수" +
                    "(${hits.size})가 $expected 가 아니다 — EditorScreen.kt 는 비활성 세션 처분 선행 블록 1행," +
                    " EditorKeyRouting.kt 는 handleEditorPreviewKey 의 Ctrl 갈래 1행이어야 한다. 실제=" +
                    hits.map { it.describe() }
            ).that(hits).hasSize(expected)
        }
    }

    @Test
    fun `판별식이 위조 양성 샘플을 매치하고 음성 샘플은 미매치한다`() {
        // 대문자 수신자
        assertThat(HW_READ_FAMILY_REGEX.containsMatchIn("val hidden = LocalConfiguration.current.hardKeyboardHidden"))
            .isTrue()
        // 소문자 수신자 파생 — resources.configuration.keyboard (IGNORE_CASE 부분 문자열)
        assertThat(HW_READ_FAMILY_REGEX.containsMatchIn("resources.configuration.keyboard")).isTrue()
        // 파생 식별자 — InputDeviceCompat (단어 경계 없이 매치)
        assertThat(HW_READ_FAMILY_REGEX.containsMatchIn("import androidx.core.view.InputDeviceCompat")).isTrue()
        assertThat(HW_READ_FAMILY_REGEX.containsMatchIn("val km = context.getSystemService(KeyCharacterMap::class.java)"))
            .isTrue()
        assertThat(HW_READ_FAMILY_REGEX.containsMatchIn("device.keyboardType == KEYBOARD_QWERTY")).isTrue()
        assertThat(HW_READ_FAMILY_REGEX.containsMatchIn("event.nativeKeyEvent.deviceId")).isTrue()

        // 음성 — repeatCount 자체는 family 가 아니다.
        assertThat(HW_READ_FAMILY_REGEX.containsMatchIn("keyEvent.nativeKeyEvent.repeatCount > 0")).isFalse()

        assertThat(REPEAT_COUNT_ISREPEAT_ARG_REGEX.containsMatchIn("isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0,"))
            .isTrue()
        assertThat(REPEAT_COUNT_ISREPEAT_ARG_REGEX.containsMatchIn("val r = keyEvent.nativeKeyEvent.repeatCount"))
            .isFalse()
    }

    private companion object {
        private const val MIN_SCANNED_MAIN_KT_FILES = 250
        private val EXPECTED_REPEAT_COUNT_HITS_BY_FILE = mapOf("EditorScreen.kt" to 1, "EditorKeyRouting.kt" to 1)

        /**
         * HW 키보드 연결 여부 판독 family(대소문자 무시) — `LocalConfiguration`·`.keyboardHidden`·
         * `.hardKeyboardHidden`·`configuration.keyboard`·`InputDevice`(파생 포함, 단어 경계 없음)·
         * `KeyCharacterMap`·`InputManager`·`KEYBOARD_(NOKEYS|QWERTY|12KEY)`·`HARDKEYBOARDHIDDEN`·
         * `nativeKeyEvent.(deviceId|device)`.
         */
        private val HW_READ_FAMILY_REGEX = Regex(
            """LocalConfiguration""" +
                """|\.keyboardHidden\b""" +
                """|\.hardKeyboardHidden\b""" +
                """|configuration\.keyboard\b""" +
                """|InputDevice""" +
                """|KeyCharacterMap""" +
                """|InputManager""" +
                """|KEYBOARD_(NOKEYS|QWERTY|12KEY)""" +
                """|HARDKEYBOARDHIDDEN""" +
                """|nativeKeyEvent\.(deviceId|device)\b""",
            RegexOption.IGNORE_CASE
        )

        /** `isRepeat =` 인자 위치에서 넘기는 `nativeKeyEvent.repeatCount` — 단순 텍스트 출현이 아니라 실제 인자 형태만 센다. */
        private val REPEAT_COUNT_ISREPEAT_ARG_REGEX = Regex("""isRepeat\s*=.*nativeKeyEvent\.repeatCount""")
    }
}
