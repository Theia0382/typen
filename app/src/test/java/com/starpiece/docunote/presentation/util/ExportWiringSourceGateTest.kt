package com.starpiece.docunote.presentation.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.testing.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * 내보내기 결선의 구조 게이트 — 세 내보내기 경로(Library `.dnote` · Library PDF · Editor PDF)가 출력 열기 ·
 * 결과 안내 공유 함수를 거치고, `.dnote` 선택기가 일반 바이너리 MIME 을 요청하는지 소스 구조로 본다.
 *
 * # 지키는 규칙
 *
 * - **G-1 · G-2 (출력 열기 단일 지점)**: SAF 출력 스트림은 [openExportOutputStream] 이 있는
 *   `presentation/util/SafDocuments.kt` 한 곳에서만, 모드 인자를 주어 연다. 모드 없는 `openOutputStream(uri)`
 *   는 모드 `"w"` 이고, `"w"` 의 잘라 내기 여부는 제공자 재량이다 — 로컬 저장소 제공자는 잘라 내지 않아,
 *   사용자가 저장 화면에서 기존 파일을 골라 "바꾸기" 하면 새 내용 뒤에 기존 파일의 꼬리 바이트가 남는다
 * - **G-4 (`.dnote` 선택기 MIME)**: Library 화면의 `.dnote` 내보내기 선택기는
 *   [com.starpiece.docunote.presentation.compose.screens.library.DNOTE_GENERIC_MIME_TYPE] 을
 *   요청하고 형식 MIME(`DnoteFileType.MIME_TYPE` — 직렬화 계층의 `DnoteFormat.MIME_TYPE` 도 같은 값)을 요청하지
 *   않는다 — 형식 MIME 은 시스템에 등록돼 있지 않아 문서 제공자가 이름 충돌 번호를 확장자 뒤에 붙인다
 *   (`새 문서.dnote (1)`)
 * - **G-5 (결과 안내 결선)**: 결과 문서의 실제 이름 조회는 SAF 결선 컴포넌트
 *   ([com.starpiece.docunote.presentation.saf.SafDocumentTransfers])가, 그 이름과 제안 이름을 견준 결과 안내
 *   ([exportResultNotice])는 알림 구현([com.starpiece.docunote.presentation.notice.ToastUserNotifier])이 맡는다 —
 *   Library 화면 · Editor 호스트는 결과 안내를 직접 만들지 않고 결선 컴포넌트에 넘긴다
 *
 * 판별 규칙 · 문면 자체는 [ExportResultNoticeTest] 가, 열기 모드와 폴백은 [SafDocumentsTest] 가 실행으로 본다.
 * 이 게이트는 결선이 그 함수들을 부르는지만 본다.
 *
 * # 판정
 *
 * 범위는 `src/main/java/com/starpiece/docunote/` 아래 모든 `.kt`(재귀)다(Gradle 단위 테스트 작업 디렉터리가
 * 모듈 루트라 상대 경로가 그대로 성립한다). 판정 전에 주석을 걷어낸다([stripKotlinComments] — 문자열
 * 리터럴은 남기므로 문자열 안의 출현도 센다. 보수적이다). 경로 오타 · 범위 이동으로 스캔이 비어 공허하게
 * 통과하지 않도록 스캔 파일 수 하한과 도우미 안 출현 수를 먼저 단언한다(G-3).
 */
class ExportWiringSourceGateTest {

    private val sources: Map<String, String> by lazy {
        val root = File(SCAN_ROOT)
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .associate { it.relativeTo(root).invariantSeparatorsPath to stripKotlinComments(it.readText()) }
    }

    private fun source(path: String): String =
        sources[path] ?: error("스캔 범위에 없는 파일 — 경로가 바뀌었을 수 있다: $path")

    @Test
    fun G3_scanIsNotVacuous() {
        assertWithMessage("스캔 파일 수").that(sources.size).isAtLeast(MIN_SCANNED_FILES)
        assertWithMessage("출력 열기 도우미 안의 openOutputStream 출현")
            .that(OPEN_OUTPUT_STREAM.findAll(source(HELPER_FILE)).count())
            .isAtLeast(1)
    }

    @Test
    fun G1_outputStreamsAreOpenedOnlyInHelper() {
        val violations = sources
            .filterKeys { it != HELPER_FILE }
            .flatMap { (path, code) -> openOutputStreamViolations(path, code) }

        assertWithMessage("출력 열기 도우미 밖의 openOutputStream 호출").that(violations).isEmpty()
    }

    @Test
    fun G2_helperAlwaysPassesMode() {
        assertWithMessage("모드 인자 없는 openOutputStream 호출")
            .that(singleArgumentCalls(source(HELPER_FILE)))
            .isEmpty()
    }

    @Test
    fun G4_dnoteExportPickerRequestsGenericMime() {
        val library = source(LIBRARY_SCREEN)

        assertWithMessage("일반 바이너리 MIME 을 요청하는 선택기 계약")
            .that(CREATE_DOCUMENT_GENERIC.findAll(library).count())
            .isEqualTo(1)
        assertWithMessage("형식 MIME 을 요청하는 선택기 계약")
            .that(CREATE_DOCUMENT_FORMAT.findAll(library).count())
            .isEqualTo(0)
    }

    @Test
    fun G5_everyExportPathBuildsResultNotice() {
        for ((path, expected) in listOf(LIBRARY_SCREEN to 0, EDITOR_HOST to 0)) {
            val code = source(path)
            assertWithMessage("$path 의 exportResultNotice 호출 수")
                .that(EXPORT_RESULT_NOTICE.findAll(code).count())
                .isEqualTo(expected)
            assertWithMessage("$path 의 queryDisplayName 호출 수")
                .that(QUERY_DISPLAY_NAME.findAll(code).count())
                .isEqualTo(expected)
        }
        assertWithMessage("SAF 결선 컴포넌트의 결과 문서 이름 조회(내보내기 완료 알림에 싣는다)")
            .that(SAF_QUERY_DISPLAY_NAME.findAll(source(TRANSFERS)).count())
            .isAtLeast(1)
        assertWithMessage("알림 구현의 exportResultNotice 호출")
            .that(EXPORT_RESULT_NOTICE.findAll(source(NOTIFIER)).count())
            .isAtLeast(1)
    }

    @Test
    fun contrast_wiringStyleCallIsViolation_kdocMentionIsNot_helperCallWithModeIsNot() {
        val wiringSample = "val output = resolver.openOutputStream(uri)\n"
        assertThat(openOutputStreamViolations("Sample.kt", stripKotlinComments(wiringSample))).hasSize(1)

        val kdocSample = "/**\n * 예: resolver.openOutputStream(uri)\n */\nfun sample() = Unit\n"
        assertThat(openOutputStreamViolations("Sample.kt", stripKotlinComments(kdocSample))).isEmpty()

        val helperSample = "resolver.openOutputStream(uri, EXPORT_OUTPUT_MODE)\n"
        assertThat(singleArgumentCalls(stripKotlinComments(helperSample))).isEmpty()
        assertThat(singleArgumentCalls(stripKotlinComments(wiringSample))).hasSize(1)
    }

    private fun openOutputStreamViolations(path: String, code: String): List<String> =
        OPEN_OUTPUT_STREAM.findAll(code).map { match -> "$path: ${lineTextAt(code, match.range.first)}" }.toList()

    /** 괄호 짝으로 인자 목록을 잘라, 최상위 쉼표가 없는(인자 하나인) `openOutputStream(` 호출이 있는 코드 줄. */
    private fun singleArgumentCalls(code: String): List<String> =
        OPEN_OUTPUT_STREAM.findAll(code).filter { match ->
            var depth = 0
            var hasTopLevelComma = false
            var i = match.range.last
            while (i < code.length) {
                when (code[i]) {
                    '(' -> depth++
                    ')' -> { depth--; if (depth == 0) break }
                    ',' -> if (depth == 1) hasTopLevelComma = true
                }
                i++
            }
            !hasTopLevelComma
        }.map { lineTextAt(code, it.range.first) }.toList()

    /**
     * [offset] 이 속한 코드 줄의 텍스트(앞뒤 공백 제거). 주석을 걷어낸 텍스트에서는 블록 주석이 줄바꿈째
     * 사라져 줄 번호가 원본 파일과 어긋나므로, 위반 위치는 줄 번호 대신 그 줄의 코드로 보인다.
     */
    private fun lineTextAt(code: String, offset: Int): String {
        val start = code.lastIndexOf('\n', offset - 1) + 1
        val end = code.indexOf('\n', offset).let { if (it < 0) code.length else it }
        return code.substring(start, end).trim()
    }

    private companion object {
        const val SCAN_ROOT = "src/main/java/com/starpiece/docunote"
        const val HELPER_FILE = "presentation/util/SafDocuments.kt"
        const val LIBRARY_SCREEN = "presentation/compose/screens/library/LibraryScreen.kt"
        const val EDITOR_HOST = "presentation/compose/screens/editor/EditorScreenHost.kt"
        const val TRANSFERS = "presentation/saf/SafDocumentTransfers.kt"
        const val NOTIFIER = "presentation/notice/ToastUserNotifier.kt"

        /** 스캔 파일 수 하한(도입 시점 실측 378 — 범위가 통째로 비는 공허 통과만 막는다). */
        const val MIN_SCANNED_FILES = 300

        val OPEN_OUTPUT_STREAM = Regex("""\bopenOutputStream\s*\(""")
        val CREATE_DOCUMENT_GENERIC = Regex("""\bCreateDocument\s*\(\s*DNOTE_GENERIC_MIME_TYPE\s*\)""")
        val CREATE_DOCUMENT_FORMAT = Regex("""\bCreateDocument\s*\(\s*(DnoteFormat|DnoteFileType)\s*\.\s*MIME_TYPE\s*\)""")
        val EXPORT_RESULT_NOTICE = Regex("""\bexportResultNotice\s*\(""")
        val QUERY_DISPLAY_NAME = Regex("""\bqueryDisplayName\s*\(""")
        /** 내보내기 대상(`target`)의 실제 이름 조회 — 가져오기 원본(`source`)의 표시명 조회는 세지 않는다. */
        val SAF_QUERY_DISPLAY_NAME = Regex("""\bsaf\s*\.\s*queryDisplayName\s*\(\s*target\s*\)""")
    }
}
