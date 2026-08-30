package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * design-preview 채널의 소스·산출물 텍스트에 **문서 절 좌표 기호(`§`)** 와 **결정 인용
 * (`D\d+=`)** 이 root 성격에 맞지 않게 남지 않았음을 상시 검사한다.
 *
 * 코드 주석·KDoc·규약 문서는 자기 완결적이어야 한다 — 외부 설계 문서의 절 번호를 가리키는
 * 좌표는 그 문서가 개정되는 순간 무음으로 어긋나고, 독자가 근거를 확인할 수단도 잃는다. 같은
 * 이유로 `§식별자` 형태의 dangling 참조(KDoc 링크가 아닌 임의 기호 접두)도 금지한다.
 *
 * **root 별 패턴 사상** — `docs/design-preview`(배포 산출물·규약 root)는 절 좌표(`§`) 계열과
 * 결정 인용(`D\d+=`) 계열을 모두 금지하고, 두 test 소스셋(`app/src/test`·`app/src/androidTest`)
 * 은 절 좌표(`§`) 계열만 금지한다. 비대칭 사유: 배포 산출물은 독자에게 자기완결적이어야
 * 하고(외부 좌표는 그 문서가 개정되는 순간 dangling 이 된다), 테스트 KDoc 의 결정 인용은
 * 판정 근거의 provenance 라 보유가 정당하다(그 결정 원문은 Worklog 에 영구 보존된다).
 *
 * **검사 방식은 denylist 가 아니라 구조적 정규식 family + force-text 우주 전수다.** 알려진
 * 지점 목록을 소거하는 방식은 목록 밖 신규 유입이 누수되므로, 우주(아래 [SCAN_ROOTS])의 전
 * 파일을 바이트로 읽어 root 별 적용 패턴을 대입하고 히트 0 을 단언한다.
 *
 * **원장 JSON 은 스캔 우주 밖이다** — 확장자 denylist 로 뺀 것이 아니라 **파일 성격 기준**
 * 이다. 채록 원장 JSON(`dn-rv-ledger-*.json`)은 SHA 로 봉인된 편집 불가 증거 데이터라, 그
 * 안에 남는 결정 인용·이슈 좌표는 "그 순간의 채록을 식별하는 데이터"이지 코드 주석의 dangling
 * 참조가 아니다. [SCAN_ROOTS] 의 확장자 집합이 애초 `json` 을 포함하지 않으므로 이 성격
 * 판단이 무음으로 무너지지 않는다. 이 제외는 "어차피 히트가 없다" 는 편의 판단이 아니라
 * 실효 판단이다 — 원장 파일에는 채록 시점을 식별하는 결정 인용이 실제로 들어 있어(현
 * 저장소 실측: `D\d+=` 계열 1건, `§` 계열 0건), 확장자 집합에 `json` 을 넣으면 봉인된
 * 증거 데이터가 그대로 RED 를 유발한다. 따라서 확장자 집합에 `json` 을 추가하지 않는다.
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
     * 새어 잔재 검사를 피해 간다. 파일마다 그 root 의 적용 패턴([ScanRoot.patterns])을 함께
     * 들고 있어, 잔재 판정이 root 별 패턴 사상을 그대로 반영한다.
     */
    private val scannedEntries: List<Pair<File, ScanRoot>> by lazy {
        val tracked = gitTrackedPaths()
        SCAN_ROOTS.flatMap { root ->
            val dir = File(repoRoot, root.path)
            check(dir.isDirectory) { "스캔 우주 디렉터리를 찾지 못했다: ${dir.path}" }
            tracked.asSequence()
                .filter { it.startsWith(root.path + "/") }
                .map { File(repoRoot, it) }
                .filter { it.isFile && root.matches(it) && it.name != SELF_FILE_NAME }
                .sortedBy { it.path }
                .map { it to root }
                .toList()
        }
    }

    private val scannedFiles: List<File> by lazy { scannedEntries.map { it.first } }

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
    fun `preview 소스·산출물에 문서 절 좌표·결정 인용 기호가 root 사상대로 남아 있지 않다`() {
        assertWithMessage("스캔 우주가 비었다 — 경로 정의가 실제 트리와 어긋났을 수 있다(vacuous green 방지)")
            .that(scannedFiles.size)
            .isAtLeast(MIN_SCANNED_FILES)

        assertWithMessage(
            "스캔 우주 파일 수가 정확 등호 pin(${EXPECTED_SCANNED_FILE_COUNT})과 다르다 — " +
                "파일이 늘거나 줄면 이 pin 을 그 시점 실측으로 갱신할 것(서사 숫자 대신 기계 등호로 우주 크기를 봉인)"
        ).that(scannedFiles.size).isEqualTo(EXPECTED_SCANNED_FILE_COUNT)

        val residue = scannedEntries.flatMap { (file, root) ->
            residueIn(file.readText(Charsets.UTF_8), relativePath(file), root.patterns)
        }

        assertWithMessage(
            "문서 절 좌표·결정 인용·dangling 기호 참조가 root 사상을 어기고 잔존한다 — " +
                "자기 완결적 서술(WHAT/WHY)이나 KDoc 링크로 교체할 것"
        ).that(residue).isEmpty()
    }

    @Test
    fun `위장 주입 — 절 좌표와 dangling 참조를 모두 검출한다`() {
        val forged = """
            /** 근거는 §2.7.1 을 참고한다. */
            // §ANDROID_TEST_ROW_IDS 참고
            /** 정상 문면 — 절 좌표 없음. */
        """.trimIndent()

        val residue = residueIn(forged, "forged.kt", SECTION_COORDINATE_PATTERNS)

        assertThat(residue).hasSize(2)
        assertThat(residue.single { it.contains("§2.7.1") }).contains("forged.kt")
        assertThat(residue.single { it.contains("§ANDROID_TEST_ROW_IDS") }).contains("forged.kt")
    }

    @Test
    fun `위장 주입 — 결정 인용 family 는 docs root 패턴에서 검출된다`() {
        val forged = "// 참고: D24=A — 손계산 독립 리터럴"

        val residue = residueIn(forged, "forged.md", DOCS_ROOT_PATTERNS)

        assertThat(residue).hasSize(1)
        assertThat(residue.single()).contains("D24=")
    }

    @Test
    fun `위장 주입 — 결정 인용 family 는 test root 패턴에서 미검출이다(판정 근거 provenance 보유가 정당)`() {
        val forged = "// 참고: D24=A — 손계산 독립 리터럴"

        val residue = residueIn(forged, "forged.kt", TEST_ROOT_PATTERNS)

        assertThat(residue).isEmpty()
    }

    /**
     * root → 패턴 사상 자체를 결속한다 — 위 두 위장 주입은 패턴 리스트를 직접 인자로 넘겨
     * **패턴의 검출력**만 실증하므로, [SCAN_ROOTS] 항목의 `patterns` 인자가 서로 뒤바뀌어도
     * (docs root 에 test root 패턴이 매달려도) 잔재 0건·파일 수 pin·위장 주입 전건이 그대로
     * GREEN 이다. 그 무음 역전을 이 단언이 닫는다 — 비대칭 사상이 실제 배선에 존재함을 본다.
     */
    @Test
    fun `SCAN_ROOTS 의 root 별 패턴 사상이 비대칭 배선 그대로다`() {
        val docsRoot = SCAN_ROOTS.single { it.path == "docs/design-preview" }
        val testRoots = SCAN_ROOTS.filter { it.path.startsWith("app/src/") }

        assertWithMessage("docs root 에 결정 인용 패턴이 매달려 있지 않다 — 배포 산출물 자기완결 축이 소실됐다")
            .that(docsRoot.patterns).contains(DECISION_CITATION_PATTERN)
        assertWithMessage("test root 우주가 비었다 — 사상 결속이 vacuous 하다")
            .that(testRoots).hasSize(2)
        for (root in testRoots) {
            assertWithMessage("test root '${root.path}' 에 결정 인용 패턴이 매달렸다 — provenance 보유가 부당 RED 가 된다")
                .that(root.patterns).doesNotContain(DECISION_CITATION_PATTERN)
        }
        for (root in SCAN_ROOTS) {
            assertWithMessage("root '${root.path}' 에 절 좌표 패턴이 전건 매달려 있지 않다")
                .that(root.patterns).containsAtLeastElementsIn(SECTION_COORDINATE_PATTERNS)
        }
    }

    private fun relativePath(file: File): String =
        file.absolutePath.removePrefix(repoRoot.absolutePath).trimStart('/')

    private companion object {

        /** 절 좌표(`§` + 숫자)와 dangling 기호 참조(`§` + 비숫자) 두 계열 — 전 root 공통 적용. */
        private val SECTION_COORDINATE_PATTERNS = listOf(
            Regex("""§[0-9][0-9.]*"""),
            Regex("""§[^0-9\s]\S*""")
        )

        /** 결정 인용(`D` + 숫자 + `=`) — `docs/design-preview` root 한정 적용. */
        private val DECISION_CITATION_PATTERN = Regex("""D[0-9]+=""")

        /** 두 test 소스셋(`app/src/test`·`app/src/androidTest`)의 적용 패턴 — 절 좌표만. */
        private val TEST_ROOT_PATTERNS = SECTION_COORDINATE_PATTERNS

        /** `docs/design-preview`(배포 산출물·규약) root 의 적용 패턴 — 절 좌표 + 결정 인용. */
        private val DOCS_ROOT_PATTERNS = SECTION_COORDINATE_PATTERNS + DECISION_CITATION_PATTERN

        /**
         * 스캔 우주 — preview 패키지의 **두 소스셋 전건** + 산출물/규약 디렉터리. 어느 한
         * 소스셋만 담으면 나머지에서 유입된 잔재가 무음 통과한다. `docs/design-preview` 는
         * `js`(RV 채록 스니펫)를 포함한다 — 배포 산출물·도구 스크립트가 이 확장자로도
         * 존재하므로 문자 확장자 축을 여기서 편입하지 않으면 그 스크립트가 우주 밖으로 샌다.
         */
        private val SCAN_ROOTS = listOf(
            ScanRoot(
                "app/src/test/java/com/starpiece/docunote/presentation/compose/preview",
                setOf("kt"),
                TEST_ROOT_PATTERNS
            ),
            ScanRoot(
                "app/src/androidTest/java/com/starpiece/docunote/presentation/compose/preview",
                setOf("kt"),
                TEST_ROOT_PATTERNS
            ),
            ScanRoot(
                "docs/design-preview",
                setOf("md", "html", "txt", "js"),
                DOCS_ROOT_PATTERNS
            )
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
        private const val EXPECTED_SCANNED_FILE_COUNT = 101

        private fun residueIn(text: String, path: String, patterns: List<Regex>): List<String> =
            patterns.flatMap { pattern ->
                pattern.findAll(text).map { match ->
                    val line = text.take(match.range.first).count { it == '\n' } + 1
                    "$path:$line — ${match.value}"
                }
            }.distinct()
    }

    private data class ScanRoot(val path: String, val extensions: Set<String>, val patterns: List<Regex>) {
        fun matches(file: File): Boolean = file.extension.lowercase() in extensions
    }
}
