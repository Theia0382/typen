package com.starpiece.docunote.data.library.recovery

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * DOCUNOTE-249 T-AC4-1 — 무검증 직렬화 표면(I-1)의 실호출 지점을 허용 집합으로 고정하는
 * 구조 게이트 (Planning §4.1.1 오라클 명세를 그대로 따른다).
 *
 * # 왜 개수 오라클이 아니라 구조 게이트인가
 *
 * `DnoteDocumentSerializer.serialize` / `deserializeForRecovery` 는 각각 도메인 검증
 * ([com.starpiece.docunote.domain.document.validation.DocumentValidator.validate]) 을 거치지
 * 않는다 — [com.starpiece.docunote.data.repository.LocalDocumentRepository] (validate 선행
 * 게이트 뒤) 와 [com.starpiece.docunote.data.library.SidecarRecoverySnapshotStore] (복구 사슬
 * 전용) 만이 이를 호출하도록 허용 집합이 고정돼 있다 — 이 밖에서 호출되면 검증 우회가 표준
 * 경로로 새어나간다(R3). 그런데 저장소 전역에는 `.serialize(` 텍스트가 KDoc 예시로도 여러
 * 곳에 등장하고(`FileManager.kt`, `SafFileBridge.kt`, `DocumentSerializer.kt`), 선언부
 * (`fun serialize(...)`)와 kotlinx `@Serializable` 의 `override fun serialize(encoder, ...)`
 * 도 같은 저장소 안에 공존한다. 이 다섯 계열이 뒤섞인 우주에서 "개수가 몇 건인가"는 성립하지
 * 않는 오라클이다 — 정한 것은 "허용 집합 밖의 **실호출 라인**이 0건인가" 뿐이다.
 *
 * # 오라클 명세 (허용 집합 밖 누수·false-RED 동시 차단)
 *
 * 1. **스캔 우주**: `git ls-files` 로 저장소 추적 파일 전수를 얻은 뒤
 *    `app/src/main/java/**/*.kt` 로 좁힌다 (zero-residue 게이트 선례 —
 *    [com.starpiece.docunote.presentation.compose.preview.DesignPreviewDocMetaResidueGateTest]
 *    동형). 테스트 소스(`app/src/test`)는 스코프 밖이다 — 그쪽의 `.serialize(` 호출은
 *    라운드트립 검증의 정당한 용법이다.
 * 2. **주석·KDoc 제외는 구조 규칙으로**: 각 라인에서 선두 공백을 제거한 뒤 `*` 또는 `//` 로
 *    시작하는 라인을 제외한다. 파일명 denylist 는 쓰지 않는다 — 특정 파일을 예외로 나열하는
 *    순간 그 파일의 신규 실호출이 무음으로 새는 경로가 열린다.
 * 3. **패턴은 수신자를 포함한 호출 형태로 앵커**: `(?<![A-Za-z])serializer\.serialize\(` /
 *    `(?<![A-Za-z])serializer\.deserializeForRecovery\(` — 수신자 식별자(`serializer`) +
 *    `.` + 메서드명 + `(` 의 리터럴 부분 문자열만 매치한다. 부정 lookbehind 는 더 긴 식별자의
 *    일부(`fooserializer.serialize(`)로 우연히 걸리는 것을 막는다.
 * 4. **판정**: 허용 집합 밖 파일의 매치 라인이 0건. 위반 시 실패 메시지에 `파일:라인:본문`
 *    전량을 출력한다.
 * 5. `deserializeForRecovery` 축은 동일 규율로 허용 집합만 다르다
 *    ([com.starpiece.docunote.data.library.SidecarRecoverySnapshotStore] 1곳).
 *
 * # false-RED 차단 (자기검사)
 *
 * 패턴이 선언부(`fun serialize(document: Document, output: OutputStream)`), kotlinx
 * override(`override fun serialize(encoder: Encoder, ...)`), 그리고 `deserialize(` 호출을
 * 매치하지 않음을 별도 테스트로 고정한다 — 그러지 않으면 이 게이트 자신이 정당한 코드를
 * 위반으로 오판(false-RED)해 denylist 로 수습하려는 압력을 만든다.
 */
class RecoverySnapshotCallSiteGateTest {

    private val repoRoot: File by lazy { findRepoRoot() }

    /** 스캔 우주 — `app/src/main/java` 하위 `.kt`, git 추적 파일 전수에서 좁힌다. */
    private val mainKotlinFiles: List<File> by lazy {
        gitLsFiles(repoRoot)
            .filter { it.startsWith("$MAIN_SOURCE_ROOT/") && it.endsWith(".kt") }
            .map { File(repoRoot, it) }
            .sortedBy { it.path }
    }

    @Test
    fun `serialize 실호출은 허용 집합 밖 0건이다`() {
        assertWithMessage("스캔 우주가 비었다 — 경로 정의가 실제 트리와 어긋났을 수 있다(vacuous green 방지)")
            .that(mainKotlinFiles.size)
            .isAtLeast(MIN_SCANNED_FILES)

        val violations = findCallSites(mainKotlinFiles, SERIALIZE_CALL_PATTERN)
            .filterNot { it.file.name in SERIALIZE_ALLOWED_FILE_NAMES }

        assertWithMessage(
            "허용 집합($SERIALIZE_ALLOWED_FILE_NAMES) 밖에서 무검증 serialize 실호출이 발견됐다" +
                " (I-1 위반) — 검증 우회 표면이 표준 경로로 샜을 수 있다. 위반 목록:\n" +
                violations.joinToString("\n") { it.describe() }
        ).that(violations).isEmpty()
    }

    @Test
    fun `deserializeForRecovery 실호출은 허용 집합 밖 0건이다`() {
        val violations = findCallSites(mainKotlinFiles, DESERIALIZE_FOR_RECOVERY_CALL_PATTERN)
            .filterNot { it.file.name in DESERIALIZE_FOR_RECOVERY_ALLOWED_FILE_NAMES }

        assertWithMessage(
            "허용 집합($DESERIALIZE_FOR_RECOVERY_ALLOWED_FILE_NAMES) 밖에서 검증 우회 read" +
                " (deserializeForRecovery) 실호출이 발견됐다 (I-1 위반) — 위반 목록:\n" +
                violations.joinToString("\n") { it.describe() }
        ).that(violations).isEmpty()
    }

    /** 패턴 자체가 선언부·override·deserialize 호출을 매치하지 않음을 고정한다(false-RED 차단). */
    @Test
    fun `패턴은 선언부·override·deserialize 호출을 매치하지 않고 실호출 형태만 매치한다`() {
        assertThat(
            SERIALIZE_CALL_PATTERN.containsMatchIn("fun serialize(document: Document, output: OutputStream)")
        ).isFalse()
        assertThat(
            SERIALIZE_CALL_PATTERN.containsMatchIn("override fun serialize(encoder: Encoder, value: String) {")
        ).isFalse()
        assertThat(SERIALIZE_CALL_PATTERN.containsMatchIn("serializer.deserialize(input)")).isFalse()
        assertThat(SERIALIZE_CALL_PATTERN.containsMatchIn("mySerializer.serialize(document, output)")).isFalse()
        assertThat(SERIALIZE_CALL_PATTERN.containsMatchIn("serializer.serialize(document, output)")).isTrue()

        assertThat(
            DESERIALIZE_FOR_RECOVERY_CALL_PATTERN.containsMatchIn(
                "fun deserializeForRecovery(input: InputStream): Document"
            )
        ).isFalse()
        assertThat(DESERIALIZE_FOR_RECOVERY_CALL_PATTERN.containsMatchIn("serializer.deserialize(input)")).isFalse()
        assertThat(
            DESERIALIZE_FOR_RECOVERY_CALL_PATTERN.containsMatchIn("serializer.deserializeForRecovery(input)")
        ).isTrue()
    }

    /**
     * 실측 pin — 현재 저장소의 알려진 실호출 지점이 정확히 허용 파일에서만 나온다(회귀 가드).
     * 허용 집합이 늘어나거나 실호출 지점이 이동하면 이 테스트가 그 시점에 갱신을 요구한다.
     */
    @Test
    fun `실측 pin — 알려진 실호출 지점이 정확히 허용 파일 집합과 일치한다`() {
        val serializeHitFiles = findCallSites(mainKotlinFiles, SERIALIZE_CALL_PATTERN).map { it.file.name }.toSet()
        assertThat(serializeHitFiles).isEqualTo(SERIALIZE_ALLOWED_FILE_NAMES)

        val deserializeForRecoveryHitFiles =
            findCallSites(mainKotlinFiles, DESERIALIZE_FOR_RECOVERY_CALL_PATTERN).map { it.file.name }.toSet()
        assertThat(deserializeForRecoveryHitFiles).isEqualTo(DESERIALIZE_FOR_RECOVERY_ALLOWED_FILE_NAMES)
    }

    private data class CallSite(val file: File, val line: Int, val text: String) {
        fun describe(): String = "${file.path}:$line: ${text.trim()}"
    }

    /** 주석·KDoc 라인(선두 공백 제거 후 `*`/`//` 시작)을 구조적으로 제외하고 패턴을 매치한다. */
    private fun findCallSites(files: List<File>, pattern: Regex): List<CallSite> =
        files.flatMap { file ->
            file.readLines(Charsets.UTF_8).mapIndexedNotNull { index, rawLine ->
                val trimmed = rawLine.trimStart()
                if (trimmed.startsWith("*") || trimmed.startsWith("//")) return@mapIndexedNotNull null
                if (!pattern.containsMatchIn(rawLine)) return@mapIndexedNotNull null
                CallSite(file, index + 1, rawLine)
            }
        }

    private fun gitLsFiles(root: File): List<String> {
        val process = ProcessBuilder("git", "ls-files")
            .directory(root)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "git ls-files 실행 실패(exit=$exitCode): $output" }
        val paths = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
        check(paths.isNotEmpty()) { "git ls-files 산출이 비었다 — 스캔 우주 정의가 성립하지 않는다" }
        return paths
    }

    private fun findRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            val candidate = dir ?: error("리포지토리 루트를 찾지 못했다 (settings.gradle.kts 부재)")
            if (File(candidate, "settings.gradle.kts").isFile) return candidate
            dir = candidate.parentFile
        }
        error("리포지토리 루트(settings.gradle.kts 위치)를 찾지 못했다 (시작 위치: ${System.getProperty("user.dir")})")
    }

    private companion object {
        private const val MAIN_SOURCE_ROOT = "app/src/main/java"

        /** 스캔 우주가 절반 이하로 줄면 우주 정의 결함이라는 vacuous-green 하한. */
        private const val MIN_SCANNED_FILES = 200

        /** 수신자(`serializer`) + `.serialize(` 리터럴 앵커 — 선언부/override 는 형태가 달라 매치되지 않는다. */
        private val SERIALIZE_CALL_PATTERN = Regex("""(?<![A-Za-z])serializer\.serialize\(""")

        /** 수신자(`serializer`) + `.deserializeForRecovery(` 리터럴 앵커. */
        private val DESERIALIZE_FOR_RECOVERY_CALL_PATTERN = Regex("""(?<![A-Za-z])serializer\.deserializeForRecovery\(""")

        private val SERIALIZE_ALLOWED_FILE_NAMES = setOf(
            "LocalDocumentRepository.kt",
            "SidecarRecoverySnapshotStore.kt",
        )

        private val DESERIALIZE_FOR_RECOVERY_ALLOWED_FILE_NAMES = setOf(
            "SidecarRecoverySnapshotStore.kt",
        )
    }
}
