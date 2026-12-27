package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * composition 범위 코루틴의 메인 복귀 규칙(ui-assembly Spec UI-INV7)이 화면 소스에서
 * 지켜지는지 보는 구조 게이트.
 *
 * 규칙: composition 범위 코루틴이 메인이 아닌 스레드에서 끝날 수 있는 작업을 기다리면, 그 결과는
 * `withMainResume { … }` 안에서 돌려받아 메인 스레드에서 상태에 반영한다. 흐름 수집(`collectAsState` ·
 * `collectAsStateWithLifecycle` — 수명 인지 수집도 수집 블록은 호출자 문맥에서 돈다)은 수집 문맥 인자를
 * `Dispatchers.Main.immediate` 로 준다.
 *
 * 이 게이트는 2차 가드다. 1차 가드는 실행 오라클(`OffMainSnapshotProbe` 를 쓰는
 * `CompositionMainResumeGuardTest` · `LibraryItemCardTest` LIC-15)이고, 이 게이트는 단위 테스트가
 * 실행으로 확인하지 않는 지점(외부 열기 대기열 수집, Editor 의 최근 사용 색 수집)과 앞으로 생길 코드를 소스 구조로
 * 본다. Library 화면의 생성 · 이름 변경 · 삭제 · 가져오기 · 내보내기, 외부 열기 가져오기, Editor 의 PDF 내보내기는 앱 수명
 * 실행기(composition 밖)에서 돌고, Library 목록 상태는 상태 보유자가 메인에서 갱신해 이 규칙의 대상이 아니다.
 *
 * # 판정
 *
 * - **G-S1 (구조 family)**: 스캔 범위의 모든 `withContext(` 호출은, 중괄호 짝으로 계산한 둘러싼 블록
 *   사슬 안에 `withMainResume {` 블록이 있어야 한다. 인자와 무관하다(`Dispatchers` 상수 · 주입
 *   디스패처 변수 · 합성 문맥 모두). 인자가 `Dispatchers.Main` 으로 시작하는 직접 호출은 둘러싸임과
 *   무관하게 위반이다 — 규칙의 코드상 형태는 `withMainResume` 하나다
 * - **G-S2 (지점 원장)**: 호출자에 `withContext` 가 없는 off-main 완료 지점(데이터 계층 포트 · 출력
 *   포트 · 확보 콜백의 suspend 호출)을 [LEDGER] 로 고정하고, 각 출현이 `withMainResume {` 안에 있어야
 *   한다. 흐름 수집 지점은 [COLLECT_LEDGER] 로 고정하고, 호출 인자에 `context = Dispatchers.Main.immediate`
 *   가 있어야 한다. 원장 항목이 소스에서 사라지면(이름 변경 · 이동) 실패시켜 게이트가 조용히 대상 없이
 *   통과하지 않게 한다
 *
 * # 한계
 *
 * G-S2 는 원장 방식이라 새로 생기는 포트 호출 지점과 메인이 아닌 스레드에서 값을 내는 흐름의 새 수집 지점은
 * 잡지 못한다 — 그런 지점이 테스트에서 합성되면 실행 오라클이 잡고, 그렇지 않으면 Spec 규칙과 리뷰가 막는다.
 * G-S1 은 보수적이다 — composition 코루틴이 아닌 자리(예: compose 패키지 안의 비-Composable suspend
 * 도우미)의 `withContext` 도 위반으로 센다. 그런 도우미가 생기면 본문을 `withMainResume { … }` 로
 * 감싼다(메인에서 부르면 들어갈 때 dispatch 가 없다).
 *
 * # 스캔
 *
 * 범위는 `presentation/compose` · `core/ui` 아래와, 앱에 들어가는 모든 모듈에서 Compose 런타임(`androidx.compose.runtime`)을 import 하는
 * `.kt` 다. composable 은 이 import 없이 쓸 수 없으므로 화면 코드가 다른 모듈로 옮겨 가도 범위에 남는다. 정의
 * 파일 [DEFINITION_FILE] 은 뺀다 — 함수 본문 자체가 `withContext(Dispatchers.Main.immediate, block)` 이다.
 * 판정 전에 주석 · 문자열 · 문자 리터럴을 공백으로 지워(줄 · 위치 보존) 문면 속 출현을 세지 않는다.
 * 경로 오타 · 범위 이동으로 스캔이 비어 공허하게 통과하지 않도록 스캔 파일 수 · `withContext(` 출현 수의
 * 하한을 먼저 단언한다.
 */
class CompositionMainResumeSourceGateTest {

    private val scanned: List<SourceFile> by lazy {
        RepositorySources.repository.run {
            mainKotlin().filter { it.name != DEFINITION_FILE }
                .filter { SCREEN_PACKAGES.any(packagePathOf(it)::startsWith) || COMPOSE_RUNTIME_IMPORT.containsMatchIn(it.readText()) }
                .map { SourceFile(packagePathOf(it), sanitize(it.readText())) }
                .sortedBy { it.path }
        }
    }

    @Test
    fun `스캔 범위가 비어 있지 않다`() {
        assertWithMessage("화면 소스를 찾지 못했다")
            .that(scanned.size).isAtLeast(MIN_SCANNED_FILES)
        val withContextCount = scanned.sumOf { WITH_CONTEXT_CALL.findAll(it.text).count() }
        assertWithMessage("스캔 범위의 withContext( 출현이 하한보다 적다 — 범위가 줄었거나 판정 대상이 사라졌다")
            .that(withContextCount).isAtLeast(MIN_WITH_CONTEXT_CALLS)
    }

    @Test
    fun `G-S1 - withContext 호출은 모두 withMainResume 블록 안에 있다`() {
        val violations = scanned.flatMap { source ->
            WITH_CONTEXT_CALL.findAll(source.text).mapNotNull { match ->
                when {
                    isDirectMainCall(source.text, match.range.last + 1) -> "${source.path}:${source.lineOf(match.range.first)} (withContext(Dispatchers.Main…) 직접 호출 — withMainResume 을 쓴다)"
                    !isInsideMainResume(source.text, match.range.first) -> "${source.path}:${source.lineOf(match.range.first)}"
                    else -> null
                }
            }.toList()
        }
        assertWithMessage(
            "composition 코루틴의 off-main 완료 결과는 withMainResume { … } 안에서 돌려받아야 한다(UI-INV7). 위반:\n" +
                violations.joinToString("\n")
        ).that(violations).isEmpty()
    }

    @Test
    fun `G-S2 - 원장의 off-main 지점은 withMainResume 블록 안에 있다`() {
        val missing = mutableListOf<String>()
        val violations = mutableListOf<String>()
        for ((path, call) in LEDGER) {
            val source = scanned.firstOrNull { it.path.endsWith("/$path") }
            val positions = source?.let { s -> s.positionsOf(call) }.orEmpty()
            if (source == null || positions.isEmpty()) {
                missing += "$path — $call"
                continue
            }
            positions.filterNot { isInsideMainResume(source.text, it) }
                .forEach { violations += "${source.path}:${source.lineOf(it)} — $call" }
        }
        for ((path, call) in COLLECT_LEDGER) {
            val source = scanned.firstOrNull { it.path.endsWith("/$path") }
            val positions = source?.let { s -> s.positionsOf(call) }.orEmpty()
            if (source == null || positions.isEmpty()) {
                missing += "$path — $call"
                continue
            }
            positions.filterNot { hasMainCollectContext(source.text, it + call.length - 1) }
                .forEach { violations += "${source.path}:${source.lineOf(it)} — $call (context = Dispatchers.Main.immediate 없음)" }
        }
        assertWithMessage(
            "원장 항목이 소스에서 사라졌다 — 이름이 바뀌었거나 옮겨졌으면 원장을 함께 고친다:\n" +
                missing.joinToString("\n")
        ).that(missing).isEmpty()
        assertWithMessage(
            "원장의 off-main 완료 지점은 withMainResume { … } 안(흐름 수집은 메인 수집 문맥)이어야 한다(UI-INV7). 위반:\n" +
                violations.joinToString("\n")
        ).that(violations).isEmpty()
    }

    @Test
    fun `파서 자기진단 - 둘러쌈 판정과 주석 · 문자열 제외`() {
        val enclosed = sanitize("fun a() { x { withMainResume { y { withContext(Dispatchers.IO) { 1 } } } } }")
        assertThat(isInsideMainResume(enclosed, enclosed.indexOf("withContext("))).isTrue()

        val bare = sanitize("fun a() { x { withContext(Dispatchers.IO) { 1 } } }")
        assertThat(isInsideMainResume(bare, bare.indexOf("withContext("))).isFalse()

        val sibling = sanitize("fun a() { withMainResume { 1 }\n withContext(Dispatchers.IO) { 2 } }")
        assertThat(isInsideMainResume(sibling, sibling.indexOf("withContext("))).isFalse()

        val inComment = sanitize("// withContext(Dispatchers.IO)\n/* withContext( { */ val s = \"withContext( {\" + '{'")
        assertThat(WITH_CONTEXT_CALL.findAll(inComment).count()).isEqualTo(0)
        assertThat(inComment.count { it == '{' }).isEqualTo(0)

        val nestedComment = sanitize("/* a /* withContext( */ b */ withContext(Dispatchers.IO) { }")
        assertThat(WITH_CONTEXT_CALL.findAll(nestedComment).count()).isEqualTo(1)

        val template = sanitize("val s = \"\${item.id} { \"; withMainResume { withContext(Dispatchers.IO) { } }")
        assertThat(isInsideMainResume(template, template.indexOf("withContext("))).isTrue()

        val directMain = sanitize("withMainResume { withContext(\n    Dispatchers.Main.immediate) { 1 } }")
        val directMainArgs = WITH_CONTEXT_CALL.find(directMain)!!.range.last + 1
        assertThat(isInsideMainResume(directMain, directMain.indexOf("withContext("))).isTrue()
        assertThat(isDirectMainCall(directMain, directMainArgs)).isTrue()
        val ioCall = sanitize("withContext(Dispatchers.IO) { 1 }")
        assertThat(isDirectMainCall(ioCall, WITH_CONTEXT_CALL.find(ioCall)!!.range.last + 1)).isFalse()

        val mainCollect = sanitize("x.collectAsState(initial = 0, context = Dispatchers.Main.immediate)")
        assertThat(hasMainCollectContext(mainCollect, mainCollect.indexOf("collectAsState(") + "collectAsState(".length - 1)).isTrue()
        val plainCollect = sanitize("x.collectAsState(initial = 0)")
        assertThat(hasMainCollectContext(plainCollect, plainCollect.indexOf("collectAsState(") + "collectAsState(".length - 1)).isFalse()

        assertThat(sanitize("a\n// b\nc").count { it == '\n' }).isEqualTo(2)
    }

    private class SourceFile(val path: String, val text: String) {
        fun lineOf(index: Int): Int = text.substring(0, index).count { it == '\n' } + 1

        fun positionsOf(literal: String): List<Int> {
            val positions = mutableListOf<Int>()
            var from = text.indexOf(literal)
            while (from >= 0) {
                positions += from
                from = text.indexOf(literal, from + literal.length)
            }
            return positions
        }
    }

    private companion object {
        val SCREEN_PACKAGES = listOf("presentation/compose/", "core/ui/")

        val COMPOSE_RUNTIME_IMPORT = Regex("""(?m)^import androidx\.compose\.runtime\.""")

        /** 규칙의 정의 파일 — 본문이 `withContext(Dispatchers.Main.immediate, block)` 이라 스캔에서 뺀다. */
        const val DEFINITION_FILE = "MainResume.kt"

        /** 스캔 파일 수 하한(실측 수의 여유 — 정의 파일 제외). */
        const val MIN_SCANNED_FILES = 90

        /** 스캔 범위의 `withContext(` 출현 하한(실측 4). */
        const val MIN_WITH_CONTEXT_CALLS = 4

        val WITH_CONTEXT_CALL = Regex("""\bwithContext\s*\(""")

        const val MAIN_RESUME = "withMainResume"

        /** 호출자에 `withContext` 가 없는 off-main 완료 지점 — (경로의 끝, 호출 문면). */
        val LEDGER = listOf(
            "screens/editor/EditorScreenHost.kt" to "saveFailureStore.get(item.id)",
            "screens/library/LibraryItemCard.kt" to "onEnsureThumbnail(item.id)",
            "screens/EditorCanvasRegistrations.kt" to "awaitOriginals(",
            "screens/EditorCanvasRegistrations.kt" to "awaitDecoded(",
            "toolbar/ColorPaletteSelector.kt" to "provider()",
        )

        /**
         * composition 문맥에서 수집하는, 메인이 아닌 스레드에서 방출될 수 있는 흐름 — 수집 문맥이 메인이어야
         * 한다. 수명 인지 수집(`collectAsStateWithLifecycle`)도 수집 블록을 호출자 문맥에서 돌리므로 같다.
         */
        val COLLECT_LEDGER = listOf(
            "screens/editor/EditorScreenHost.kt" to "displayNameFlow.collectAsState(",
            "screens/editor/EditorScreenHost.kt" to "recentColors.collectAsStateWithLifecycle(",
            "screens/editor/EditorScreenHost.kt" to "savingState.collectAsStateWithLifecycle(",
            "navigation/AppNavHost.kt" to ".collectAsStateWithLifecycle(",
            "screens/EditorCanvas.kt" to "residencyEpoch.collectAsState(",
            "screens/EditorCanvas.kt" to "readyEpoch.collectAsState(",
        )

        /** [index] 위치를 둘러싼 중괄호 블록 사슬에 `withMainResume {` 블록이 있는가. */
        fun isInsideMainResume(text: String, index: Int): Boolean {
            val openers = ArrayDeque<Boolean>()
            for (i in 0 until index) {
                when (text[i]) {
                    '{' -> openers.addLast(identifierBefore(text, i) == MAIN_RESUME)
                    '}' -> openers.removeLastOrNull()
                }
            }
            return openers.any { it }
        }

        /**
         * [argumentStart] 에서 시작하는 `withContext(` 인자가 `Dispatchers.Main` 으로 시작하는가 — 둘러싸임과
         * 무관하게 위반이다(규칙의 코드상 형태는 `withMainResume` 하나).
         */
        fun isDirectMainCall(text: String, argumentStart: Int): Boolean =
            text.substring(argumentStart).trimStart().startsWith("Dispatchers.Main")

        /** [index] 앞의 공백을 건너뛴 자리에서 끝나는 식별자(없으면 빈 문자열). */
        fun identifierBefore(text: String, index: Int): String {
            var end = index
            while (end > 0 && text[end - 1].isWhitespace()) end--
            var start = end
            while (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] == '_')) start--
            if (start > 0 && text[start - 1] == '.') return ""
            return text.substring(start, end)
        }

        /** [openParen] 위치의 여는 괄호로 시작하는 호출 인자에 `context = Dispatchers.Main.immediate` 가 있는가. */
        fun hasMainCollectContext(text: String, openParen: Int): Boolean {
            var depth = 0
            var i = openParen
            while (i < text.length) {
                when (text[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) break
                    }
                }
                i++
            }
            val arguments = text.substring(openParen, minOf(i + 1, text.length))
            return Regex("""\bcontext\s*=\s*Dispatchers\.Main\.immediate\b""").containsMatchIn(arguments)
        }

        /**
         * 주석(`//` · 중첩 가능한 블록 주석) · 문자열(일반 · raw, 템플릿 포함) · 문자 리터럴을 공백으로
         * 바꾼다. 줄바꿈은 남겨 줄 번호와 위치를 보존한다.
         */
        fun sanitize(source: String): String {
            val out = StringBuilder(source.length)
            var i = 0
            fun blank(until: Int) {
                while (i < until && i < source.length) {
                    out.append(if (source[i] == '\n') '\n' else ' ')
                    i++
                }
            }
            while (i < source.length) {
                val c = source[i]
                when {
                    source.startsWith("//", i) -> blank(source.indexOf('\n', i).let { if (it < 0) source.length else it })
                    source.startsWith("/*", i) -> {
                        var depth = 0
                        var j = i
                        while (j < source.length) {
                            if (source.startsWith("/*", j)) {
                                depth++
                                j += 2
                            } else if (source.startsWith("*/", j)) {
                                depth--
                                j += 2
                                if (depth == 0) break
                            } else {
                                j++
                            }
                        }
                        blank(j)
                    }
                    source.startsWith("\"\"\"", i) -> {
                        val end = source.indexOf("\"\"\"", i + 3)
                        blank(if (end < 0) source.length else end + 3)
                    }
                    c == '"' -> {
                        var j = i + 1
                        while (j < source.length && source[j] != '"' && source[j] != '\n') {
                            j += if (source[j] == '\\') 2 else 1
                        }
                        blank(minOf(j + 1, source.length))
                    }
                    c == '\'' -> {
                        var j = i + 1
                        while (j < source.length && source[j] != '\'' && source[j] != '\n') {
                            j += if (source[j] == '\\') 2 else 1
                        }
                        blank(minOf(j + 1, source.length))
                    }
                    else -> {
                        out.append(c)
                        i++
                    }
                }
            }
            return out.toString()
        }
    }
}
