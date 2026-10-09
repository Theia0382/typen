package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 재개 tap 의 서식 의도 보존 배관(참고: editor Spec §4.3.3.3) **결선 좌표** 소스 드리프트 게이트 —
 * `EditorCanvas` 가 `EditorInputLayer` 에 세션 축 provider 를 실제로 넘기고,
 * `EditorInputLayer` 가 그 provider 의 부정을 `MoveCursor.resumesEditing` 에 실제로 싣는지를
 * pin 한다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `resumesEditing` 값에 따른 pendingFormat 해제/보존 처분은 hosted 가드([ImeSessionColorSurfaceGuardTest]
 * T46)가 값으로 봉인하지만, `EditorCanvas` → `EditorInputLayer` → `dispatchTapAtContentPixel` 3단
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
    private val editorInputLayerSource: String by lazy { File(EDITOR_INPUT_LAYER_SOURCE_PATH).readText() }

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

    /**
     * ② `EditorInputLayer.kt` 에 `resumesEditing = !imeSessionActiveProvider()` 결선이 정확히
     * 3건(`dispatchTapAtContentPixel` 의 `Deselect` · `TextTap` 호출부, 그리고 `TextMultiTap` 의
     * 미발생 낙하 — 지점 기반 단위 선택이 hit null·페이지 사각형 밖으로 불성립하면 단일 tap
     * 처분으로 낙하하는 같은 함수 호출부, editor Spec §24.10) 존재한다.
     */
    @Test
    fun resumesEditingWiringAppearsExactlyThreeTimes() {
        val matches = RESUMES_EDITING_WIRING_REGEX.findAll(editorInputLayerSource).count()

        assertWithMessage(
            "EditorInputLayer 소스에서 resumesEditing = !imeSessionActiveProvider() 결선이" +
                " 정확히 3건(Deselect · TextTap · TextMultiTap 미발생 낙하 호출부)이어야 하는데 ${matches}건 발견됐다 —" +
                " 세 호출부 중 하나가 누락됐거나 새 호출부가 배관 없이 추가됐다"
        )
            .that(matches)
            .isEqualTo(3)
    }

    /**
     * ③ `dispatchTapAtContentPixel` 함수 본문이 `EditorCommand.MoveCursor(…)` 생성에
     * `resumesEditing = resumesEditing` 파라미터를 실제로 싣는다(파라미터 유실 방지).
     */
    @Test
    fun dispatchTapAtContentPixelBodyThreadsResumesEditingIntoMoveCursor() {
        val body = extractFunctionBodyBlock("fun dispatchTapAtContentPixel")

        assertWithMessage(
            "EditorInputLayer 소스의 dispatchTapAtContentPixel 함수 본문에서" +
                " EditorCommand.MoveCursor(…resumesEditing = resumesEditing 결선을 찾지 못했다 —" +
                " 파라미터가 MoveCursor 생성에 실리지 않고 유실됐다. 실제 본문=$body"
        )
            .that(body)
            .containsMatch(MOVE_CURSOR_RESUMES_EDITING_REGEX)
    }

    /** ④ (h) 동형 자기대조 — 위 판정식들이 실제로 매치 능력을 보유함을 리터럴로 직접 확인한다. */
    @Test
    fun wiringRegexesMatchPositiveLiteralsAndRejectNegativeOnes() {
        val providerRegex = Regex(IME_SESSION_ACTIVE_PROVIDER_WIRING_REGEX)
        assertThat(providerRegex.containsMatchIn("imeSessionActiveProvider = { currentImeSessionActive },"))
            .isTrue()
        assertThat(providerRegex.containsMatchIn("imeSessionActiveProvider = { true },")).isFalse()

        assertThat(RESUMES_EDITING_WIRING_REGEX.containsMatchIn("resumesEditing = !imeSessionActiveProvider()"))
            .isTrue()
        assertThat(RESUMES_EDITING_WIRING_REGEX.containsMatchIn("resumesEditing = false")).isFalse()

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

    /**
     * [declAnchor] 로 찾은 함수 선언의 파라미터 목록(괄호) 뒤 본문(중괄호)을 깊이 계수로
     * 잘라낸다 — [ImeSessionWiringSourceGateTest.extractDeactivateImeSessionBlock] 동형.
     */
    private fun extractFunctionBodyBlock(declAnchor: String): String {
        val declIndex = editorInputLayerSource.indexOf(declAnchor)
        assertWithMessage(
            "EditorInputLayer 소스에서 $declAnchor 선언을 찾지 못했다"
        ).that(declIndex).isAtLeast(0)

        val parenStart = editorInputLayerSource.indexOf('(', declIndex)
        assertWithMessage(
            "EditorInputLayer 소스에서 $declAnchor 의 파라미터 목록 여는 괄호를 찾지 못했다"
        ).that(parenStart).isAtLeast(0)

        var parenDepth = 0
        var parenIndex = parenStart
        var parenEnd = -1
        while (parenIndex < editorInputLayerSource.length) {
            when (editorInputLayerSource[parenIndex]) {
                '(' -> parenDepth++
                ')' -> {
                    parenDepth--
                    if (parenDepth == 0) parenEnd = parenIndex
                }
            }
            if (parenEnd >= 0) break
            parenIndex++
        }
        assertWithMessage(
            "EditorInputLayer 소스에서 $declAnchor 의 파라미터 목록 닫는 괄호를 찾지 못했다"
        ).that(parenEnd).isAtLeast(0)

        val braceStart = editorInputLayerSource.indexOf('{', parenEnd)
        assertWithMessage(
            "EditorInputLayer 소스에서 $declAnchor 의 본문 여는 중괄호를 찾지 못했다"
        ).that(braceStart).isAtLeast(0)

        var braceDepth = 0
        var braceIndex = braceStart
        var braceEnd = -1
        while (braceIndex < editorInputLayerSource.length) {
            when (editorInputLayerSource[braceIndex]) {
                '{' -> braceDepth++
                '}' -> {
                    braceDepth--
                    if (braceDepth == 0) braceEnd = braceIndex
                }
            }
            if (braceEnd >= 0) break
            braceIndex++
        }
        assertWithMessage(
            "EditorInputLayer 소스에서 $declAnchor 의 본문 닫는 중괄호를 찾지 못했다"
        ).that(braceEnd).isAtLeast(0)

        return editorInputLayerSource.substring(braceStart, braceEnd + 1)
    }

    private companion object {
        private const val EDITOR_CANVAS_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt"
        private const val EDITOR_INPUT_LAYER_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt"

        /** ① EditorCanvas → EditorInputLayer 하향 결선. */
        private const val IME_SESSION_ACTIVE_PROVIDER_WIRING_REGEX =
            """imeSessionActiveProvider\s*=\s*\{\s*currentImeSessionActive\s*\}"""

        /** ② EditorInputLayer 안 resumesEditing 배관(정확히 3건). */
        private val RESUMES_EDITING_WIRING_REGEX = Regex("""resumesEditing\s*=\s*!imeSessionActiveProvider\(\)""")

        /** ③ dispatchTapAtContentPixel 본문의 MoveCursor 생성 배관. */
        private const val MOVE_CURSOR_RESUMES_EDITING_REGEX =
            """EditorCommand\.MoveCursor\([\s\S]{0,200}?resumesEditing\s*=\s*resumesEditing"""
    }
}
