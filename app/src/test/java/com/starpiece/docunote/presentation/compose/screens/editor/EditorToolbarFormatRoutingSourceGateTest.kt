package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 툴바 텍스트 서식 변경의 **단일 라우팅 결선** 소스 게이트 — 서식 명령(`EditorCommand.ApplyTextFormat`)을
 * 만드는 곳이 `applyToolbarTextFormat` 한 곳뿐이고, 툴바 서식 콜백 세 개(서식 토글 · 글자 크기 · 글자 색)가
 * 모두 그 함수를 부르는지를 잰다 — 콜백은 `EditorScreen` 이 툴바에 명령 허브(`EditorCommandHub`) 메서드로 넘기고, 허브
 * 메서드가 라우팅 함수를 부른다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 툴바 서식 변경이 어느 명령으로 문서에 닿는지(선택 범위 · 대기 서식 · 조합 구간)는
 * `applyToolbarTextFormat` 가 정한다. 행위 가드는 그 함수를 직접 부르므로, 툴바 콜백이 그 함수를
 * 우회해 `ApplyTextFormat` 을 직접 dispatch 하면 행위 가드는 전건 GREEN 인 채 실제 툴바만 라우팅을
 * 잃는다. 실 `EditorScreen` 기동은 instrumented 영역이라, 그 공백을 소스 텍스트의 구조적 정규식으로
 * 메운다(선례 `EditorComposingFinalizeWiringSourceGateTest`).
 *
 * # 오라클 성격
 *
 * 국소 블록이 아니라 **main 소스 전체**를 스캔한다 — 이후 다른 서식 생산자가 라우팅을 우회해도
 * 잡힌다. 스캔 대상이 비거나 경로가 틀려 공허하게 통과하지 않도록 스캔한 파일 수의 하한을 함께
 * 단언한다. 생성 형태는 한정 이름(`EditorCommand.ApplyTextFormat(`) · 중첩 import 뒤 단독 이름
 * (`ApplyTextFormat(`) · 패키지 전체 한정 이름을 한 정규식 묶음으로 잡는다 — 단어 경계 뒤의
 * `ApplyTextFormat(` 이면 앞이 `.` 이든 공백이든 걸린다. 선언(`data class ApplyTextFormat(`)은 앞의
 * `class ` 로, KDoc 링크(`[EditorCommand.ApplyTextFormat]`)는 뒤에 `(` 가 없어서, 이름이 더 긴
 * 식별자(`ApplyTextFormatToPrecedingText(`)는 단어 경계 · `(` 위치가 맞지 않아서, 소문자로 시작하는
 * 실행부 이름(`applyTextFormat(`)은 대소문자가 달라서 걸리지 않는다.
 *
 * 문단 서식 콜백 두 개(정렬 · 줄 간격)는 라우팅 함수를 거치지 않고 허브가 문단 서식 명령을 직접 보낸다 — 허브가
 * 보내는 명령은 `EditorCommandHubTest` 가 재고, 이 게이트는 `EditorScreen` 이 두 콜백을 허브의 같은 이름 메서드로
 * 넘기는지만 잰다(결선이 빠지면 툴바 버튼 · 칸이 문서에 닿지 않아도 모든 행위 가드가 통과한다).
 */
class EditorToolbarFormatRoutingSourceGateTest {

    private val mainSources: List<File> by lazy {
        File(MAIN_SOURCE_ROOT).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    /** main 소스에서 서식 명령 생성은 라우팅 파일 한 곳뿐이다. */
    @Test
    fun applyTextFormatIsConstructedOnlyInTheToolbarRouting() {
        assertWithMessage(
            "main 소스 스캔 파일 수가 하한($MIN_SCANNED_FILES)보다 적다 — 스캔 경로가 틀렸거나 비어" +
                " 게이트가 공허하게 통과할 수 있다. 실제=${mainSources.size}"
        ).that(mainSources.size).isAtLeast(MIN_SCANNED_FILES)

        val producers = mainSources
            .filter { APPLY_TEXT_FORMAT_CONSTRUCTION.containsMatchIn(it.readText()) }
            .map { it.name }
        assertWithMessage(
            "ApplyTextFormat( 을 만드는 main 소스는 ToolbarTextFormatRouting.kt 하나여야" +
                " 한다 — 다른 곳이 서식 명령을 직접 만들면 툴바 서식 라우팅(조합 구간 · 대기 서식 갈래)을" +
                " 우회한다. 실제 생산자=$producers"
        ).that(producers).containsExactly(ROUTING_FILE_NAME)
    }

    /** 툴바 서식 콜백 세 개가 명령 허브 메서드로 결선되고, 허브가 그 세 메서드에서 라우팅 함수를 부른다. */
    @Test
    fun editorScreenToolbarFormatCallbacksUseTheRouting() {
        val editorScreen = mainSources.single { it.name == EDITOR_SCREEN_FILE_NAME }.readText()
        for (callback in listOf("onFormatToggled", "onFontSizeChanged", "onColorSelected")) {
            assertWithMessage(
                "EditorScreen 이 툴바의 $callback 을 명령 허브의 같은 이름 메서드로 넘기지 않는다 — 툴바 서식 콜백" +
                    " 결선이 바뀌었다"
            ).that(editorScreen).containsMatch("""(?m)^ +\Q$callback = commandHub::$callback,\E$""")
        }
        val hub = mainSources.single { it.name == COMMAND_HUB_FILE_NAME }.readText()
        val calls = ROUTING_CALL.findAll(hub).count()
        assertWithMessage(
            "EditorCommandHub 에서 applyToolbarTextFormat( 호출이 3건(서식 토글 · 글자 크기 · 글자 색)이" +
                " 아니다 — 툴바 서식 콜백 결선이 바뀌었다. 실제=$calls"
        ).that(calls).isEqualTo(3)
    }

    /** 문단 서식 콜백 두 개가 명령 허브의 같은 이름 메서드로 결선된다. */
    @Test
    fun editorScreenParagraphFormatCallbacksUseTheHub() {
        val editorScreen = mainSources.single { it.name == EDITOR_SCREEN_FILE_NAME }.readText()
        for (callback in listOf("onAlignmentChanged", "onLineSpacingChanged")) {
            assertWithMessage(
                "EditorScreen 이 툴바의 $callback 을 명령 허브의 같은 이름 메서드로 넘기지 않는다 — 문단 서식 콜백" +
                    " 결선이 바뀌었다"
            ).that(editorScreen).containsMatch("""(?m)^ +\Q$callback = commandHub::$callback,\E$""")
        }
    }

    private companion object {
        private const val MAIN_SOURCE_ROOT = "src/main/java"
        private const val MIN_SCANNED_FILES = 300
        private const val ROUTING_FILE_NAME = "ToolbarTextFormatRouting.kt"
        private const val EDITOR_SCREEN_FILE_NAME = "EditorScreen.kt"
        private const val COMMAND_HUB_FILE_NAME = "EditorCommandHub.kt"
        private val APPLY_TEXT_FORMAT_CONSTRUCTION = Regex("""(?<!class )\bApplyTextFormat\(""")
        private val ROUTING_CALL = Regex("""\bapplyToolbarTextFormat\(""")
    }
}
