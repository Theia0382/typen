package com.starpiece.docunote.data.library.recovery

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Before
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
 * 않는 오라클이다 — 정한 것은 "허용 집합 밖의 **실호출**이 0건인가" 뿐이다.
 *
 * # 오라클 명세 (허용 집합 밖 누수·false-RED 동시 차단)
 *
 * 1. **스캔 우주**: `git ls-files --cached --others --exclude-standard` 로 저장소 추적 +
 *    미추적(스테이징 전) 파일 전수를 얻은 뒤 `app/src/main/java/**/*.kt` 로 좁힌다
 *    (zero-residue 게이트 선례 —
 *    [com.starpiece.docunote.presentation.compose.preview.DesignPreviewDocMetaResidueGateTest]
 *    동형 — `--others --exclude-standard` 로 신설(미스테이징) 파일까지 포함해, developer 가
 *    Stage 안에서 이 테스트를 도는 시점에도 빈틈이 없게 한다). 테스트 소스(`app/src/test`)는
 *    스코프 밖이다 — 그쪽의 `.serialize(` 호출은 라운드트립 검증의 정당한 용법이다.
 * 2. **주석·KDoc 제외는 구조 규칙으로**: 각 라인에서 선두 공백을 제거한 뒤 `*` 또는 `//` 로
 *    시작하는 라인을 제외한다(내용을 빈 라인으로 치환 — 개행 구조·라인 번호는 보존). 파일명
 *    denylist 는 쓰지 않는다 — 특정 파일을 예외로 나열하는 순간 그 파일의 신규 실호출이
 *    무음으로 새는 경로가 열린다.
 * 3. **패턴은 수신자를 포함한 호출 형태로 앵커, 수신자 식별자는 임의**: 특정 변수명
 *    (`serializer`)에 고정하지 않는다 — 리터럴 수신자로 고정하면 다른 이름의 수신자
 *    (예: `dnoteSerializer.serialize(`)가 허용 집합 밖에서 호출돼도 새어나간다. 패턴은
 *    `(?<![A-Za-z0-9_])[A-Za-z_][A-Za-z0-9_]*\s*\.\s*serialize\(` /
 *    `...deserializeForRecovery\(` — 식별자 + `.` + 메서드명 + `(` 형태를 매치하며, `\s*`가
 *    개행도 포함하므로(전체 파일 텍스트에 매치) 줄바꿈된 호출(`serializer\n    .serialize(...)`)
 *    도 놓치지 않는다. 부정 lookbehind 는 더 긴 식별자의 일부로 우연히 걸리는 것을 막는다.
 * 4. **판정은 저장소 상대 경로 등호**: 허용 집합을 파일명(basename)이 아니라 저장소 상대
 *    경로로 고정한다 — basename 판정은 다른 위치에 같은 이름의 새 파일이 생기면 그 파일의
 *    무검증 실호출이 자동 면제되는 구멍을 연다. 위반 시 실패 메시지에 `경로:라인:본문` 전량을
 *    출력한다.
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

    /** 스캔 우주 — `app/src/main/java` 하위 `.kt`, git 추적+미추적 파일 전수에서 좁힌다. */
    private val mainKotlinFiles: List<File> by lazy {
        gitLsFiles(repoRoot)
            .filter { it.startsWith("$MAIN_SOURCE_ROOT/") && it.endsWith(".kt") }
            .map { File(repoRoot, it) }
            .sortedBy { it.path }
    }

    /** vacuous-green 하한 — 두 축 모두 이 우주 위에서 판정하므로 매 테스트 앞에 검사한다. */
    @Before
    fun verifyScanUniverseIsNotVacuous() {
        assertWithMessage("스캔 우주가 하한(${MIN_SCANNED_FILES}) 미만이다 — 경로 정의가 실제 트리와 어긋났을 수 있다(vacuous green 방지)")
            .that(mainKotlinFiles.size)
            .isAtLeast(MIN_SCANNED_FILES)
    }

    @Test
    fun `serialize 실호출은 허용 집합 밖 0건이다`() {
        val violations = findCallSites(mainKotlinFiles, SERIALIZE_CALL_PATTERN)
            .filterNot { it.relativePath in SERIALIZE_ALLOWED_PATHS }

        assertWithMessage(
            "허용 집합($SERIALIZE_ALLOWED_PATHS) 밖에서 무검증 serialize 실호출이 발견됐다" +
                " (I-1 위반) — 검증 우회 표면이 표준 경로로 샜을 수 있다. 위반 목록:\n" +
                violations.joinToString("\n") { it.describe() }
        ).that(violations).isEmpty()
    }

    @Test
    fun `deserializeForRecovery 실호출은 허용 집합 밖 0건이다`() {
        val violations = findCallSites(mainKotlinFiles, DESERIALIZE_FOR_RECOVERY_CALL_PATTERN)
            .filterNot { it.relativePath in DESERIALIZE_FOR_RECOVERY_ALLOWED_PATHS }

        assertWithMessage(
            "허용 집합($DESERIALIZE_FOR_RECOVERY_ALLOWED_PATHS) 밖에서 검증 우회 read" +
                " (deserializeForRecovery) 실호출이 발견됐다 (I-1 위반) — 위반 목록:\n" +
                violations.joinToString("\n") { it.describe() }
        ).that(violations).isEmpty()
    }

    /** 패턴 자체가 선언부·override·deserialize 호출을 매치하지 않고, 임의 수신자·줄바꿈 호출은 매치함을 고정한다(false-RED 차단). */
    @Test
    fun `패턴은 선언부·override·deserialize 호출을 매치하지 않고 임의 수신자·줄바꿈 호출은 매치한다`() {
        assertThat(
            SERIALIZE_CALL_PATTERN.containsMatchIn("fun serialize(document: Document, output: OutputStream)")
        ).isFalse()
        assertThat(
            SERIALIZE_CALL_PATTERN.containsMatchIn("override fun serialize(encoder: Encoder, value: String) {")
        ).isFalse()
        assertThat(SERIALIZE_CALL_PATTERN.containsMatchIn("serializer.deserialize(input)")).isFalse()
        // 리터럴 수신자 고정이 아니므로 임의 식별자 수신자를 모두 매치한다.
        assertThat(SERIALIZE_CALL_PATTERN.containsMatchIn("mySerializer.serialize(document, output)")).isTrue()
        assertThat(SERIALIZE_CALL_PATTERN.containsMatchIn("dnoteSerializer.serialize(document, output)")).isTrue()
        assertThat(SERIALIZE_CALL_PATTERN.containsMatchIn("serializer.serialize(document, output)")).isTrue()
        // 개행 사이 수신자.메서드 호출(줄바꿈 스타일)도 매치한다 — \s* 가 개행을 포함한다.
        assertThat(
            SERIALIZE_CALL_PATTERN.containsMatchIn("serializer\n    .serialize(document, output)")
        ).isTrue()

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
     * 실측 pin — 현재 저장소의 알려진 실호출 지점이 정확히 허용 경로에서만 나온다(회귀 가드).
     * 허용 집합이 늘어나거나 실호출 지점이 이동하면 이 테스트가 그 시점에 갱신을 요구한다.
     */
    @Test
    fun `실측 pin — 알려진 실호출 지점이 정확히 허용 경로 집합과 일치한다`() {
        val serializeHitPaths = findCallSites(mainKotlinFiles, SERIALIZE_CALL_PATTERN).map { it.relativePath }.toSet()
        assertThat(serializeHitPaths).isEqualTo(SERIALIZE_ALLOWED_PATHS)

        val deserializeForRecoveryHitPaths =
            findCallSites(mainKotlinFiles, DESERIALIZE_FOR_RECOVERY_CALL_PATTERN).map { it.relativePath }.toSet()
        assertThat(deserializeForRecoveryHitPaths).isEqualTo(DESERIALIZE_FOR_RECOVERY_ALLOWED_PATHS)
    }

    private data class CallSite(val relativePath: String, val line: Int, val text: String) {
        fun describe(): String = "$relativePath:$line: ${text.trim()}"
    }

    /**
     * 파일 전체 텍스트에 패턴을 매치한다(라인 단위가 아니다) — `\s*` 가 개행을 포함하므로
     * 줄바꿈된 수신자.메서드 호출도 매치 대상에 든다. 주석·KDoc 라인(선두 공백 제거 후
     * `*`/`//` 시작)은 매치 전에 빈 문자열로 치환해 제외하되, 라인 수·개행 위치는 그대로
     * 보존해 매치 오프셋에서 보고용 라인 번호를 정확히 역산할 수 있게 한다.
     */
    private fun findCallSites(files: List<File>, pattern: Regex): List<CallSite> =
        files.flatMap { file -> findCallSitesInFile(file, pattern) }

    private fun findCallSitesInFile(file: File, pattern: Regex): List<CallSite> {
        val rawLines = file.readLines(Charsets.UTF_8)
        val cleanedLines = rawLines.map { rawLine ->
            val trimmed = rawLine.trimStart()
            if (trimmed.startsWith("*") || trimmed.startsWith("//")) "" else rawLine
        }
        val text = cleanedLines.joinToString("\n")
        // 각 라인의 시작 오프셋(0-based) — 매치 오프셋에서 라인 번호를 역산하는 데 쓴다.
        val lineStartOffsets = IntArray(cleanedLines.size)
        var offset = 0
        for (i in cleanedLines.indices) {
            lineStartOffsets[i] = offset
            offset += cleanedLines[i].length + 1 // +1 은 join 이 넣은 '\n'
        }
        val relativePath = file.path.removePrefix(repoRoot.path + File.separator).replace(File.separatorChar, '/')

        return pattern.findAll(text).map { match ->
            val lineIndex = lineIndexForOffset(lineStartOffsets, match.range.first)
            CallSite(relativePath, lineIndex + 1, rawLines[lineIndex].trim())
        }.toList()
    }

    /** [offset] 이하인 마지막 라인 시작 오프셋의 인덱스를 반환한다(선형 탐색 — 파일 규모상 충분). */
    private fun lineIndexForOffset(lineStartOffsets: IntArray, offset: Int): Int {
        var result = 0
        for (i in lineStartOffsets.indices) {
            if (lineStartOffsets[i] <= offset) result = i else break
        }
        return result
    }

    private fun gitLsFiles(root: File): List<String> {
        val process = ProcessBuilder("git", "ls-files", "--cached", "--others", "--exclude-standard")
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

        /** 스캔 우주가 이 값 미만이면 경로 정의 결함이라는 vacuous-green 하한(실측 우주는 이보다 충분히 크다). */
        private const val MIN_SCANNED_FILES = 200

        /** 임의 식별자 수신자 + `.` + 메서드명 + `(` 앵커 — 선언부/override 는 형태가 달라 매치되지 않는다. */
        private const val RECEIVER_PREFIX = """(?<![A-Za-z0-9_])[A-Za-z_][A-Za-z0-9_]*\s*\.\s*"""

        private val SERIALIZE_CALL_PATTERN = Regex(RECEIVER_PREFIX + """serialize\(""")

        private val DESERIALIZE_FOR_RECOVERY_CALL_PATTERN = Regex(RECEIVER_PREFIX + """deserializeForRecovery\(""")

        private val SERIALIZE_ALLOWED_PATHS = setOf(
            "app/src/main/java/com/starpiece/docunote/data/repository/LocalDocumentRepository.kt",
            "app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt",
        )

        private val DESERIALIZE_FOR_RECOVERY_ALLOWED_PATHS = setOf(
            "app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt",
        )
    }
}
