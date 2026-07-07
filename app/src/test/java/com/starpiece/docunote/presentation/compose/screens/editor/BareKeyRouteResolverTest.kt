package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.input.key.Key
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.editor.BareKeyRoute
import com.starpiece.docunote.presentation.compose.editor.resolveBareKeyRoute
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * bare-key(Ctrl 미눌림) 라우팅 판정 SSoT 단위 테스트 — 하드웨어 키보드 한글 IME 우회 회귀 게이트.
 *
 * EditorScreen 의 조상 Box `onPreviewKeyEvent` when-block 이 실제로 호출하는 순수 판정 함수
 * [resolveBareKeyRoute] 를 **직접** 호출한다 (forward replica 가 아니라 production 이 소비하는
 * 단일 판정 함수). 판정 결과 [BareKeyRoute] 는 라우팅 **결정(consume 여부)** 과 **command 매핑**
 * (예: Backspace→[EditorCommand.DeleteBackward]) 을 함께 실어 반환하며, production when-block 은
 * 재사상 없이 이 값을 그대로 dispatch / consume 한다. 따라서 본 단위 테스트가 결정+매핑을
 * production 에 직접 바인딩하여 문자 위임 회귀 및 편집키 매핑 회귀(예: Backspace→DeleteForward
 * 오배선)를 함께 포착한다.
 *
 * `utf16CodePoint` 는 리터럴로 주입하여 Robolectric KeyCharacterMap shadow 의 codePoint=0 반환에
 * 의존하지 않는다 (R4 완화). `Key.*` 상수는 내부적으로 `android.view.KeyEvent` keycode 를
 * 참조하므로 Robolectric 으로 실행한다.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **BK-1** | ASCII printable 문자 키 6종 (codePoint 무관, key 기반) | [BareKeyRoute.DelegateToIme] (consume=false, IME 위임) |
 * | **BK-2** | Backspace | [BareKeyRoute.Handle] ([EditorCommand.DeleteBackward]) |
 * | **BK-3** | Delete | [BareKeyRoute.Handle] ([EditorCommand.DeleteForward]) |
 * | **BK-4** | Enter / NumPadEnter | [BareKeyRoute.Handle] ([EditorCommand.InsertParagraphBreak]) |
 * | **BK-5** | 방향키 4종 | [BareKeyRoute.Handle] ([EditorCommand.MoveCursor] + 방향/granularity 매핑) |
 * | **BK-6** | Modifier 단독 (utf16CodePoint=0) | [BareKeyRoute.DelegateToIme] |
 * | **BK-7** | pre-composed 한글 codePoint (0x80+, 예 '가'=0xAC00) | [BareKeyRoute.DelegateToIme] |
 *
 * # pre-fix RED 프로토콜 (관측된 RED 확보)
 *
 * 회귀(하드웨어 한글이 조상 Box 에서 raw ASCII 로 소비)의 pre-fix RED 는 else 분기가 ASCII
 * printable codePoint 를 [BareKeyRoute.Handle] 로 소비하던 버그 형상에서 관측된다. 판정 SSoT
 * 추출본의 else 를 버그 형상(`utf16CodePoint in 0x20..0x7E -> Handle`)으로 일시 되돌려 [BK-1] 을
 * 실행하면 "DelegateToIme 기대 vs Handle 관측" RED 가 나온다 (Worklog 에 관측 기록). fix
 * (else → 항상 DelegateToIme) 적용 후 GREEN. [BK-7] 은 버그 형상에서도 (>0x7E) 위임되어 GREEN 이
 * 유지되므로, RED 는 정확히 ASCII 경로에서만 발현되어 한글 조합 회귀와 동형이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class BareKeyRouteResolverTest : BaseTest() {

    /**
     * BK-1: ASCII printable 문자 키가 IME 로 위임됨을 봉인한다.
     *
     * GREEN(fixed) 상태에서 production [resolveBareKeyRoute] 는 `key` 만으로 판정하고 codePoint 로
     * 분기하지 않으므로(라우팅 codePoint 무관), 본 케이스가 실제로 봉인하는 것은 6개 서로 다른
     * 문자 키(Spacebar/Zero/A/Z/One/Grave)가 모두 else → [BareKeyRoute.DelegateToIme] 로 위임된다는
     * 사실이다. 주입하는 codePoint 스프레드(0x20~0x7E)는 GREEN 판정에는 inert 하며, 그 falsifiable
     * 가치는 pre-fix RED 재구성(else → `codePoint in 0x20..0x7E` → Handle)에서 RED 가 ASCII 경로에만
     * 국한됨을 드러내는 데 있다 (한글 조합 회귀와 동형, BK-7 대비).
     */
    @Test
    fun BK1_asciiPrintable_delegatesToIme() {
        // 대표 codePoint — space(0x20), '0'(0x30), 'A'(0x41), 'z'(0x7A), '!'(0x21), '~'(0x7E).
        val asciiCases = listOf(
            Key.Spacebar to 0x20,
            Key.Zero to 0x30,
            Key.A to 0x41,
            Key.Z to 0x7A,
            Key.One to 0x21,
            Key.Grave to 0x7E,
        )
        for ((key, codePoint) in asciiCases) {
            assertThat(resolveBareKeyRoute(key, codePoint))
                .isEqualTo(BareKeyRoute.DelegateToIme)
        }
    }

    /** BK-2: Backspace → Handle(DeleteBackward) (편집키 매핑 SSoT — 오배선 auto-net). */
    @Test
    fun BK2_backspace_handleDeleteBackward() {
        assertThat(resolveBareKeyRoute(Key.Backspace, utf16CodePoint = 0))
            .isEqualTo(BareKeyRoute.Handle(EditorCommand.DeleteBackward))
    }

    /** BK-3: Delete → Handle(DeleteForward). */
    @Test
    fun BK3_delete_handleDeleteForward() {
        assertThat(resolveBareKeyRoute(Key.Delete, utf16CodePoint = 0))
            .isEqualTo(BareKeyRoute.Handle(EditorCommand.DeleteForward))
    }

    /** BK-4: Enter / NumPadEnter → Handle(InsertParagraphBreak). */
    @Test
    fun BK4_enter_handleInsertParagraphBreak() {
        assertThat(resolveBareKeyRoute(Key.Enter, utf16CodePoint = 0))
            .isEqualTo(BareKeyRoute.Handle(EditorCommand.InsertParagraphBreak))
        assertThat(resolveBareKeyRoute(Key.NumPadEnter, utf16CodePoint = 0))
            .isEqualTo(BareKeyRoute.Handle(EditorCommand.InsertParagraphBreak))
    }

    /** BK-5: 방향키 4종 → Handle(MoveCursor) + 방향/granularity 매핑 (좌우=Character, 상하=Line). */
    @Test
    fun BK5_directionKeys_handleMoveCursor() {
        assertThat(resolveBareKeyRoute(Key.DirectionLeft, utf16CodePoint = 0))
            .isEqualTo(
                BareKeyRoute.Handle(
                    EditorCommand.MoveCursor(
                        CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)
                    )
                )
            )
        assertThat(resolveBareKeyRoute(Key.DirectionRight, utf16CodePoint = 0))
            .isEqualTo(
                BareKeyRoute.Handle(
                    EditorCommand.MoveCursor(
                        CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
                    )
                )
            )
        assertThat(resolveBareKeyRoute(Key.DirectionUp, utf16CodePoint = 0))
            .isEqualTo(
                BareKeyRoute.Handle(
                    EditorCommand.MoveCursor(
                        CursorTarget.Direction(MoveDirection.Up, MoveGranularity.Line)
                    )
                )
            )
        assertThat(resolveBareKeyRoute(Key.DirectionDown, utf16CodePoint = 0))
            .isEqualTo(
                BareKeyRoute.Handle(
                    EditorCommand.MoveCursor(
                        CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line)
                    )
                )
            )
    }

    /** BK-6: Modifier 단독(utf16CodePoint=0, 문자 아님) → DelegateToIme (편집키 아님, 위임). */
    @Test
    fun BK6_modifierAlone_delegatesToIme() {
        assertThat(resolveBareKeyRoute(Key.ShiftLeft, utf16CodePoint = 0))
            .isEqualTo(BareKeyRoute.DelegateToIme)
        assertThat(resolveBareKeyRoute(Key.AltLeft, utf16CodePoint = 0))
            .isEqualTo(BareKeyRoute.DelegateToIme)
    }

    /**
     * BK-7: pre-composed 한글 codePoint (0x80+, 예 '가'=0xAC00) 문자 키 → DelegateToIme.
     *
     * 라우팅이 codePoint 값에 의존하지 않고 항상 위임함을 봉인한다 — ASCII 이든 한글이든 문자 키는
     * IME onValueChange path 로 흡수된다. 버그 형상(ASCII 만 Handle)에서도 이 케이스는 위임되므로,
     * BK-1 과 대비되어 RED 가 ASCII 경로에 국한됨을 falsifiable 하게 드러낸다.
     */
    @Test
    fun BK7_hangulCodePoint_delegatesToIme() {
        assertThat(resolveBareKeyRoute(Key.A, utf16CodePoint = 0xAC00))
            .isEqualTo(BareKeyRoute.DelegateToIme)
    }
}
