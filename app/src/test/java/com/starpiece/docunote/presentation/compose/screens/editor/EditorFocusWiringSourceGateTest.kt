package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `EditorScreen` 의 **결선 좌표** 소스 드리프트 게이트 — 판정 SSoT 와 그 소비 지점을 잇는
 * 마지막 이음매를 자동 증거로 닫는다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * D1(조건부 재획득)·D2(focus-aware 키 pass-through)의 판정은 production 순수 함수
 * (`shouldReclaimImeFocus` / `isEditableFieldFocused` / `handleEditorPreviewKey`)가 소유하고,
 * 그 계약은 단위 오라클(`EditableFocusClaimTest` / `HandleEditorPreviewKeyTest`)과 실노드
 * 하네스(`EditorImeFocusOwnershipTest` C-1~C-9, `MarginFocusClaimIntegrationTest` C-5/C-5b)가
 * 봉인한다. 그러나 그 하네스들은 함수·컴포저블을 **자기 트리에 직접 결선**하므로,
 * `EditorScreen` 안에서 실제 인자를 무엇으로 넘기는가는 어느 오라클도 덮지 않는다 —
 * `editableFieldFocused = isEditableFieldFocused(...)` 가 리터럴 `false` 로 퇴화하거나
 * `ImeFocusReclaimEffect` 의 `editableFocusClaims` 가 상수 `0` 으로 바뀌어도 자동 테스트는
 * 전건 GREEN 이다. 실 `EditorScreen` 기동은 device instrumented 영역이라 DevContainer 에서
 * 실행할 수 없으므로, 그 공백을 소스 텍스트의 구조적 정규식으로 메운다.
 *
 * # 오라클 성격
 *
 * "결선이 SSoT 심볼을 인자로 넘기는가" 만 재고 값·동작은 재지 않는다(그건 위 오라클 소관).
 * denylist 가 아니라 **구조적 형태 매칭**이므로, 결선을 리터럴·상수·별도 사본으로 바꾸는
 * 변경은 표현을 어떻게 고르든 매칭 실패로 드러난다.
 */
class EditorFocusWiringSourceGateTest {

    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val imeSessionSource: String by lazy { File(IME_SESSION_SOURCE_PATH).readText() }

    /**
     * claim 카운터가 조건부 재획득 결선의 인자로 실제 전달된다 — 두 홉이다: 화면이 IME 결선 효과 열([ImeSessionEffects])에
     * claim SSoT 값과 focus 상태를 넘기고, 효과 열이 그 인자를 재획득 결선에 그대로 넘긴다.
     */
    @Test
    fun imeFocusReclaimEffectIsWiredToTheClaimCounter() {
        val reclaimBlock = Regex("""ImeFocusReclaimEffect\(([\s\S]{0,400}?)\n {4}\)""")
            .find(imeSessionSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "EditorImeSession 소스에서 ImeFocusReclaimEffect( 호출 블록을 찾지 못했다 — 재획득 결선이" +
                " 제거됐거나 형태가 이탈했다"
        ).that(reclaimBlock).isNotNull()
        assertWithMessage(
            "ImeFocusReclaimEffect 의 editableFocusClaims · imeHasFocus 인자가 효과 열 인자에 결선돼 있지 않다 —" +
                " 실제 블록=$reclaimBlock"
        )
            .that(reclaimBlock)
            .containsMatch("""editableFocusClaims\s*=\s*editableFocusClaims,[\s\S]{0,40}?imeHasFocus\s*=\s*imeHasFocus|imeHasFocus\s*=\s*imeHasFocus,[\s\S]{0,60}?editableFocusClaims\s*=\s*editableFocusClaims""")

        val effectsBlock = Regex("""ImeSessionEffects\(([\s\S]{0,800}?)\n {4}\)""")
            .find(editorScreenSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "EditorScreen 소스에서 ImeSessionEffects( 호출 블록을 찾지 못했다 — IME 결선 효과 열이 제거됐거나 형태가 이탈했다"
        ).that(effectsBlock).isNotNull()

        assertWithMessage(
            "ImeSessionEffects 의 editableFocusClaims 인자가 claim SSoT" +
                "(EditableFocusClaimState.claims)에 결선돼 있지 않다 — 상수/리터럴로 퇴화하면 D1" +
                " 조건화가 무력화되지만 하네스는 자기 트리에 직접 결선하므로 GREEN 을 유지한다 —" +
                " 실제 블록=$effectsBlock"
        )
            .that(effectsBlock)
            .containsMatch("""editableFocusClaims\s*=\s*editableFocusClaimState\.claims""")

        assertWithMessage(
            "ImeSessionEffects 의 imeHasFocus 인자가 imeHasFocus state 에 결선돼 있지 않다" +
                " — 실제 블록=$effectsBlock"
        )
            .that(effectsBlock)
            .containsMatch("""imeHasFocus\s*=\s*imeHasFocus""")
    }

    /** 조상 preview 키 결선(focus-aware 키 pass-through)이 판정 SSoT 호출을 인자로 넘긴다. */
    @Test
    fun previewKeyWiringComputesEditableFieldFocusedFromTheSsotPredicate() {
        // 길이 상한은 "인자 목록보다 넉넉히" 만 만족하면 된다 — 닫는 괄호 들여쓰기 앵커
        //   (`\n {16}\)`)가 블록 끝을 정확히 잡으므로, 상한을 인자 수에 맞춰 조이면 인자가 하나
        //   늘 때마다 매칭 실패("결선 제거") 오탐이 난다. 실제 회귀가 아닌 오진단 비용이 크다.
        val block = Regex("""handleEditorPreviewKey\(([\s\S]{0,4000}?)\n {16}\)""")
            .find(editorScreenSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "EditorScreen 소스에서 handleEditorPreviewKey( 호출 블록을 찾지 못했다 — 조상" +
                " onPreviewKeyEvent 결선이 제거됐거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "handleEditorPreviewKey 의 editableFieldFocused 인자가 판정 SSoT" +
                " isEditableFieldFocused(...) 호출이 아니다 — 리터럴 false 로 퇴화해도" +
                " HandleEditorPreviewKeyTest·C-8/C-9 는 함수를 직접 결선하므로 GREEN 을 유지한다" +
                " — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""editableFieldFocused\s*=\s*isEditableFieldFocused\(""")

        assertWithMessage(
            "isEditableFieldFocused 호출이 claim SSoT 와 imeHasFocus 를 원천으로 받지 않는다" +
                " — 실제 블록=$block"
        )
            .that(block)
            .containsMatch(
                """isEditableFieldFocused\(\s*editableFocusClaimState\.claims\s*,\s*imeHasFocus\s*,?\s*\)"""
            )
    }

    /**
     * 4홉 claim 배관의 최상단(ToolbarPanel 호출부)이 claim SSoT 의 write 경로에 결선된다.
     *
     * 단정 대상은 **`ToolbarPanel(` 호출 블록**으로 좁힌다(위 두 케이스와 동형). 파일 전역을
     * 훑으면 같은 문자열이 주석·KDoc·죽은 호출부 어디에 있어도 통과하므로, 실 호출부의 인자가
     * no-op 람다로 퇴화해도 GREEN 을 유지하는 공허 경로가 남는다.
     */
    @Test
    fun toolbarPanelCallSiteIsWiredToTheClaimStateWritePath() {
        val block = Regex("""ToolbarPanel\(([\s\S]{0,30000}?)\n {12}\)""")
            .find(editorScreenSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "EditorScreen 소스에서 ToolbarPanel( 호출 블록을 찾지 못했다 — 툴바 결선이 제거됐거나" +
                " 호출부 형태(들여쓰기 12칸)가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "EditorScreen 의 ToolbarPanel 호출부에서 onFocusClaimChanged 가 claim SSoT 의 write" +
                " 경로(EditableFocusClaimState.onClaimChanged)에 결선돼 있지 않다 — 4홉 배관의" +
                " 최상단이 no-op 람다로 퇴화하면 mm 필드가 claim 을 올려도 재획득이 억제되지" +
                " 않는다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch(
                """onFocusClaimChanged\s*=\s*editableFocusClaimState::onClaimChanged"""
            )
    }

    private companion object {
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt"
        private const val IME_SESSION_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt"
    }
}
