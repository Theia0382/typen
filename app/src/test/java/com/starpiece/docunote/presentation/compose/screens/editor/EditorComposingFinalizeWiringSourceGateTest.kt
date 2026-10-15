package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `EditorScreen` 의 composition 이탈 시 composing Undo group 종결 **결선 좌표** 소스 드리프트
 * 게이트 — [EditorComposingFinalizeOnDisposeTest] 가 봉인하는 seam 자체가 실제로 `EditorScreen`
 * 에서 호출되는지를 자동 증거로 닫는다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `ComposingFinalizeOnDisposeEffect` 는 자기 트리에 직접 host 하는 행위 하네스
 * ([EditorComposingFinalizeOnDisposeTest])가 값·동작을 봉인하지만, 그 하네스는 seam 함수를
 * 직접 부르므로 `EditorScreen` 본문 안에서 실제로 그 seam 을 호출하는지 — 그리고 어떤
 * `ImeInputCoordinator` 인스턴스를 넘기는지 — 는 어느 오라클도 덮지 않는다. 호출부가 삭제되거나
 * `ComposingFinalizeOnDisposeEffect(imeCoordinator)` 가 다른 인스턴스·리터럴로 치환돼도 자동
 * 테스트는 전건 GREEN 이다. 실 `EditorScreen` 기동은 device instrumented 영역이라 DevContainer
 * 에서 실행할 수 없으므로, 그 공백을 소스 텍스트의 구조적 정규식으로 메운다(선례
 * `EditorFocusWiringSourceGateTest` — 같은 파일을 같은 방식으로 스캔한다).
 *
 * # 오라클 성격
 *
 * "결선이 SSoT 심볼을 인자로 넘기는가" 만 재고 값·동작은 재지 않는다(그건
 * [EditorComposingFinalizeOnDisposeTest] 소관). denylist 가 아니라 **구조적 형태 매칭**이므로,
 * 결선을 리터럴·상수·별도 사본으로 바꾸는 변경은 표현을 어떻게 고르든 매칭 실패로 드러난다.
 * 파일 전역 스캔은 주석 처리되거나 죽은 분기 안으로 옮겨진 호출부까지 통과시키므로, 호출 위치를
 * 함수 본문 최상위 들여쓰기(공백 4칸)로 좁혀 앵커한다. 호출은 두 홉이다 — IME 결선 효과 열
 * ([ImeSessionEffects], `EditorImeSession.kt`)이 seam 을 부르고, `EditorScreen` 이 그 효과 열에 자기 조정자를 넘긴다.
 */
class EditorComposingFinalizeWiringSourceGateTest {

    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val imeSessionSource: String by lazy { File(IME_SESSION_SOURCE_PATH).readText() }

    /** composition 이탈 종결 seam 이 IME 결선 효과 열에서 imeCoordinator 를 인자로 호출되고, 화면이 자기 조정자를 넘긴다. */
    @Test
    fun composingFinalizeOnDisposeEffectIsWiredToTheImeCoordinator() {
        assertWithMessage(
            "EditorImeSession 소스에서 ComposingFinalizeOnDisposeEffect(imeCoordinator) 실 호출부(함수" +
                " 본문 최상위 들여쓰기 공백 4칸)를 찾지 못했다 — composition 이탈 시 composing Undo group" +
                " 종결 결선이 제거됐거나, 호출부가 주석 처리되거나, 효과 열 본문 최상위 밖으로" +
                " 이동했다. 이는 결선 드리프트 신호이지 오탐이 아니다"
        )
            .that(imeSessionSource)
            .containsMatch("""(?m)^ {4}ComposingFinalizeOnDisposeEffect\(\s*imeCoordinator\s*\)""")

        assertWithMessage(
            "EditorScreen 소스의 ImeSessionEffects( 호출에서 imeCoordinator = imeCoordinator 결선(본문 들여쓰기" +
                " 공백 8칸)을 찾지 못했다 — 화면이 자기 조합 버퍼 조정자를 효과 열에 넘기지 않는다"
        )
            .that(editorScreenSource)
            .containsMatch("""ImeSessionEffects\([\s\S]{0,400}?\n {8}imeCoordinator\s*=\s*imeCoordinator,""")
    }

    /** coordinator 생성 시 notifyComposing 인자가 여전히 VM 메서드 참조에 결선돼 있다(기존 결선 pin). */
    @Test
    fun imeCoordinatorConstructionWiresNotifyComposingToTheViewModelMethod() {
        // 창 폭 1200 — D2=B 의 observeModel 관측 공급자 조립(§2.5)이 생성 블록에 인라인되며
        // 400자 창을 넘겼다(R7). 창을 넓혀도 이 테스트가 재는 대상은 notifyComposing 결선
        // 문자열이므로 pin 강도는 낮아지지 않는다 — 생산 코드의 줄 수를 게이트에 맞추지 않는다.
        val block = Regex("""ImeInputCoordinator\(([\s\S]{0,1200}?)\n {8}\)""")
            .find(editorScreenSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "EditorScreen 소스에서 ImeInputCoordinator( 생성 블록을 찾지 못했다 — coordinator" +
                " 생성 결선이 제거됐거나 형태(닫는 괄호 들여쓰기 8칸)가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "ImeInputCoordinator 의 notifyComposing 인자가" +
                " editorViewModel::notifyComposingStateChanged 에 결선돼 있지 않다 — composition" +
                " 이탈 종결 seam 이 통지하는 대상이 production VM 경로를 벗어나면" +
                " EditorComposingFinalizeOnDisposeTest 는 자기 결선을 검증하므로 이 드리프트를" +
                " 잡지 못한다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""notifyComposing\s*=\s*editorViewModel::notifyComposingStateChanged""")
    }

    private companion object {
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt"
        private const val IME_SESSION_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt"
    }
}
