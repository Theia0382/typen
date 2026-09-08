package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `EditorScreenHost` 의 앱 전환(`ON_PAUSE`) 텍스트 selection 소거 **결선 좌표** 소스
 * 드리프트 게이트 — [TextSelectionPauseCollapseEffectTest] 가 봉인하는 컴포저블 자체가
 * 실제로 `EditorScreenHost` 에서 호출되는지를 자동 증거로 닫는다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * [TextSelectionPauseCollapseEffect] 는 자기 트리에 직접 host 하는 행위 하네스
 * ([TextSelectionPauseCollapseEffectTest])가 값·동작을 봉인하지만, 그 하네스는 컴포저블을
 * 직접 부르므로 `EditorScreenHost` 본문 안에서 실제로 그 컴포저블을 호출하는지는 어느
 * 오라클도 덮지 않는다. 호출부가 삭제되거나 다른 `EditorViewModel` 리터럴로 치환돼도 자동
 * 테스트는 전건 GREEN 이다. 실 `EditorScreenHost` 기동은 device instrumented 영역이라
 * DevContainer 에서 실행할 수 없으므로, 그 공백을 소스 텍스트의 구조적 정규식으로 메운다
 * (선례 `EditorComposingFinalizeWiringSourceGateTest` — 같은 방식으로 스캔한다).
 *
 * # 오라클 성격
 *
 * "결선이 SSoT 심볼(`editorViewModel`)을 인자로 넘기는가" 만 재고 값·동작은 재지 않는다
 * (그건 [TextSelectionPauseCollapseEffectTest] 소관). denylist 가 아니라 **구조적 형태
 * 매칭**이므로, 결선을 리터럴·상수·별도 사본으로 바꾸는 변경은 표현을 어떻게 고르든 매칭
 * 실패로 드러난다. 파일 전역 스캔은 주석 처리되거나 죽은 분기 안으로 옮겨진 호출부까지
 * 통과시키므로, 호출 위치를 `EditorScreenHost.kt` 의 `EditorContent` 본문 최상위
 * 들여쓰기(공백 4칸)로 좁혀 앵커한다.
 */
class EditorPauseCollapseWiringSourceGateTest {

    private val editorScreenHostSource: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }

    /** `ON_PAUSE` 텍스트 selection 소거 seam 이 EditorScreenHost 본문에서 editorViewModel 을 인자로 호출된다. */
    @Test
    fun textSelectionPauseCollapseEffectIsWiredToTheEditorViewModel() {
        assertWithMessage(
            "EditorScreenHost 소스에서 TextSelectionPauseCollapseEffect(editorViewModel = " +
                "editorViewModel) 실 호출부(EditorContent 본문 최상위 들여쓰기 공백 4칸)를 찾지" +
                " 못했다 — 앱 전환 시 텍스트 selection 소거 결선이 제거됐거나, 호출부가 주석" +
                " 처리되거나, EditorContent 본문 최상위 밖으로 이동했다. 이는 결선 드리프트" +
                " 신호이지 오탐이 아니다"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """(?m)^ {4}TextSelectionPauseCollapseEffect\(\s*editorViewModel\s*=\s*editorViewModel\s*\)"""
            )
    }

    private companion object {
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"
    }
}
