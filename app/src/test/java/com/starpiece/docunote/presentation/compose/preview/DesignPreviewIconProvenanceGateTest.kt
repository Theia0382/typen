package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 목업이 SVG 로 미러하는 아이콘의 **대응 사상**을 기계 결속한다 — 지금까지 이 사상은 생성기
 * KDoc 산문(글리프 ↔ `ImageVector` 심볼 ↔ 실코드 지점)으로만 존재해, 실코드가 다른 아이콘으로
 * 바뀌거나 심볼명이 오기재돼도 아무 게이트가 알아채지 못했다.
 *
 * 세 축을 본다:
 * - **축① 심볼 실재** — 각 `ICON_D_*` 상수 KDoc 이 지목하는 `ImageVector` 심볼명이, 같은 KDoc 이
 *   지목하는 실코드 파일에서 실제로 사용되는지 확인한다. 실코드가 다른 아이콘으로 교체되면
 *   목업이 무음으로 stale 이 되는 경로를 닫는다.
 * - **축② 파일 실재** — 지목된 실코드 파일이 존재하는지 fail-loud 로 확인한다(경로 이동 검출).
 * - **축③ provenance 버전 결속** — `d` 리터럴 원천을 공시하는 주석의 compose BOM 버전 표기가
 *   빌드 스크립트의 BOM 좌표와 같은지 확인한다. BOM 이 올라가면 아이콘 path 재실측이
 *   필요한데, 그 강제가 버전 상수 결속 하나에만 걸려 있으면 provenance 주석 표기가 조용히
 *   낡는다.
 *
 * 우주는 손목록이 아니라 생성기 소스에서 구조적으로 유도한다 — `ICON_D_*` 상수 전수를 정규식
 * 으로 뽑고, 개수 하한 pin 으로 추출 무음 실패(vacuous green)를 막는다.
 */
class DesignPreviewIconProvenanceGateTest {

    private val repoRoot: File by lazy { DesignPreviewFontEmbed.findRepoRoot() }

    private val generatorSource: String by lazy {
        File(repoRoot, GENERATOR_PATH).also {
            check(it.isFile) { "생성기 소스를 찾지 못했다: ${it.path}" }
        }.readText(Charsets.UTF_8)
    }

    private val entries: List<IconEntry> by lazy { extractIconEntries(generatorSource) }

    @Test
    fun `아이콘 상수 전수가 대응 심볼과 실코드 지점을 KDoc 으로 공시한다`() {
        assertWithMessage("ICON_D_* 상수 추출이 무음 실패했다 — 선언 형태가 바뀌었을 수 있다")
            .that(entries.size).isAtLeast(MIN_ICON_CONSTANTS)

        val withoutSymbol = entries.filter { it.symbols.isEmpty() }
        assertWithMessage("대응 심볼 공시가 없는 아이콘 상수: ${withoutSymbol.map { it.name }}")
            .that(withoutSymbol).isEmpty()

        val withoutSite = entries.filter { it.siteFiles.isEmpty() }
        assertWithMessage("실코드 지점 공시가 없는 아이콘 상수: ${withoutSite.map { it.name }}")
            .that(withoutSite).isEmpty()
    }

    @Test
    fun `공시된 실코드 지점 파일이 실재하고 그 파일이 공시된 대응 심볼을 사용한다`() {
        val violations = mutableListOf<String>()
        for (entry in entries) {
            for (fileName in entry.siteFiles) {
                val file = mainSourceFile(fileName)
                if (file == null) {
                    violations += "${entry.name}: 공시 파일 $fileName 을 app/src/main 에서 찾지 못했다"
                    continue
                }
                if (!usesAnySymbol(file.readText(Charsets.UTF_8), entry.symbols)) {
                    violations += "${entry.name}: $fileName 이 공시 심볼 ${entry.symbols} 중 어느 것도 " +
                        "사용하지 않는다(실코드 교체·오기재)"
                }
            }
        }
        assertWithMessage("아이콘 대응 사상 위반 ${violations.size}건:\n${violations.joinToString("\n")}")
            .that(violations).isEmpty()
    }

    @Test
    fun `path 리터럴 provenance 주석의 BOM 버전 표기가 빌드 스크립트 BOM 좌표와 일치한다`() {
        val declared = Regex("""compose-bom\s+(\d{4}\.\d{2}\.\d{2})""").find(generatorSource)
            ?: error("생성기 provenance 주석에서 compose BOM 버전 표기를 찾지 못했다 — 공시 누락")
        val buildScript = File(repoRoot, BUILD_GRADLE_PATH).readText(Charsets.UTF_8)
        val actual = Regex("""androidx\.compose:compose-bom:(\d{4}\.\d{2}\.\d{2})""").find(buildScript)
            ?: error("빌드 스크립트에서 compose-bom 좌표를 찾지 못했다")

        assertWithMessage(
            "아이콘 path 리터럴 provenance 주석의 BOM 표기(${declared.groupValues[1]})가 " +
                "실제 BOM(${actual.groupValues[1]})과 다르다 — 아이콘 재실측 없이 BOM 이 올라갔거나 표기가 낡았다"
        ).that(declared.groupValues[1]).isEqualTo(actual.groupValues[1])
    }

    /** 자기검증 RED — 공시 심볼을 위조하면 **실 판정 함수**가 불일치를 보고하는지 확인한다. */
    @Test
    fun `자기검증 - 심볼 공시를 위조하면 대응 사상 검사가 검출한다`() {
        val entry = entries.first()
        val file = entry.siteFiles.firstNotNullOfOrNull { mainSourceFile(it) }
        assertThat(file).isNotNull()
        val text = file!!.readText(Charsets.UTF_8)

        assertWithMessage("기준선 미성립 — 실 공시 심볼이 실코드에서 확인되지 않는다")
            .that(usesAnySymbol(text, entry.symbols)).isTrue()
        assertWithMessage("위조 심볼이 판정 함수에서 검출되지 않았다 — 게이트가 vacuous 하다")
            .that(usesAnySymbol(text, listOf("Icons.Filled.NonExistentForgedSymbol"))).isFalse()
    }

    /**
     * 파일 텍스트가 공시 심볼 중 하나라도 쓰는지 판정한다 — 실 테스트와 자기검증이 공유한다.
     *
     * `Icons.Default` 는 Compose Material Icons 에서 `Icons.Filled` 의 별칭이라 두 표기를
     * 동일하게 취급한다(실코드는 `Icons.Default.X`, 목업 KDoc 은 아이콘 세트 이름인
     * `Icons.Filled.X` 를 쓴다). 라이브러리 기본값을 경유하는 아이콘은 그 컴포저블 심볼
     * (예: `ExposedDropdownMenuDefaults.TrailingIcon`)이 공시 심볼로 함께 들어온다.
     */
    private fun usesAnySymbol(text: String, symbols: List<String>): Boolean =
        symbols.any { symbol ->
            text.contains(symbol) || text.contains(symbol.replace("Icons.Filled.", "Icons.Default."))
        }

    private fun mainSourceFile(fileName: String): File? =
        File(repoRoot, MAIN_SOURCE_ROOT).walkTopDown().firstOrNull { it.isFile && it.name == fileName }

    private data class IconEntry(
        val name: String,
        val symbols: List<String>,
        val siteFiles: List<String>
    )

    private companion object {

        private const val GENERATOR_PATH =
            "app/src/test/java/com/starpiece/docunote/presentation/compose/preview/DesignPreviewChromeMockupGenerator.kt"
        private const val BUILD_GRADLE_PATH = "app/build.gradle.kts"
        private const val MAIN_SOURCE_ROOT = "app/src/main/java/com/starpiece/docunote/presentation"

        /** 현재 14종. 추출이 무음 실패하면 0 이 되므로 하한을 pin 한다. */
        private const val MIN_ICON_CONSTANTS = 14

        private val CONST_DECL = Regex("""(?:private|internal)\s+const\s+val\s+(ICON_D_[A-Z_]+)\s*=""")
        /** 백틱 안의 점 표기 심볼 — `Icons.Filled.X`/`Icons.AutoMirrored.Filled.X`/라이브러리 기본값 컴포저블. */
        private val SYMBOL_IN_DOC = Regex("""`([A-Z][A-Za-z]*(?:\.[A-Za-z][A-Za-z]*){1,3})`""")
        /** 실코드 지점 표기 — 단일 행(`Foo.kt:12`), 범위(`Foo.kt:12-34`), 복수(`Foo.kt:12,34`) 모두 포섭. */
        private val SITE_IN_DOC = Regex("""`([A-Za-z]+\.kt):[0-9][0-9,\-]*`""")

        /**
         * 생성기 소스에서 `ICON_D_*` 상수 전수를 뽑고, 각 선언 **직전** KDoc 블록에서 공시된
         * `ImageVector` 심볼과 실코드 파일명을 함께 수집한다.
         */
        private fun extractIconEntries(source: String): List<IconEntry> =
            CONST_DECL.findAll(source).map { match ->
                val docStart = source.lastIndexOf("/**", match.range.first)
                val doc = if (docStart >= 0) source.substring(docStart, match.range.first) else ""
                IconEntry(
                    name = match.groupValues[1],
                    symbols = SYMBOL_IN_DOC.findAll(doc).map { it.groupValues[1] }.distinct().toList(),
                    siteFiles = SITE_IN_DOC.findAll(doc).map { it.groupValues[1] }.distinct().toList()
                )
            }.toList()
    }
}
