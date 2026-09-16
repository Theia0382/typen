package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 실효 치수 페이지 모델(`PageSize.isWide`/`transposed`, ADR-0089)이 폐지한 `orientation` 필드·
 * `Orientation`/`PageOrientation` enum·`copy(pageSize = …)` 다인자 재구성 패턴이 `app/src/main`
 * 소스에 다시 자라나지 않았음을, `LayoutTab.kt` 의 페이지 치수 변경 경로가 여전히
 * `PageSettings.withPageSize` 단일 관문(I-P2 강제)을 지나고 있음을, 그리고 여백 본문 20mm
 * 보장(D16)의 값 주입처·호출 형태·발행 단일 관문·리터럴 잔존이 각자 하나의 소유자로만
 * 수렴하는지를 상시 검사한다.
 *
 * # 왜 저장소 전역이 아니라 `app/src/main` 인가
 *
 * pin 대상은 실효 치수 **도메인 모델**이므로 그 모델이 실제로 컴파일되는 우주(`app/src/main`)만
 * 스캔한다. test 소스셋의 옛 리터럴은 컴파일러가 아니라 각 테스트 자신의 개정이 책임지고,
 * design-preview 채널의 `layout.orientation.*` lcRef 식별자는 UI 행을 가리키는 채널 식별자일 뿐
 * 도메인 개념 지목이 아니다 — 두 축을 이 게이트가 함께 스캔하면 무관한 소음만 늘어난다.
 *
 * `git ls-files`(추적 + 무시 대상이 아닌 미추적)로 `app/src/main` 하위 전체 `.kt` 를 우주로 삼는 방식은
 * [com.starpiece.docunote.testing.compose.ViewportClipGuardResidueGateTest] 선례와 동일하다 —
 * 실행 디렉터리를 옮기지 않고 `git rev-parse --show-toplevel` 로 절대 경로 기저만 별도로 구한다.
 *
 * # 단언 1~3 (ADR-0089 잔존 검사) — 하나는 소유자 pin, 둘은 정확 등호
 *
 * - **단언 1 — `orientation` 계열 토큰**: [ORIENTATION_TOKEN_REGEX] (`orientedPageSize` ·
 *   `PageOrientation` · `[Oo]rientation\b`). Planning 은 이 정규식이 "계획된 Stage 전건이 62건을
 *   전부 소유하므로 허용집합 없이 0 이 달성 가능하다" 고 낙관했으나, 실제로 채택된 마이그레이션
 *   설계(P16 — `PageSettingsWire` 서로게이트 KSerializer 가 구세대 wire `orientation` 키를
 *   **같은 이름의 프로퍼티**로 흡수)는 그 문자열을 구조적으로 요구한다 — 어떤 이름으로 옮겨
 *   적어도 wire 키 리터럴 자체는 `PageSettings.kt` 안 어딘가에 남아야 legacy `.dnote` 를 읽을 수
 *   있다(`@SerialName("orientation")` 로 우회해도 그 문자열 인자가 같은 정규식에 걸린다).
 *   `DnoteFormatVersion.kt` 의 v2.7 changelog 항목도 같은 이유로 폐지된 필드명을 서술해야 한다
 *   (ADR 본문이 "폐지된 필드" 를 서술하는 것과 같은 처지). 따라서 이 단언은 flat 0 이 아니라
 *   [com.starpiece.docunote.testing.compose.ViewportClipGuardResidueGateTest] 선례의 "정확 등호가 아니라 소유자 pin" 을 그대로
 *   따른다 — 두 소유자 파일 밖은 0, 소유자 파일 안은 실측 정확 개수([EXPECTED_ORIENTATION_HITS_IN_PAGE_SETTINGS]·
 *   [EXPECTED_ORIENTATION_HITS_IN_DNOTE_FORMAT_VERSION])로 pin 한다. 이 pin 밖의 잔존(다른 파일에
 *   나타나는 어떤 hit 이든)은 전부 결함이다.
 * - **단언 2 — `copy(pageSize = …)` 다인자 재구성**: [COPY_PAGE_SIZE_REGEX]. 선행 인자는 개행을
 *   포함해도(여러 줄로 나뉜 `copy(\n    margins = …,\n    pageSize = …\n)`, 현행 유일 위반이던
 *   `LayoutTab.kt` 의 옛 형태가 이 모양이었다) 괄호 1중첩(`margins.clampedTo(newPageSize)` 같은
 *   함수 호출)이 섞여도 잡는다. 이 패턴이 다시 나타나면 `pageSize` 변경이 `withPageSize` 단일
 *   관문을 우회해 I-P2(margins strict-less) clamp 를 놓칠 수 있다 — 허용집합 없이 전역 0.
 * - **단언 3 — `LayoutTab.kt` 결선 하한**: 텍스트 리터럴 `withPageSize(` 출현 횟수가
 *   [MIN_WITH_PAGE_SIZE_CALLS_IN_LAYOUT_TAB] 이상. Planning-01 원안은 3(방향 토글 2 + 프리셋
 *   적용 1)이었으나, Stage 12 가 용지 2필드 commit 에서 4번째 호출부를 추가했으므로 Planning-02
 *   델타(§3 L1)가 의도한 하한은 4(호출부 4) 다. 다만 오라클이 텍스트 리터럴 출현 총수이고 실측
 *   출현은 5(호출부 4 — `:159`(2필드 commit)·`:190`·`:206`(방향 토글)·`:336`(프리셋 적용) +
 *   클래스 KDoc 서술 1 — `:57`) 이므로, 하한을 4 로 두면 호출부 하나가 통째로 사라져도(2필드
 *   경로가 단일 관문을 우회해 직접 재구성으로 회귀해도) count=4 로 GREEN 이 되어 이 단언이
 *   막겠다고 선언한 바로 그 회귀를 놓친다. 그래서 하한을 5 로 둔다(값 축 자체는
 *   `LayoutTabPageSizeInputTest` 가 덮으므로 이 단언의 실효는 "구조가 흔들렸다는 신호" 다).
 *
 * # 단언 4~8 (D16 여백 본문 20mm 보장 경로 결선)
 *
 * 여백이 본문 최소 20mm(720,000 EMU)를 보장하도록 접히는 경로가 `LayoutTab` 의 발행 정규화
 * 단일 관문만 지나고, 로드(`fromWire`)·전치(`withPageSize`) 경로는 기본값 clamp 만 쓰는 무보정
 * 계약(D15)을 유지하는지 검사한다.
 *
 * - **단언 4 — `minContentEmu` 명명 인자 주입처**: [MIN_CONTENT_EMU_NAMED_ARG_REGEX] 가
 *   `app/src/main` 전역에서 정확히 1건([EXPECTED_MIN_CONTENT_EMU_NAMED_ARG_HITS]) — 발행
 *   정규화 한 곳만 본문 하한 값을 명시 주입해야 한다.
 * - **단언 5 — `PageSettings.kt` 안 `.clampedTo(` 호출 형태**: 단일 인자 호출
 *   ([CLAMPED_TO_SINGLE_ARG_CALL_REGEX])이 정확히 2건(로드·전치), 2인자 호출
 *   ([CLAMPED_TO_MULTI_ARG_CALL_REGEX])이 0건 — 로드·전치 경로가 기본값만 쓴다.
 * - **단언 6 — `LayoutTab.kt` 안 `onPageSettingsChanged` 직접 호출 단일 관문**: 발행 지점
 *   6곳이 발행 정규화 함수 몸체 한 곳을 제외하고 직접 호출하지 않아야 하므로 텍스트 리터럴
 *   출현 총수가 정확히 1이다.
 * - **단언 7 — 본문 하한 리터럴 `720,000` 전역 인라인 0행**: 확정 상수 형태
 *   (`MIN_CONTENT_EXTENT_EMU: Long = 20L * EMU_PER_MM_LONG`)가 리터럴을 인라인하지 않으므로
 *   `app/src/main` 전역에서 [CONTENT_FLOOR_LITERAL_REGEX] hit 이 0행이다(소유자 예외 없음).
 * - **단언 8 — `.clampedTo(` 위치 인자 2인자 호출 전역 0건**: 단언 5 의 `PageSettings.kt` 국소
 *   pin 을 `app/src/main` 전역으로 확장하되, 발행 정규화의 `minContentEmu` 명명 인자 주입(단언 4
 *   가 1건으로 pin)은 제외한다 — [CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX] 는 둘째 인자가
 *   `minContentEmu` 명명 인자로 시작하지 않는 호출만 잡는다. 전역 다인자 호출 총수가 그 명명
 *   주입 1건과 같음을 함께 단언해 제외가 공허하지 않음을 보인다. 다른 파일에서 위치 인자로
 *   본문 하한을 주입하는 경로가 새로 생겨도 검출한다.
 *
 * # vacuous-green 방지
 *
 * 스캔 우주 크기 하한([MIN_SCANNED_MAIN_KT_FILES])과 자기 파일 제외([SELF_FILE_NAME])를 둔다 —
 * 이 게이트 자신은 판별 정규식 리터럴을 파일 전문에 담고 있어 우주에 남으면 자기 자신만 보고
 * 상시 RED 가 된다(현재는 `app/src/test` 라 우주 구조적으로 밖이지만, 향후 이동해도 영구 RED 가
 * 되지 않도록 제외를 함께 둔다).
 *
 * # pin 갱신 규율
 *
 * 두 소유자 파일의 정확 hit 수 pin 은 그 시점 실측과 일치해야 한다. KDoc 이 늘거나 줄면 그 시점
 * 실측으로 pin 을 갱신한다 — 이 마찰은 소유자 분산이나 우주 축소가 조용히 통과하지 않게 하려는
 * 의도된 설계다([com.starpiece.docunote.testing.compose.ViewportClipGuardResidueGateTest] 와 같은 규율).
 */
class PageExtentResidueSourceGateTest {

    private val repoRoot: File by lazy { findRepoRoot() }

    private val scannedFiles: List<File> by lazy {
        gitTrackedMainKotlinPaths()
            .filter { File(it).name != SELF_FILE_NAME }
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

    /** `app/src/main` 우주의 `.kt` 경로(저장소 루트 상대) — 추적 파일과 무시 대상이 아닌 미추적 파일의 합집합. */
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

    private fun literalCountIn(file: File, literal: String): Int {
        val text = file.readText(Charsets.UTF_8)
        var count = 0
        var index = text.indexOf(literal)
        while (index >= 0) {
            count++
            index = text.indexOf(literal, index + 1)
        }
        return count
    }

    private fun lineOf(text: String, offset: Int): Int = text.take(offset).count { it == '\n' } + 1

    private fun Hit.describe(): String = "${relativePath(file)}:$line — $text"

    private fun residueMessage(axisLabel: String, strayHits: List<Hit>, guidance: String = DISPOSITION_GUIDANCE): String =
        "$axisLabel 축이 잔존을 검출했다 — $guidance\n" +
            strayHits.joinToString("\n") { it.describe() }

    private fun ownerMismatchMessage(axisLabel: String, ownerFileName: String, hits: List<Hit>): String =
        "$axisLabel 축의 소유자($ownerFileName) hit 수가 기대와 다르다 — $DISPOSITION_GUIDANCE\n" +
            (if (hits.isEmpty()) "(소유자 파일에서 hit 을 찾지 못했다 — 파일이 옮겨졌거나 삭제됐을 수 있다)\n" else "") +
            hits.joinToString("\n") { it.describe() }

    @Test
    fun `게이트 우주가 vacuous-green 방지 하한 이상이다`() {
        assertWithMessage(
            "app/src/main 스캔 우주가 하한(${MIN_SCANNED_MAIN_KT_FILES}) 미만이다 — git ls-files 경로 정의가" +
                " 실제 트리와 어긋났을 수 있다(vacuous green 방지)"
        ).that(scannedFiles.size).isAtLeast(MIN_SCANNED_MAIN_KT_FILES)
    }

    @Test
    fun `orientation 계열 토큰은 두 소유자 파일에서만 정확 개수로 존재하고 그 밖은 0`() {
        val hits = scannedFiles.flatMap { regexHitsIn(it, ORIENTATION_TOKEN_REGEX) }
        val pageSettingsHits = hits.filter { it.file.name == PAGE_SETTINGS_FILE_NAME }
        val dnoteFormatVersionHits = hits.filter { it.file.name == DNOTE_FORMAT_VERSION_FILE_NAME }
        val strayHits = hits.filter {
            it.file.name != PAGE_SETTINGS_FILE_NAME && it.file.name != DNOTE_FORMAT_VERSION_FILE_NAME
        }

        assertWithMessage(ownerMismatchMessage("orientation 토큰", PAGE_SETTINGS_FILE_NAME, pageSettingsHits))
            .that(pageSettingsHits).hasSize(EXPECTED_ORIENTATION_HITS_IN_PAGE_SETTINGS)
        assertWithMessage(
            ownerMismatchMessage("orientation 토큰", DNOTE_FORMAT_VERSION_FILE_NAME, dnoteFormatVersionHits)
        ).that(dnoteFormatVersionHits).hasSize(EXPECTED_ORIENTATION_HITS_IN_DNOTE_FORMAT_VERSION)
        assertWithMessage(residueMessage("orientation 토큰(소유자 밖 잔존)", strayHits)).that(strayHits).isEmpty()
    }

    @Test
    fun `copy 다인자 pageSize 재구성 패턴 잔존 0`() {
        val hits = scannedFiles.flatMap { regexHitsIn(it, COPY_PAGE_SIZE_REGEX) }
        assertWithMessage(
            residueMessage("copy(pageSize = …) 다인자 재구성 — withPageSize 단일 관문 우회 위험", hits)
        ).that(hits).isEmpty()
    }

    @Test
    fun `LayoutTab 안 withPageSize 결선이 하한 이상이다`() {
        val layoutTabFile = scannedFiles.firstOrNull { it.name == LAYOUT_TAB_FILE_NAME }
            ?: error("$LAYOUT_TAB_FILE_NAME 을 app/src/main 스캔 우주에서 찾지 못했다 — 파일이 옮겨졌을 수 있다")

        val count = literalCountIn(layoutTabFile, WITH_PAGE_SIZE_CALL_LITERAL)

        assertWithMessage(
            "${relativePath(layoutTabFile)} 안 \"$WITH_PAGE_SIZE_CALL_LITERAL\" 출현 수($count)가 하한" +
                "(${MIN_WITH_PAGE_SIZE_CALLS_IN_LAYOUT_TAB}) 미만이다 — pageSize 변경 경로가 단일 관문을" +
                " 우회하도록 회귀했을 수 있다."
        ).that(count).isAtLeast(MIN_WITH_PAGE_SIZE_CALLS_IN_LAYOUT_TAB)
    }

    /**
     * 여백 본문 20mm 보장(D16)의 유일한 제품 수치 주입처를 pin 한다 — `PageMargins.clampedTo`
     * 의 `minContentEmu` 파라미터에 명명 인자로 값을 넘기는 지점이 발행 정규화
     * (`LayoutTab.withContentFloor`) 하나뿐이어야 한다. 로드·전치 경로(`PageSettings.kt` 안
     * 호출 2건)는 기본값만 쓴다.
     */
    @Test
    fun `minContentEmu 명명 인자 전달이 main 전역에서 정확히 1건이다`() {
        val hits = scannedFiles.flatMap { regexHitsIn(it, MIN_CONTENT_EMU_NAMED_ARG_REGEX) }

        assertWithMessage(
            "minContentEmu 명명 인자 전달 총수(${hits.size})가 " +
                "${EXPECTED_MIN_CONTENT_EMU_NAMED_ARG_HITS} 가 아니다 — 발행 정규화 " +
                "이외의 주입처가 새로 생겼거나(로드 경로 오염 위험), 아직 주입처가 없다 — " +
                "실제=${hits.map { it.describe() }}"
        )
            .that(hits).hasSize(EXPECTED_MIN_CONTENT_EMU_NAMED_ARG_HITS)
    }

    /**
     * `PageSettings.kt` 안 `clampedTo(...)` 호출 형태를 전량 열거한다 — 로드(`fromWire`)·전치
     * (`withPageSize`) 두 호출부는 단일 인자(기본값 사용)여야 하고, 2인자(위치 인자) 호출은
     * 0 건이어야 한다. 후자가 새면 로드 경로에 본문 하한이 조용히 스며든다(D15 위반, R50).
     */
    @Test
    fun `PageSettings 안 clampedTo 호출은 단일 인자 2건뿐이고 2인자 호출은 0건이다`() {
        val pageSettingsFile = scannedFiles.first { it.name == PAGE_SETTINGS_FILE_NAME }
        val singleArgHits = regexHitsIn(pageSettingsFile, CLAMPED_TO_SINGLE_ARG_CALL_REGEX)
        val multiArgHits = regexHitsIn(pageSettingsFile, CLAMPED_TO_MULTI_ARG_CALL_REGEX)

        assertWithMessage(
            "$PAGE_SETTINGS_FILE_NAME 안 단일 인자 clampedTo(...) 호출 수(${singleArgHits.size})가 " +
                "${EXPECTED_CLAMPED_TO_SINGLE_ARG_CALLS_IN_PAGE_SETTINGS} 가 아니다(로드·전치 " +
                "경로는 기본값만 써야 한다) — 실제=${singleArgHits.map { it.describe() }}"
        )
            .that(singleArgHits).hasSize(EXPECTED_CLAMPED_TO_SINGLE_ARG_CALLS_IN_PAGE_SETTINGS)
        assertWithMessage(
            "$PAGE_SETTINGS_FILE_NAME 안 2인자 clampedTo(...) 호출이 0건이 아니다 — 로드·전치 " +
                "경로에 본문 하한이 새면 무보정 로드 계약이 깨진다 — 실제=${multiArgHits.map { it.describe() }}"
        )
            .that(multiArgHits).isEmpty()
    }

    /**
     * `.clampedTo(` 위치 인자 2인자 호출이 `app/src/main` 전역에서 0건이다 — 위 테스트의
     * `PageSettings.kt` 국소 pin 을 전역으로 확장해, 다른 파일이 위치 인자로 본문 하한을
     * 주입하는 경로가 새로 생겨도 검출한다(R50·P57). 발행 정규화(`LayoutTab.withContentFloor`)
     * 의 `minContentEmu` 명명 인자 주입 1건은 단언 4 가 pin 하므로 여기서는 제외한다 — 광역
     * [CLAMPED_TO_MULTI_ARG_CALL_REGEX] 를 전역에 그대로 쓰면 그 정당한 주입처가 잡혀 상시
     * RED 다. 제외가 공허하지 않도록 전역 다인자 호출 총수가 명명 주입 기대 수와 같음을 먼저
     * 단언한다.
     */
    @Test
    fun `clampedTo 위치 인자 2인자 호출이 main 전역에서 0건이다`() {
        val multiArgHits = scannedFiles.flatMap { regexHitsIn(it, CLAMPED_TO_MULTI_ARG_CALL_REGEX) }
        assertWithMessage(
            "main 전역 clampedTo(...) 다인자 호출 총수(${multiArgHits.size})가 명명 인자 주입 기대 수" +
                "(${EXPECTED_MIN_CONTENT_EMU_NAMED_ARG_HITS})와 다르다 — 발행 정규화 밖의 다인자 " +
                "호출이 생겼거나 주입처가 사라졌다 — 실제=${multiArgHits.map { it.describe() }}"
        ).that(multiArgHits).hasSize(EXPECTED_MIN_CONTENT_EMU_NAMED_ARG_HITS)

        val positionalHits = scannedFiles.flatMap { regexHitsIn(it, CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX) }
        assertWithMessage(residueMessage("clampedTo(...) 위치 인자 2인자 호출(main 전역)", positionalHits))
            .that(positionalHits).isEmpty()
    }

    /**
     * `LayoutTab.kt` 의 6 개 `PageSettings` 발행 지점이 발행 정규화(`publish`) 단일 관문을
     * 지나면, 그 함수 몸체 안 한 곳을 제외하고는 `onPageSettingsChanged(` 를 직접 호출하지
     * 않아야 한다 — 텍스트 리터럴 출현 총수가 정확히 1이어야 한다.
     */
    @Test
    fun `LayoutTab 안 onPageSettingsChanged 직접 호출이 발행 정규화 단일 관문 하나뿐이다`() {
        val layoutTabFile = scannedFiles.firstOrNull { it.name == LAYOUT_TAB_FILE_NAME }
            ?: error("$LAYOUT_TAB_FILE_NAME 을 app/src/main 스캔 우주에서 찾지 못했다 — 파일이 옮겨졌을 수 있다")

        val count = literalCountIn(layoutTabFile, ON_PAGE_SETTINGS_CHANGED_CALL_LITERAL)

        assertWithMessage(
            "${relativePath(layoutTabFile)} 안 \"$ON_PAGE_SETTINGS_CHANGED_CALL_LITERAL\" 출현 " +
                "수($count)가 ${EXPECTED_ON_PAGE_SETTINGS_CHANGED_CALLS_IN_LAYOUT_TAB} 이 아니다 " +
                "— 발행 지점들이 단일 정규화 관문(publish)을 거치지 않고 직접 " +
                "onPageSettingsChanged 를 호출하고 있다."
        ).that(count).isEqualTo(EXPECTED_ON_PAGE_SETTINGS_CHANGED_CALLS_IN_LAYOUT_TAB)
    }

    /**
     * 본문 하한 리터럴(720,000 EMU = 20mm)이 `app/src/main` 전역에 인라인으로 등장하지 않는다는
     * 단언이다 — 확정 상수 형태는 `MIN_CONTENT_EXTENT_EMU: Long = 20L * EMU_PER_MM_LONG`(주석은
     * 쉼표 표기 `// 720,000`)이라 소유자 `LayoutTab.kt` 안에서도 `720_?000` 리터럴은 0행이다
     * (실측: `git grep -nE "720_?000" -- app/src/main` = 0행). 소유자 제외 필터를 두지 않고 전역
     * 0행으로 판정한다 — 필터를 두면 판별 대상이 애초에 없는 공허 검사가 된다. followup ⑥ 의
     * `32_?766` stray leg 와 대칭 구조였던 원안(소유자 pin)을 실측이 뒤집었다.
     */
    @Test
    fun `본문 하한 리터럴 720000 은 main 전역 인라인이 0행이다`() {
        val hits = scannedFiles.flatMap { regexHitsIn(it, CONTENT_FLOOR_LITERAL_REGEX) }

        assertWithMessage(residueMessage("본문 하한 리터럴(720,000, main 전역 인라인)", hits, CONTENT_FLOOR_GUIDANCE))
            .that(hits).isEmpty()
    }

    /**
     * 위장 주입 양성·음성 대조 — 판별식 7종(`ORIENTATION_TOKEN_REGEX`·`COPY_PAGE_SIZE_REGEX`·
     * `MIN_CONTENT_EMU_NAMED_ARG_REGEX`·`CLAMPED_TO_SINGLE_ARG_CALL_REGEX`·
     * `CLAMPED_TO_MULTI_ARG_CALL_REGEX`·`CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX`·
     * `CONTENT_FLOOR_LITERAL_REGEX`)이 실제로 의도한 형태를
     * 잡고, 무관한 형태는 지나치지 않는지를 실제 판별자(위 테스트들이 쓰는 바로 그 인스턴스)로
     * 직접 검증한다.
     */
    @Test
    fun `판별식이 위조 양성 샘플을 매치하고 음성 샘플은 미매치한다`() {
        assertThat(ORIENTATION_TOKEN_REGEX.containsMatchIn("val orientation: String? = null")).isTrue()
        assertThat(ORIENTATION_TOKEN_REGEX.containsMatchIn("enum class PageOrientation { PORTRAIT }")).isTrue()
        assertThat(ORIENTATION_TOKEN_REGEX.containsMatchIn("PageSurfaceGeometry.orientedPageSize")).isTrue()
        assertThat(ORIENTATION_TOKEN_REGEX.containsMatchIn("val isWide: Boolean get() = width > height")).isFalse()

        assertThat(
            COPY_PAGE_SIZE_REGEX.containsMatchIn(
                "value.copy(\n    margins = newMargins,\n    pageSize = newPageSize\n)"
            )
        ).isTrue()
        assertThat(COPY_PAGE_SIZE_REGEX.containsMatchIn("value.copy(pageSize = newPageSize)")).isTrue()
        assertThat(
            COPY_PAGE_SIZE_REGEX.containsMatchIn(
                "value.copy(margins = margins.clampedTo(newPageSize), pageSize = newPageSize)"
            )
        ).isTrue()
        assertThat(COPY_PAGE_SIZE_REGEX.containsMatchIn("onPageSettingsChanged(currentPageSettings.withPageSize(newPageSize))"))
            .isFalse()
        assertThat(COPY_PAGE_SIZE_REGEX.containsMatchIn("val pageSize = PageSize.A4")).isFalse()

        // D16 — minContentEmu 명명 인자 / clampedTo 호출 형태 / 본문 하한 리터럴.
        assertThat(MIN_CONTENT_EMU_NAMED_ARG_REGEX.containsMatchIn("margins.clampedTo(size, minContentEmu = MIN_CONTENT_EXTENT_EMU)"))
            .isTrue()
        assertThat(MIN_CONTENT_EMU_NAMED_ARG_REGEX.containsMatchIn("margins.clampedTo(target)")).isFalse()

        assertThat(CLAMPED_TO_MULTI_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(target, 720_000)")).isTrue()
        assertThat(
            CLAMPED_TO_MULTI_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(size, minContentEmu = MIN_CONTENT_EXTENT_EMU)")
        ).isTrue()
        assertThat(CLAMPED_TO_MULTI_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(target)")).isFalse()
        assertThat(
            CLAMPED_TO_MULTI_ARG_CALL_REGEX.containsMatchIn(
                "fun clampedTo(pageSize: PageSize, minContentEmu: Long = I_P2_MIN_CONTENT_EMU): PageMargins {"
            )
        ).isFalse()

        // 위치 인자 판별식 — 둘째 인자가 minContentEmu 명명 인자면 제외, 위치 인자·개행 위치 인자는 매치.
        assertThat(CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(target, 720_000)")).isTrue()
        assertThat(CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(target,MIN_CONTENT_EXTENT_EMU)")).isTrue()
        assertThat(
            CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(\n    pageSize,\n    720_000,\n)")
        ).isTrue()
        assertThat(
            CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(size, minContentEmu = MIN_CONTENT_EXTENT_EMU)")
        ).isFalse()
        assertThat(
            CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(\n    pageSize,\n    minContentEmu = X,\n)")
        ).isFalse()
        assertThat(CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(target)")).isFalse()
        assertThat(
            CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX.containsMatchIn(
                "fun clampedTo(pageSize: PageSize, minContentEmu: Long = I_P2_MIN_CONTENT_EMU): PageMargins {"
            )
        ).isFalse()

        assertThat(CLAMPED_TO_SINGLE_ARG_CALL_REGEX.containsMatchIn("margins.clampedTo(target)")).isTrue()
        assertThat(
            CLAMPED_TO_SINGLE_ARG_CALL_REGEX.containsMatchIn(
                "fun clampedTo(pageSize: PageSize, minContentEmu: Long = I_P2_MIN_CONTENT_EMU): PageMargins {"
            )
        ).isFalse()

        assertThat(CONTENT_FLOOR_LITERAL_REGEX.containsMatchIn("val x = 720_000L")).isTrue()
        assertThat(CONTENT_FLOOR_LITERAL_REGEX.containsMatchIn("1_720_000")).isFalse()
    }

    private companion object {

        /**
         * 이 게이트 자신은 우주에서 제외한다 — 판별 정규식 리터럴과 위장 주입 샘플이 검출 대상
         * 형태를 그대로 담고 있어, 포함하면 게이트가 자기 자신만 보고 상시 RED 가 된다.
         */
        private const val SELF_FILE_NAME = "PageExtentResidueSourceGateTest.kt"

        /** `app/src/main` 스캔 우주가 이 이하로 줄면 우주 정의 결함이라는 vacuous-green 하한(현재 290). */
        private const val MIN_SCANNED_MAIN_KT_FILES = 150

        private const val PAGE_SETTINGS_FILE_NAME = "PageSettings.kt"
        private const val DNOTE_FORMAT_VERSION_FILE_NAME = "DnoteFormatVersion.kt"
        private const val LAYOUT_TAB_FILE_NAME = "LayoutTab.kt"

        /**
         * `PageSettingsWire.orientation` 필드 선언·`fromWire`/`PageSettingsSerializer` KDoc 의
         * 구세대 wire 키 서술(P16) 총 hit 수. 실측(2026-09 Stage 7 착수 시점): `:57, :111, :115,
         * :118, :126, :128, :285, :288, :297, :301, :305, :327`(×2 — 같은 줄에 `Orientation` ·
         * `orientation` 두 hit).
         */
        private const val EXPECTED_ORIENTATION_HITS_IN_PAGE_SETTINGS = 13

        /**
         * v2.7 changelog 항목이 폐지된 `PageSettings.orientation` 필드·`Orientation` enum 을
         * 서술하는 hit 수. 실측: `:130`(× 2 — 같은 줄에 `orientation` · `Orientation` 두 hit),
         * `:132`.
         */
        private const val EXPECTED_ORIENTATION_HITS_IN_DNOTE_FORMAT_VERSION = 3

        /**
         * `LayoutTab.kt` 안 `withPageSize(` 텍스트 리터럴 출현 총수 하한 — 호출부 4(방향 토글 2
         * `:190`·`:206`, 프리셋 적용 1 `:336`, 용지 2필드 commit 1 `:159`) + 클래스 KDoc 서술
         * 1(`:57`). 하한을 호출부 수(4)로 두면 호출부 하나가 사라져도 KDoc 서술만으로 count=4
         * 가 유지돼 단일 관문 우회 회귀를 놓친다 — 오라클을 KDoc 서술까지 포함한 총 출현 수로
         * 잡았으므로 하한도 그 총수(5)로 맞춘다.
         */
        private const val MIN_WITH_PAGE_SIZE_CALLS_IN_LAYOUT_TAB = 5

        private const val WITH_PAGE_SIZE_CALL_LITERAL = "withPageSize("

        /** `orientedPageSize` · `PageOrientation` · 대소문자 무관 `orientation` 단어 경계 토큰. */
        private val ORIENTATION_TOKEN_REGEX = Regex("""orientedPageSize|PageOrientation|[Oo]rientation\b""")

        /**
         * `copy(` 뒤 임의 선행 인자(개행 포함)를 거쳐 `pageSize =` 가 나오는 다인자 재구성 —
         * `withPageSize` 단일 관문을 우회하는 형태. 선행 인자 안에 괄호 1중첩(예:
         * `margins.clampedTo(newPageSize)` 같은 함수 호출)이 있어도 잡도록 `[^()]*` 가 아니라
         * `(?:[^()]|\([^()]*\))*` 로 괄호 균형까지 허용한다 — 좁은 판별식은 여백을 수동
         * clampedTo 한 뒤 pageSize 와 함께 copy 재구성하는, 이 코드베이스에서 가장 자연스러운
         * 우회 형태를 그대로 지나친다.
         */
        private val COPY_PAGE_SIZE_REGEX =
            Regex("""copy\(\s*(?:(?:[^()]|\([^()]*\))*,\s*)?pageSize\s*=""")

        /** `main` 전역에서 이 명명 인자 전달이 딱 한 곳(발행 정규화)에만 있어야 한다. */
        private val MIN_CONTENT_EMU_NAMED_ARG_REGEX = Regex("""\bminContentEmu\s*=""")
        private const val EXPECTED_MIN_CONTENT_EMU_NAMED_ARG_HITS = 1

        /** `.clampedTo(` 뒤 콤마 없이 인자 하나만 오는 단일 인자 호출(점 호출부만 — 선언 제외). */
        private val CLAMPED_TO_SINGLE_ARG_CALL_REGEX = Regex("""\.clampedTo\([^,()]*\)""")

        /** `.clampedTo(` 뒤 닫는 괄호 전에 콤마가 오는 다인자 호출(점 호출부만 — 명명 인자 포함). */
        private val CLAMPED_TO_MULTI_ARG_CALL_REGEX = Regex("""\.clampedTo\([^)]*,""")

        /**
         * `.clampedTo(` 다인자 호출 중 둘째 인자가 `minContentEmu` 명명 인자로 시작하지 **않는** 위치
         * 인자 호출(점 호출부만). 첫 인자는 콤마·괄호를 포함하지 않는 단일 식으로 한정하고, 콤마 바로
         * 뒤의 부정 전방 탐색이 공백·개행을 스스로 소비해 `,` 와 `minContentEmu` 사이의 개행도 제외
         * 대상으로 본다(전방 탐색 밖에 `\s*` 를 두면 0 문자 매치 역추적으로 명명 인자가 새로 잡힌다).
         */
        private val CLAMPED_TO_POSITIONAL_ARG_CALL_REGEX = Regex("""\.clampedTo\([^,()]*,(?!\s*minContentEmu\s*=)""")

        private const val EXPECTED_CLAMPED_TO_SINGLE_ARG_CALLS_IN_PAGE_SETTINGS = 2

        private const val ON_PAGE_SETTINGS_CHANGED_CALL_LITERAL = "onPageSettingsChanged("
        private const val EXPECTED_ON_PAGE_SETTINGS_CHANGED_CALLS_IN_LAYOUT_TAB = 1

        /**
         * 본문 하한 리터럴(20mm) — 언더스코어 구분 표기(`720_000`)와 순수 숫자(`720000`) 모두
         * 매치하되, 숫자 경계 앵커로 `1_720_000` 같은 상위 자릿수 안 부분 일치는 배제한다.
         */
        private val CONTENT_FLOOR_LITERAL_REGEX = Regex("""(?<![0-9_])720_?000(?![0-9_])""")

        private const val DISPOSITION_GUIDANCE =
            "정당한 신규 정의처면 소유자 pin 을 갱신하라 — 사본/회귀면 withPageSize 단일 관문으로 되돌려라."

        /** 본문 하한 리터럴(720,000) 잔존 축 전용 안내 — `DISPOSITION_GUIDANCE` 의 일반 문구는 이 축에 부적합하다. */
        private const val CONTENT_FLOOR_GUIDANCE =
            "본문 하한은 LayoutTab.kt 의 MIN_CONTENT_EXTENT_EMU(20L × EMU_PER_MM_LONG) 한 곳에서만 유도한다 — 원값 인라인이면 그 상수 참조로 되돌려라."
    }
}
