package com.starpiece.typen.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.sourcegate.kotlinCodeOnly
import org.junit.Test
import java.io.File

/**
 * 재개 tap 의 서식 의도 보존 배관(참고: editor Spec §4.3.3.3) **결선 좌표** 소스 드리프트 게이트 —
 * `EditorCanvas` 가 `EditorInputLayer` 에 세션 축 provider 를 실제로 넘기고,
 * `EditorInputLayer` 가 그것을 텍스트 처리기에 넘기고, 처리기가 그 부정을 `MoveCursor.resumesEditing` 에
 * 실제로 싣는지를 pin 한다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `resumesEditing` 값에 따른 pendingFormat 해제/보존 처분은 hosted 가드([ImeSessionColorSurfaceGuardTest]
 * T46)가 값으로 봉인하지만, `EditorCanvas` → `EditorInputLayer` → `TextInputHandler` 3단
 * 배관이 리터럴/상수(`{ true }` 고정 등)로 퇴화해도 hosted 가드 자신이 구성한 좌표(재개 tap 프렐류드)
 * 에서는 값이 달라지지 않는 결선 이음매다 — 선례 [ImeSessionWiringSourceGateTest] 와 같은 공백을
 * 같은 방식으로 메운다.
 *
 * # 오라클 성격
 *
 * "결선이 provider 심볼을 실제로 나르는가" 만 재고 값·동작은 재지 않는다(그건 hosted 오라클
 * 소관). denylist 가 아니라 **구조적 형태 매칭**이므로, 결선을 리터럴·상수·별도 사본으로 바꾸는
 * 변경은 표현을 어떻게 고르든 매칭 실패로 드러난다.
 */
class ImeSessionResumeWiringSourceGateTest {

    private val editorCanvasSource: String by lazy { File(EDITOR_CANVAS_SOURCE_PATH).readText() }
    private val inputSource: String by lazy {
        File(INPUT_SOURCE_DIRECTORY).walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }
            .joinToString("\n") { kotlinCodeOnly(it.readText()) }
    }

    /**
     * ① `EditorCanvas.kt` 의 `EditorInputLayer(` 호출 블록에서 `imeSessionActiveProvider` 가
     * `currentImeSessionActive`(`rememberUpdatedState` fresh read)에 결선된다.
     */
    @Test
    fun editorInputLayerCallIsWiredToCurrentImeSessionActive() {
        val block = extractBalancedBlock(
            source = editorCanvasSource,
            sourceLabel = "EditorCanvas",
            anchor = "EditorInputLayer(",
            openLength = "EditorInputLayer".length
        )

        assertWithMessage(
            "EditorCanvas 소스의 EditorInputLayer( 호출 블록에서" +
                " imeSessionActiveProvider = { currentImeSessionActive } 결선을 찾지 못했다 —" +
                " 재개 tap 판정의 세션 축 하향 결선이 리터럴/상수로 퇴화했다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch(IME_SESSION_ACTIVE_PROVIDER_WIRING_REGEX)
    }

    /** ② 입력 레이어가 받은 provider 를 그대로 텍스트 처리기의 콜백 묶음에 넘긴다 — 묶음을 만드는 곳은 하나다. */
    @Test
    fun inputLayerPassesTheProviderToTheTextHandler() {
        assertWithMessage("입력 폴더에서 imeSessionActive = imeSessionActiveProvider 결선이 정확히 1건이어야 한다")
            .that(HANDLER_PROVIDER_WIRING_REGEX.findAll(inputSource).count())
            .isEqualTo(1)
    }

    /**
     * ③ 커서 명령(`MoveCursor`)을 만드는 곳은 입력 폴더 전체에서 하나이고, 그 명령이 세션 축의 부정을 싣는다. tap · 해제 tap · 다중
     * tap 의 낙하가 모두 이 한 곳을 지나므로, 배관 없는 새 커서 명령은 개수로 드러난다.
     */
    @Test
    fun theOnlyMoveCursorCarriesResumesEditing() {
        assertWithMessage("입력 폴더의 EditorCommand.MoveCursor( 생성 수")
            .that(MOVE_CURSOR_REGEX.findAll(inputSource).count()).isEqualTo(1)
        assertWithMessage("입력 폴더의 val resumesEditing = !callbacks.imeSessionActive() 수")
            .that(RESUMES_EDITING_WIRING_REGEX.findAll(inputSource).count()).isEqualTo(1)
        assertWithMessage("MoveCursor 생성에 resumesEditing = resumesEditing 이 실리지 않았다")
            .that(inputSource).containsMatch(MOVE_CURSOR_RESUMES_EDITING_REGEX)
    }

    /** ④ (h) 동형 자기대조 — 위 판정식들이 실제로 매치 능력을 보유함을 리터럴로 직접 확인한다. */
    @Test
    fun wiringRegexesMatchPositiveLiteralsAndRejectNegativeOnes() {
        val providerRegex = Regex(IME_SESSION_ACTIVE_PROVIDER_WIRING_REGEX)
        assertThat(providerRegex.containsMatchIn("imeSessionActiveProvider = { currentImeSessionActive },"))
            .isTrue()
        assertThat(providerRegex.containsMatchIn("imeSessionActiveProvider = { true },")).isFalse()

        assertThat(RESUMES_EDITING_WIRING_REGEX.containsMatchIn("val resumesEditing = !callbacks.imeSessionActive()"))
            .isTrue()
        assertThat(RESUMES_EDITING_WIRING_REGEX.containsMatchIn("val resumesEditing = false")).isFalse()

        assertThat(HANDLER_PROVIDER_WIRING_REGEX.containsMatchIn("imeSessionActive = imeSessionActiveProvider,")).isTrue()
        assertThat(HANDLER_PROVIDER_WIRING_REGEX.containsMatchIn("imeSessionActive = { true },")).isFalse()

        val moveCursorRegex = Regex(MOVE_CURSOR_RESUMES_EDITING_REGEX)
        assertThat(
            moveCursorRegex.containsMatchIn(
                "EditorCommand.MoveCursor(\n" +
                    "    target = CursorTarget.Coordinate(pageId = hit.pageId, pointPageLocal = hit.point),\n" +
                    "    resumesEditing = resumesEditing\n" +
                    ")"
            )
        ).isTrue()
        assertThat(
            moveCursorRegex.containsMatchIn(
                "EditorCommand.MoveCursor(\n" +
                    "    target = CursorTarget.Coordinate(pageId = hit.pageId, pointPageLocal = hit.point)\n" +
                    ")"
            )
        ).isFalse()
    }

    /** [anchor] 문자열의 첫 출현부터 괄호 깊이 계수로 블록을 잘라낸다. */
    private fun extractBalancedBlock(source: String, sourceLabel: String, anchor: String, openLength: Int): String {
        val start = source.indexOf(anchor)
        assertWithMessage("$sourceLabel 소스에서 $anchor 호출을 찾지 못했다").that(start).isAtLeast(0)
        var depth = 0
        var index = start + openLength
        var blockEnd = -1
        while (index < source.length) {
            when (source[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) blockEnd = index
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage(
            "$sourceLabel 소스에서 괄호 깊이가 0 으로 돌아오는 지점을 찾지 못했다(불균형 또는" +
                " 파일 끝까지 닫히지 않음) — start=$start"
        ).that(blockEnd).isAtLeast(0)
        return source.substring(start, blockEnd + 1)
    }

    private companion object {
        private const val EDITOR_CANVAS_SOURCE_PATH =
            "src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt"
        private const val INPUT_SOURCE_DIRECTORY = "src/main/java/com/starpiece/typen/presentation/compose/screens/input"

        /** ① EditorCanvas → EditorInputLayer 하향 결선. */
        private const val IME_SESSION_ACTIVE_PROVIDER_WIRING_REGEX =
            """imeSessionActiveProvider\s*=\s*\{\s*currentImeSessionActive\s*\}"""

        /** ② 입력 레이어 → 텍스트 처리기 콜백 묶음. */
        private val HANDLER_PROVIDER_WIRING_REGEX = Regex("""\bimeSessionActive\s*=\s*imeSessionActiveProvider\b""")

        /** ③ 커서 명령의 생성과 그 재개 여부. */
        private val MOVE_CURSOR_REGEX = Regex("""\bEditorCommand\.MoveCursor\(""")
        private val RESUMES_EDITING_WIRING_REGEX = Regex("""\bval\s+resumesEditing\s*=\s*!callbacks\.imeSessionActive\(\)""")
        private const val MOVE_CURSOR_RESUMES_EDITING_REGEX =
            """EditorCommand\.MoveCursor\([\s\S]{0,200}?resumesEditing\s*=\s*resumesEditing"""
    }
}
