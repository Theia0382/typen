package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * design-preview 채널의 소스·산출물 텍스트에 **문서 절 좌표 기호(`§`)** 가 남지 않았음을 상시
 * 검사한다.
 *
 * 코드 주석·KDoc·규약 문서는 자기 완결적이어야 한다 — 외부 설계 문서의 절 번호를 가리키는
 * 좌표는 그 문서가 개정되는 순간 무음으로 어긋나고, 독자가 근거를 확인할 수단도 잃는다. 같은
 * 이유로 `§식별자` 형태의 dangling 참조(KDoc 링크가 아닌 임의 기호 접두)도 금지한다.
 *
 * **검사 방식은 denylist 가 아니라 구조적 정규식 family + force-text 우주 전수다.** 알려진
 * 지점 목록을 소거하는 방식은 목록 밖 신규 유입이 누수되므로, 우주(아래 [SCAN_ROOTS])의 전
 * 파일을 바이트로 읽어 `§` 계열 정규식 2종(`§` 뒤 숫자 = 절 좌표 / `§` 뒤 비숫자 = dangling
 * 참조)을 적용하고 히트 0 을 단언한다.
 *
 * **vacuity 방지**: 스캔 우주가 조용히 비어버리면(경로 오타·디렉터리 이동) 히트 0 은 무의미
 * 하므로, 스캔한 파일 수의 하한을 함께 pin 한다.
 */
class DesignPreviewDocMetaResidueGateTest {

    private val repoRoot: File by lazy { DesignPreviewFontEmbed.findRepoRoot() }

    /**
     * 스캔 우주 — **git 이 커밋 대상으로 보는 파일**(추적 중 + 미추적이되 무시 대상 아님)로
     * 한정한다. 파일시스템 walk 만 쓰면 무시 대상 로컬 생성물까지 섞여 잔재와 무관한 증감으로
     * 등호 pin 이 RED 가 되고, 추적 파일만 보면 아직 커밋되지 않은 신규 소스가 우주 밖으로
     * 새어 잔재 검사를 피해 간다.
     */
    private val scannedFiles: List<File> by lazy {
        val tracked = gitTrackedPaths()
        SCAN_ROOTS.flatMap { root ->
            val dir = File(repoRoot, root.path)
            check(dir.isDirectory) { "스캔 우주 디렉터리를 찾지 못했다: ${dir.path}" }
            tracked.asSequence()
                .filter { it.startsWith(root.path + "/") }
                .map { File(repoRoot, it) }
                .filter { it.isFile && root.matches(it) && it.name != SELF_FILE_NAME }
                .sortedBy { it.path }
                .toList()
        }
    }

    /**
     * 커밋 대상 파일 경로 전수(저장소 루트 상대) — 추적 파일(`--cached`)과 미추적이되 무시
     * 대상이 아닌 파일(`--others --exclude-standard`)의 합집합이다.
     */
    private fun gitTrackedPaths(): List<String> {
        val process = ProcessBuilder("git", "ls-files", "--cached", "--others", "--exclude-standard")
            .directory(repoRoot)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "git ls-files 실행 실패(exit=$exitCode): $output" }
        val paths = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
        check(paths.isNotEmpty()) { "git ls-files 산출이 비었다 — 스캔 우주 정의가 성립하지 않는다" }
        return paths
    }

    @Test
    fun `preview 소스·산출물에 문서 절 좌표 기호가 남아 있지 않다`() {
        assertWithMessage("스캔 우주가 비었다 — 경로 정의가 실제 트리와 어긋났을 수 있다(vacuous green 방지)")
            .that(scannedFiles.size)
            .isAtLeast(MIN_SCANNED_FILES)

        assertWithMessage(
            "스캔 우주 파일 수가 정확 등호 pin(${EXPECTED_SCANNED_FILE_COUNT})과 다르다 — " +
                "파일이 늘거나 줄면 이 pin 을 그 시점 실측으로 갱신할 것(서사 숫자 대신 기계 등호로 우주 크기를 봉인)"
        ).that(scannedFiles.size).isEqualTo(EXPECTED_SCANNED_FILE_COUNT)

        val residue = scannedFiles.flatMap { file -> residueIn(file.readText(Charsets.UTF_8), relativePath(file)) }

        assertWithMessage(
            "문서 절 좌표·dangling 기호 참조가 잔존한다 — 자기 완결적 서술(WHAT/WHY)이나 KDoc 링크로 교체할 것"
        ).that(residue).isEmpty()
    }

    @Test
    fun `위장 주입 — 절 좌표와 dangling 참조를 모두 검출한다`() {
        val forged = """
            /** 근거는 §2.7.1 을 참고한다. */
            // §ANDROID_TEST_ROW_IDS 참고
            /** 정상 문면 — 절 좌표 없음. */
        """.trimIndent()

        val residue = residueIn(forged, "forged.kt")

        assertThat(residue).hasSize(2)
        assertThat(residue.single { it.contains("§2.7.1") }).contains("forged.kt")
        assertThat(residue.single { it.contains("§ANDROID_TEST_ROW_IDS") }).contains("forged.kt")
    }

    private fun relativePath(file: File): String =
        file.absolutePath.removePrefix(repoRoot.absolutePath).trimStart('/')

    private companion object {

        /** 절 좌표(`§` + 숫자)와 dangling 기호 참조(`§` + 비숫자) 두 계열. */
        private val RESIDUE_PATTERNS = listOf(
            Regex("""§[0-9][0-9.]*"""),
            Regex("""§[^0-9\s]\S*""")
        )

        /**
         * 스캔 우주 — preview 패키지의 **두 소스셋 전건** + 산출물/규약 디렉터리.
         * 어느 한 소스셋만 담으면 나머지에서 유입된 잔재가 무음 통과한다.
         */
        private val SCAN_ROOTS = listOf(
            ScanRoot("app/src/test/java/com/starpiece/docunote/presentation/compose/preview", setOf("kt")),
            ScanRoot("app/src/androidTest/java/com/starpiece/docunote/presentation/compose/preview", setOf("kt")),
            ScanRoot("docs/design-preview", setOf("md", "html", "txt"))
        )

        /**
         * 이 게이트 자신은 우주에서 제외한다 — 판정 정규식과 위장 주입 리터럴이 검출 대상 기호를
         * 필연적으로 포함하므로, 포함하면 게이트가 자기 자신만 보고 상시 RED 가 된다. 대신
         * 위장 주입 테스트가 판정 로직의 검출력을 별도로 실증한다.
         */
        private const val SELF_FILE_NAME = "DesignPreviewDocMetaResidueGateTest.kt"

        /** 스캔 우주가 절반 이하로 줄면 우주 정의 결함이라는 vacuous-green 하한. */
        private const val MIN_SCANNED_FILES = 40

        /**
         * 스캔 우주 파일 수 정확 등호 pin — 서사적 구성 분해(소스셋별 개수 손계산)가 아니라
         * 파일 증감 Stage 마다 그 시점 실측으로 갱신하는 기계 pin 이다(fail-loud 마찰이 의도된
         * 결정 사유 — 우주 축소가 조용히 통과하지 않게 한다). 파일 증감 Stage 마다 이 값을
         * 실측 갱신할 것.
         */
        private const val EXPECTED_SCANNED_FILE_COUNT = 91

        private fun residueIn(text: String, path: String): List<String> =
            RESIDUE_PATTERNS.flatMap { pattern ->
                pattern.findAll(text).map { match ->
                    val line = text.take(match.range.first).count { it == '\n' } + 1
                    "$path:$line — ${match.value}"
                }
            }.distinct()
    }

    private data class ScanRoot(val path: String, val extensions: Set<String>) {
        fun matches(file: File): Boolean = file.extension.lowercase() in extensions
    }
}
