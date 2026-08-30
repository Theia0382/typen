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
 *   지목하는 실코드 파일의 **코드**에서 실제로 사용되는지 확인한다(주석·KDoc 안의 언급은
 *   사용이 아니다 — [usesAnySymbol]). 실코드가 다른 아이콘으로 교체되면 목업이 무음으로
 *   stale 이 되는 경로를 닫는다.
 * - **축② 파일 실재** — 지목된 실코드 파일이 존재하는지 fail-loud 로 확인한다(경로 이동 검출).
 * - **축③ path d 리터럴 부재** — `ICON_D_*` 값은 전부 [DesignPreviewIconVectorSerializer] 의
 *   런타임 산출을 소비하며, 생성기 소스에는 SVG path d 문자열 리터럴이 존재하지 않는다. BOM 이
 *   올라가도 값이 test 실행 시점의 실제 아이콘 정의를 그대로 반영하므로(재실측 불요), 리터럴이
 *   손전사로 되돌아가는 회귀만 감시하면 된다 — 버전 문자열 결속(구 축③)은 대조할 리터럴 자체가
 *   없어져 더 이상 성립하지 않는 축이라 제거했다.
 *
 * 우주는 손목록이 아니라 생성기 소스에서 구조적으로 유도한다 — 선언 우변이
 * `Icons.*.serializeToSvgPathData()` 호출인 `val` 전수를 정규식으로 뽑고(이름은 조건에
 * 들어가지 않는다 — [CONST_DECL]), 개수 정확 등호 pin([EXPECTED_ICON_CONSTANT_COUNT])으로
 * 추출 무음 실패(vacuous green)와 우주 증감 양방향을 모두 RED 로 만든다.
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
            .that(entries.size).isEqualTo(EXPECTED_ICON_CONSTANT_COUNT)

        val withoutSymbol = entries.filter { it.symbols.isEmpty() }
        assertWithMessage("대응 심볼 공시가 없는 아이콘 상수: ${withoutSymbol.map { it.name }}")
            .that(withoutSymbol).isEmpty()

        val withoutSite = entries.filter { it.siteFiles.isEmpty() && it.name !in MOCKUP_ONLY_ICON_CONSTANTS }
        assertWithMessage("실코드 지점 공시가 없는 아이콘 상수: ${withoutSite.map { it.name }}")
            .that(withoutSite).isEmpty()
    }

    /**
     * [MOCKUP_ONLY_ICON_CONSTANTS] 로 실코드 지점 공시를 면제받은 항목이
     * 실제로 그 면제를 받을 자격이 있는지 — 즉 공시 심볼이 `app/src/main` **전역**에서
     * 정말로 미사용인지 — 를 단언한다. 실코드가 그 아이콘을 다시 쓰기 시작하면(재도입) 이
     * 신선도 단언이 RED 로 표면화되어 예외가 조용히 방치되지 않는다 — [MOCKUP_ONLY_TEXTS]
     * (`ChromeTabMockupParityTest`)와 동형의 "이름 붙은 구멍" 원칙.
     */
    @Test
    fun `목업 전용 아이콘 예외의 공시 심볼은 app_src_main 전역에서 미사용이다`() {
        val exemptEntries = entries.filter { it.name in MOCKUP_ONLY_ICON_CONSTANTS }
        assertWithMessage(
            "MOCKUP_ONLY_ICON_CONSTANTS 가 지목하는 상수가 추출 결과에 없다 — 이름이 바뀌었거나 삭제됐다"
        )
            .that(exemptEntries.map { it.name })
            .containsExactlyElementsIn(MOCKUP_ONLY_ICON_CONSTANTS)

        val mainRoot = File(repoRoot, MAIN_ROOT)
        val violations = mutableListOf<String>()
        for (entry in exemptEntries) {
            for (symbol in entry.symbols) {
                val reoccurrences = mainRoot.walkTopDown()
                    .filter { it.isFile && it.extension == "kt" }
                    .filter { usesAnySymbol(it.readText(Charsets.UTF_8), listOf(symbol)) }
                    .map { it.relativeTo(repoRoot).path }
                    .toList()
                if (reoccurrences.isNotEmpty()) {
                    violations += "${entry.name}: 공시 심볼 $symbol 이 app/src/main 에 재출현했다($reoccurrences)"
                }
            }
        }
        assertWithMessage(
            "목업 전용 아이콘 예외가 낡았다 ${violations.size}건 — 실코드가 재도입됐다면 " +
                "MOCKUP_ONLY_ICON_CONSTANTS 예외를 해제해야 한다:\n${violations.joinToString("\n")}"
        )
            .that(violations).isEmpty()
    }

    /** 자기검증 — 우주 추출이 이름 관례가 아니라 구조(RHS `Icons.*.serializeToSvgPathData()` 호출)로 결정됨을 실증한다. */
    @Test
    fun `자기검증 - 이름이 ICON_D_ 접두가 아니어도 구조 조건을 만족하면 우주에 포함된다`() {
        val forged = "\n        private val notIconPrefixed: String = Icons.Filled.Add.serializeToSvgPathData()\n"

        val matches = CONST_DECL.findAll(forged).map { it.groupValues[1] }.toList()

        assertWithMessage(
            "이름이 ICON_D_ 접두가 아닌 선언이 구조 조건만으로 우주에 포함되지 않았다 — 게이트가 여전히 이름에 의존한다"
        ).that(matches).containsExactly("notIconPrefixed")
    }

    /** 자기검증 — 이름만 `ICON_D_` 접두라고 우주에 들어오지 않는다(구조 조건 미충족은 제외). */
    @Test
    fun `자기검증 - ICON_D_ 접두여도 구조 조건을 만족하지 않으면 우주에서 제외된다`() {
        val forged = "\n        private val ICON_D_FORGED_PLAIN: String = \"not-a-serializer-call\"\n"

        val matches = CONST_DECL.findAll(forged).count()

        assertWithMessage("이름만 ICON_D_ 접두인 비구조 선언이 잘못 우주에 포함됐다")
            .that(matches).isEqualTo(0)
    }

    /**
     * `ALL_MIRRORED_ICON_VECTORS`([DesignPreviewChromeMockupGenerator] 의 PathNode 타입 커버리지
     * 게이트 우주)가 정말 `ICON_D_*` 상수 전수를 반사하는지 개수 등호로 기계 결속한다 — 두 목록이
     * 그 KDoc 이 "SSoT" 라고 주장할 뿐 실제로는 서로 다른 개수를 담아도(누락·중복 추가) 개수만
     * 우연히 하한을 넘기면 이전에는 아무 게이트도 알아채지 못했다.
     */
    @Test
    fun `ALL_MIRRORED_ICON_VECTORS 개수가 ICON_D 상수 전수와 정확히 같다`() {
        assertWithMessage(
            "DesignPreviewChromeMockupGenerator.ALL_MIRRORED_ICON_VECTORS 개수" +
                "(${DesignPreviewChromeMockupGenerator.ALL_MIRRORED_ICON_VECTORS.size}) 가 ICON_D_* 상수 전수" +
                "(${entries.size}) 와 다르다 — SSoT 목록이 실제 상수 집합과 어긋났다"
        )
            .that(DesignPreviewChromeMockupGenerator.ALL_MIRRORED_ICON_VECTORS.size)
            .isEqualTo(entries.size)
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
    fun `생성기 소스에 SVG path d 문자열 리터럴이 남아있지 않다`() {
        val matches = PATH_LITERAL_START.findAll(generatorSource).count()
        assertWithMessage(
            "생성기 소스에 SVG path d 리터럴로 보이는 문자열이 $matches 건 남아있다 — " +
                "ICON_D_* 값은 전부 DesignPreviewIconVectorSerializer 런타임 산출만 소비해야 한다(D84=A)",
        ).that(matches).isEqualTo(0)
    }

    /** 자기검증 RED — 위장 path d 리터럴을 주입하면 위 구조 단언이 검출하는지 확인한다. */
    @Test
    fun `자기검증 - path d 리터럴 주입은 검출된다`() {
        val forged = generatorSource + "\n        private val ICON_D_FORGED = \"M12,34 L5,6z\"\n"
        assertWithMessage("위장 리터럴 주입이 검출되지 않았다 — 게이트가 vacuous 하다")
            .that(PATH_LITERAL_START.findAll(forged).count())
            .isGreaterThan(0)
    }

    /**
     * 자기검증 RED — 소문자 `m`(SVG 상대 명령)·따옴표 뒤 공백·**상수 이름 숫자 혼입**으로 위장한
     * 리터럴도 검출되는지 확인한다(대소문자·공백·이름 패턴 회피 방지, `PATH_LITERAL_START` 강화
     * 축 전용). 이름 숫자 혼입(`ICON_D_FORGED2`)은 이름 우주가 `ICON_D_[A-Z_]+`(letters/
     * underscore 전용, 숫자 배제)로 한정돼 있던 동안 [PATH_LITERAL_START] 자체를 실제로 우회하던
     * 벡터다 — 회피가 성립하지 않는 이름(`ICON_D_FORGED_TWO`)으로 눈속임하지 않는다.
     */
    @Test
    fun `자기검증 - 소문자 m·공백·이름 숫자 혼입 위장 리터럴 주입도 검출된다`() {
        val forgedLowercase = generatorSource + "\n        private val ICON_D_FORGED = \"m12,34 l5,6z\"\n"
        val forgedWhitespace = generatorSource + "\n        internal val ICON_D_FORGED_TWO = \"  M12,34 L5,6z\"\n"
        val forgedDigitName = generatorSource + "\n        private val ICON_D_FORGED2 = \"M12,34 L5,6z\"\n"
        assertWithMessage("소문자 m 위장 리터럴이 검출되지 않았다 — 게이트가 대소문자 회피에 취약하다")
            .that(PATH_LITERAL_START.findAll(forgedLowercase).count())
            .isGreaterThan(0)
        assertWithMessage("따옴표 뒤 공백 위장 리터럴이 검출되지 않았다 — 게이트가 공백 회피에 취약하다")
            .that(PATH_LITERAL_START.findAll(forgedWhitespace).count())
            .isGreaterThan(0)
        assertWithMessage("숫자 혼입 이름 위장 리터럴이 검출되지 않았다 — 게이트가 이름 패턴 회피에 취약하다")
            .that(PATH_LITERAL_START.findAll(forgedDigitName).count())
            .isGreaterThan(0)
    }

    /**
     * 자기검증 RED — 공시 심볼을 **실재하는 다른 아이콘 심볼**로 위조해도 **실 판정 함수**가
     * 불일치를 보고하는지 확인한다.
     *
     * 존재하지 않는 문자열(`NonExistentForgedSymbol` 류 오탈자)만 부재를 확인하면, 그 판정
     * 함수가 "문자열이 코드에 있는지"만 보고 "그 심볼이 이 아이콘 상수가 공시한 대상과 같은
     * 아이콘인지"는 실제로 구분하지 못해도 자기검증이 통과할 수 있다(실무에서 실제로 벌어지는
     * drift 는 오탈자가 아니라 "다른 진짜 아이콘으로 교체"다). 이 테스트는 다른 `ICON_D_*`
     * 항목이 공시한 **실재하는** 심볼 중, 대상 파일 텍스트에 우연히도 등장하지 않는 것을 런타임에
     * 골라 위조값으로 쓴다 — 후보 자체가 실재이므로 검출력이 "존재하지 않는 문자열 부재 확인"
     * 보다 더 현실적인 축이다.
     */
    @Test
    fun `자기검증 - 실재하는 다른 아이콘 심볼로 위조해도 대응 사상 검사가 검출한다`() {
        val entry = entries.first()
        val file = entry.siteFiles.firstNotNullOfOrNull { mainSourceFile(it) }
        assertThat(file).isNotNull()
        val text = file!!.readText(Charsets.UTF_8)

        assertWithMessage("기준선 미성립 — 실 공시 심볼이 실코드에서 확인되지 않는다")
            .that(usesAnySymbol(text, entry.symbols)).isTrue()

        val otherRealSymbols = entries.filter { it != entry }.flatMap { it.symbols }.distinct()
        val realButAbsentSymbol = otherRealSymbols.firstOrNull { candidate ->
            !usesAnySymbol(text, listOf(candidate))
        } ?: error(
            "실재-유사 위조에 쓸 다른 아이콘 심볼을 찾지 못했다 — 후보 전건이 대상 파일에 우연히 등장한다"
        )

        assertWithMessage(
            "위조 심볼($realButAbsentSymbol, 실재하는 다른 아이콘)이 판정 함수에서 검출되지 않았다 " +
                "— 게이트가 vacuous 하다"
        ).that(usesAnySymbol(text, listOf(realButAbsentSymbol))).isFalse()
    }

    /**
     * 자기검증 RED — 주석·KDoc 안의 심볼 언급은 "실코드가 그 아이콘을 쓴다" 로 인정되지 않는다.
     *
     * 이 구분이 없던 동안 `ICON_D_CHECK` 가 실코드 지점을 `DrawTab.kt` 로 잘못 공시하고도
     * 통과했다 — 그 파일 KDoc 이 설명 목적으로 `SegmentedButtonDefaults.Icon` 을 적어뒀기
     * 때문이다.
     */
    @Test
    fun `자기검증 - 주석 안 심볼 언급은 실코드 사용으로 인정되지 않는다`() {
        val onlyInComment = """
            /** 이 파일은 `SegmentedButtonDefaults.Icon` 을 설명만 한다. */
            fun sample() {
                // SegmentedButtonDefaults.Icon 경유 여부와 무관하다
                val unrelated = 1
            }
        """.trimIndent()

        assertWithMessage("주석 안 언급이 실코드 사용으로 잘못 인정됐다 — 게이트가 산문에 속는다")
            .that(usesAnySymbol(onlyInComment, listOf("SegmentedButtonDefaults.Icon"))).isFalse()

        val inCode = "icon = { SegmentedButtonDefaults.Icon(active = selected) }"
        assertWithMessage("실코드 사용이 인정되지 않았다 — 주석 제거가 코드까지 지웠다")
            .that(usesAnySymbol(inCode, listOf("SegmentedButtonDefaults.Icon"))).isTrue()
    }

    /**
     * 자기검증 RED — 부분문자열 일치는 사용으로 인정되지 않는다. `SegmentedButtonDefaults.Icon`
     * 이 `SegmentedButtonDefaults.IconSize` 에 걸리던 경로가 위 거짓 공시의 두 번째 통과 사유였다.
     */
    @Test
    fun `자기검증 - 부분문자열 일치는 실코드 사용으로 인정되지 않는다`() {
        val sizeOnly = "val slot = SegmentedButtonDefaults.IconSize"

        assertWithMessage("부분문자열 일치가 사용으로 잘못 인정됐다 — 식별자 경계 조건이 없다")
            .that(usesAnySymbol(sizeOnly, listOf("SegmentedButtonDefaults.Icon"))).isFalse()
    }

    /**
     * 자기검증 RED — 백틱 친 낱말 하나짜리 산문 강조는 공시 심볼로 추출되지 않는다(복합
     * PascalCase·점 표기만 인정). 단일 낱말이 인정되면 축① 의 OR 판정이 우연 통과할 수 있다.
     */
    @Test
    fun `자기검증 - 백틱 친 단일 낱말은 공시 심볼로 추출되지 않는다`() {
        val doc = "/** `Fill` 로 칠한다 — `Crossfade` 없이 `InkEraserIcon` 을 직접 그린다(`Icons.Filled.Check` 아님). */"

        val symbols = SYMBOL_IN_DOC.findAll(doc).map { it.groupValues[1] }.toList()

        assertWithMessage("단일 낱말 산문 강조가 공시 심볼로 잘못 추출됐다: $symbols")
            .that(symbols).containsExactly("InkEraserIcon", "Icons.Filled.Check")
    }

    /**
     * 파일 텍스트가 공시 심볼 중 하나라도 **코드에서** 쓰는지 판정한다 — 실 테스트와 자기검증이
     * 공유한다.
     *
     * `Icons.Default` 는 Compose Material Icons 에서 `Icons.Filled` 의 별칭이라 두 표기를
     * 동일하게 취급한다(실코드는 `Icons.Default.X`, 목업 KDoc 은 아이콘 세트 이름인
     * `Icons.Filled.X` 를 쓴다). 라이브러리 기본값을 경유하는 아이콘은 그 컴포저블 심볼
     * (예: `ExposedDropdownMenuDefaults.TrailingIcon`)이 공시 심볼로 함께 들어온다.
     *
     * # 판정을 구조적으로 좁히는 두 조건
     *
     * - **주석 제외** ([stripComments]) — 주석·KDoc 안의 언급은 사용이 아니다. 이 구분이 없던
     *   동안 `ICON_D_CHECK` 의 거짓 공시(실코드 지점을 `DrawTab.kt` 로 지목)가, 그 파일 KDoc 이
     *   설명 목적으로 적어둔 심볼 언급만으로 통과했다.
     * - **식별자 경계** — 부분문자열 일치를 금지한다. 같은 거짓 공시가 `DrawTab.kt` 의 실코드
     *   `SegmentedButtonDefaults.IconSize` 에 `SegmentedButtonDefaults.Icon` 이 부분문자열로
     *   걸려 통과하던 경로를 닫는다.
     *
     * 두 조건을 함께 적용한 뒤 정정 전 KDoc 으로 이 게이트를 돌리면 `ICON_D_CHECK` 단 한 건이
     * RED 로 드러난다(정정 전 실측) — 검출력 회복이 확인된 지점이다.
     */
    private fun usesAnySymbol(text: String, symbols: List<String>): Boolean {
        val code = stripComments(text)
        return symbols.any { symbol ->
            containsSymbol(code, symbol) ||
                containsSymbol(code, symbol.replace("Icons.Filled.", "Icons.Default."))
        }
    }

    /** 식별자 경계 일치 — `X.Icon` 이 `X.IconSize` 에, `Ink` 가 `InkEraserIcon` 에 걸리지 않게 한다. */
    private fun containsSymbol(code: String, symbol: String): Boolean =
        Regex("""(?<![A-Za-z0-9_.])${Regex.escape(symbol)}(?![A-Za-z0-9_])""").containsMatchIn(code)

    /**
     * Kotlin 소스에서 주석(행 주석 · 블록 주석/KDoc, 중첩 허용)만 제거한다 — 문자열 리터럴은
     * 내용을 보존한 채 건너뛴다(리터럴 안의 주석 시작 기호를 주석으로 오인하면 그 행의 실코드가
     * 통째로 사라져 거짓 RED 가 된다).
     */
    private fun stripComments(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        while (i < source.length) {
            when {
                source.startsWith("\"\"\"", i) -> {
                    val found = source.indexOf("\"\"\"", i + 3)
                    val end = if (found < 0) source.length else found + 3
                    out.append(source, i, end)
                    i = end
                }
                source[i] == '"' -> {
                    var j = i + 1
                    while (j < source.length) {
                        when {
                            source[j] == '\\' -> j += 2
                            source[j] == '"' -> { j++; break }
                            source[j] == '\n' -> break
                            else -> j++
                        }
                    }
                    val end = minOf(j, source.length)
                    out.append(source, i, end)
                    i = end
                }
                source.startsWith("//", i) -> {
                    val found = source.indexOf('\n', i)
                    i = if (found < 0) source.length else found
                }
                source.startsWith("/*", i) -> {
                    var depth = 1
                    var j = i + 2
                    while (j < source.length && depth > 0) {
                        when {
                            source.startsWith("/*", j) -> { depth++; j += 2 }
                            source.startsWith("*/", j) -> { depth--; j += 2 }
                            else -> j++
                        }
                    }
                    i = j
                }
                else -> {
                    out.append(source[i])
                    i++
                }
            }
        }
        return out.toString()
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
        private const val MAIN_SOURCE_ROOT = "app/src/main/java/com/starpiece/docunote/presentation"

        /** [MOCKUP_ONLY_ICON_CONSTANTS] 신선도 검사가 재출현을 훑는 범위 — `presentation` 패키지에
         *  국한하지 않고 `app/src/main` 전역이다(다른 레이어가 그 심볼을 새로 끌어와도 검출한다). */
        private const val MAIN_ROOT = "app/src/main"

        /**
         * **목업 전용 아이콘 예외** — 동결 목업(`DesignPreviewChromeMockupGenerator.stageContent`)
         * emit 이 여전히 소비하지만, 대응 실코드가 사라져 축①("공시 지점 실재")의 "실코드 지점
         * 공시" 요건을 채울 수 없는 `ICON_D_*` 상수.
         *
         * `ICON_D_INSERT_PAGE_BREAK`(`Icons.Filled.InsertPageBreak`)는 INSERT "페이지 나누기"
         * 버튼이 실 UI 에서 제거된 뒤에도 동결 목업 emit
         * (`DesignPreviewChromeMockupGenerator.kt:2528`)이 계속 소비한다 — 상수를 지우면 목업
         * 재발행(채널 동결 위반)이 강제되므로 존치한다. 그 KDoc(`:465`)에서 실코드 지점 표기를
         * 지웠으므로 이 상수는 축①의 "실코드 지점 공시" 요건을 구조적으로 채울 수 없다 — 이
         * 예외 등재로 그 요건만 면제한다.
         *
         * `EXPECTED_ICON_CONSTANT_COUNT`(19)·`ALL_MIRRORED_ICON_VECTORS` 결속은 무변경이다 —
         * 목업 emit 이 이 상수를 여전히 소비하므로 우주에서 빠지면 안 된다. 재출현 신선도
         * 단언은 `목업 전용 아이콘 예외의 공시 심볼은 app_src_main 전역에서 미사용이다`
         * 테스트가 담당한다.
         */
        private val MOCKUP_ONLY_ICON_CONSTANTS = setOf("ICON_D_INSERT_PAGE_BREAK")

        /**
         * 현재 19종 — 추출이 무음 실패하면 0 이 되므로, 정확한 개수를 등호로 pin 한다. 이름이
         * `MIN_` 이 아니라 `EXPECTED_` 인 이유는 실체가 하한이 아니라 **정확 등호 단언**이기
         * 때문이다(하한이면 우주가 늘어도 조용히 통과해 vacuous 해진다).
         */
        private const val EXPECTED_ICON_CONSTANT_COUNT = 19

        /**
         * 아이콘 상수 우주를 뽑는 구조 술어 — **선언 우변이 `<식>.serializeToSvgPathData()`
         * 호출인 `val` 전수**를 잡는다. 이름은 조건에 들어가지 않는다(`ICON_D_[A-Z_]+` 처럼
         * 특정 접두를 요구하면 그 이름 우주 밖으로 선언된 아이콘 상수가 무음으로 우주에서
         * 새어 나간다 — 우주 정의가 이름 관례가 아니라 "이 값이 실제로 무엇을 산출하는가"라는
         * 구조 조건이어야 drift 에 안전하다). 좌변 식도 `Icons.Filled.X` 처럼 dotted 일 수도,
         * `InkHighlighterIcon` 처럼 앱 자체 최상위 [ImageVector] 상수(단일 식별자)일 수도
         * 있다 — `Icons.` 접두를 조건에 넣으면 material-icons 세트 밖에서 이식한 아이콘이
         * 우주 밖으로 샌다.
         */
        private val CONST_DECL = Regex(
            """(?:private|internal)\s+val\s+([A-Za-z_][A-Za-z0-9_]*)\s*(?::\s*String)?\s*=\s*""" +
                """[A-Za-z][A-Za-z0-9_.]*\.serializeToSvgPathData\(\)"""
        )

        /**
         * **선언 우변이 SVG path d 리터럴인 `val` 전수**를 잡는 구조 술어 — SVG path d 는
         * 대문자(절대)·소문자(상대) 명령 모두 유효해 `M`/`m` 둘 다 검사하고, 문자열 여는 따옴표와
         * 명령 문자 사이 공백(들여쓰기·개행 흔적)도 허용한다. 선언 **이름**은 이 술어의 조건에
         * 들어가지 않는다 — 이름을 조건에 넣으면 그 이름 우주 밖의 이름(숫자 혼입 등)으로 위조
         * 리터럴을 선언해 검사를 통째로 우회할 수 있다. 가시성 수식어와 `const` 유무도 조건에
         * 넣지 않는다 — path d 문자열은 컴파일 타임 상수라 `const val` 이 자연스러운 선언 형태이고,
         * 수식어를 조건에 두면 그 형태가 우주 밖으로 샌다. 오탐(무관한 다른 `val` 이 우연히 `M0`/`m0`
         * 로 시작하는 문자열을 대입하는 경우)은 이름 기반 허용 목록이 아니라 "우변이 `val` 대입
         * 리터럴이고 SVG 명령 문자로 시작한다"는 구조 조건 자체로 흡수한다 — 생성기 소스에는
         * 이런 우연 일치가 실제로 존재하지 않는다(검사 시점 실측).
         */
        private val PATH_LITERAL_START = Regex(
            """(?:(?:private|internal|public|protected)\s+)?(?:const\s+)?val\s+""" +
                """[A-Za-z_][A-Za-z0-9_]*\s*(?::\s*String)?\s*=\s*"\s*[Mm][0-9]"""
        )
        /**
         * 백틱 안의 심볼 — 두 형태만 인정한다:
         * - **점 표기** (`Icons.Filled.X`/`Icons.AutoMirrored.Filled.X`/라이브러리 기본값
         *   컴포저블 등) — 점 1~3개
         * - **복합 PascalCase 단일 식별자** (`InkHighlighterIcon`·`SegmentedButton` 등 앱 자체
         *   최상위 상수·컴포저블). 점 표기만 요구하면 앱 자체 아이콘 상수의 공시 심볼이
         *   추출되지 않아 "대응 심볼 공시 없음" 으로 오판된다
         *
         * 단일 식별자를 무조건 허용하지는 않는다 — 낱말 하나짜리 산문 강조(`Fill`·`Box`·
         * `Crossfade` 등)까지 공시 심볼로 인정되면, 축① 이 OR 판정이라 실코드가 다른 아이콘으로
         * 교체돼도 그 낱말이 대상 파일에 우연히 등장하는 것만으로 통과할 수 있다. 복합
         * PascalCase(대문자 낱말 2개 이상) 조건이 이 우연을 구조적으로 배제한다.
         */
        private val SYMBOL_IN_DOC = Regex(
            """`((?:[A-Z][A-Za-z]*(?:\.[A-Za-z][A-Za-z]*){1,3})|(?:[A-Z][a-z0-9]*(?:[A-Z][a-z0-9]*)+))`"""
        )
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
