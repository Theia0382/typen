package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.input.key.Key
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.presentation.compose.editor.CtrlShortcutAction
import com.starpiece.docunote.presentation.compose.editor.resolveCtrlShortcut
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 키보드 Undo/Redo 단축키 판정 단위 테스트.
 *
 * EditorScreen 의 `onPreviewKeyEvent` Ctrl-guard 가 실제로 호출하는 순수 판정 함수
 * [resolveCtrlShortcut] 와 transform 활성 게이트 [ElementTransformMode.isTransforming] 를 직접
 * 검증한다 (forward replica 가 아니라 production 이 호출하는 단일 판정 함수). `Key.Z`/`Key.Y`
 * 상수는 내부적으로 `android.view.KeyEvent` keycode 를 참조하므로 Robolectric 으로 실행한다.
 *
 * 판정 입력은 `(key, shiftPressed, transformActive, isRepeat)` 이며, Shift/repeat 게이트는
 * Ctrl+Shift+Z 무동작·held key-repeat hold 당 단일 undo 를 순수 함수 SSoT 로 봉인한다.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **CS-1** | Ctrl+Z (transform 비활성) | [CtrlShortcutAction.Undo] |
 * | **CS-2** | Ctrl+Y (transform 비활성) | [CtrlShortcutAction.Redo] |
 * | **CS-3** | Ctrl+Z (transform 활성) | [CtrlShortcutAction.Consume] (무dispatch) |
 * | **CS-4** | Ctrl+Y (transform 활성) | [CtrlShortcutAction.Consume] (무dispatch) |
 * | **CS-5** | 그 외 Ctrl 조합 (Key.A) | [CtrlShortcutAction.Ignore] (IME/system 위임) |
 * | **CS-6** | Ctrl+Z (shiftPressed=false) — Shift 는 이제 판정 입력 | Key.Z→Undo (no-shift 경로) |
 * | **CS-7** | transform-active 게이트 매핑 | MOVING/RESIZING/ROTATING=true, IDLE/SELECTED=false |
 * | **CS-8** | Ctrl+Shift+Z (shiftPressed=true) | [CtrlShortcutAction.Consume] (무동작 소비) |
 * | **CS-9** | held Ctrl+Z (isRepeat=true, transform 비활성) | [CtrlShortcutAction.Consume] |
 * | **CS-10** | 첫 Ctrl+Z (isRepeat=false) | [CtrlShortcutAction.Undo] (첫 누름 미차단) |
 * | **CS-11** | held Ctrl+Y (isRepeat=true) | [CtrlShortcutAction.Consume] |
 * | **CS-12** | Ctrl+편집 조합 (Backspace/Delete/방향키/Enter) | [CtrlShortcutAction.Ignore] (pass-through — 특별 처리 없음) |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CtrlShortcutResolverTest : BaseTest() {

    /** CS-1: Ctrl+Z (transform 비활성) → Undo. */
    @Test
    fun CS1_ctrlZ_inactive_isUndo() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Undo)
    }

    /** CS-2: Ctrl+Y (transform 비활성) → Redo (단일 Redo 바인딩). */
    @Test
    fun CS2_ctrlY_inactive_isRedo() {
        assertThat(
            resolveCtrlShortcut(
                Key.Y, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Redo)
    }

    /** CS-3: Ctrl+Z (transform 활성) → Consume (소비만, dispatch 0). */
    @Test
    fun CS3_ctrlZ_active_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = true, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-4: Ctrl+Y (transform 활성) → Consume (소비만, dispatch 0). */
    @Test
    fun CS4_ctrlY_active_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Y, shiftPressed = false, transformActive = true, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-5: 그 외 Ctrl 조합(Ctrl+A) → Ignore (미처리, IME/system 위임). */
    @Test
    fun CS5_otherCtrlCombo_isIgnore() {
        assertThat(
            resolveCtrlShortcut(
                Key.A, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Ignore)
        // transform 활성 여부와 무관하게 미처리.
        assertThat(
            resolveCtrlShortcut(
                Key.A, shiftPressed = false, transformActive = true, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Ignore)
    }

    /**
     * CS-6: Shift 는 이제 판정 입력이다 — Ctrl+Z 는 shiftPressed=false 경로에서만 Undo 로 판정된다
     * (Ctrl+Shift+Z 는 CS-8 에서 Consume). Redo 단축키는 Ctrl+Y 단일 바인딩을 유지한다.
     */
    @Test
    fun CS6_ctrlZ_noShift_isUndo() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Undo)
    }

    /** CS-7: transform-active 게이트(SSoT 술어) — drag 3종만 true, IDLE/SELECTED 는 false. */
    @Test
    fun CS7_transformActiveGate_mapping() {
        assertThat(ElementTransformMode.MOVING.isTransforming).isTrue()
        assertThat(ElementTransformMode.RESIZING.isTransforming).isTrue()
        assertThat(ElementTransformMode.ROTATING.isTransforming).isTrue()
        assertThat(ElementTransformMode.IDLE.isTransforming).isFalse()
        assertThat(ElementTransformMode.SELECTED.isTransforming).isFalse()
    }

    /** CS-8: Ctrl+Shift+Z (shiftPressed=true) → Consume (무동작 소비, 내장 redo 유령 누수 차단). */
    @Test
    fun CS8_ctrlShiftZ_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = true, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-9: held Ctrl+Z (isRepeat=true, transform 비활성) → Consume (hold 당 단일 undo). */
    @Test
    fun CS9_heldCtrlZ_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = true
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-10: 첫 Ctrl+Z (isRepeat=false) → Undo (repeat 가드가 첫 누름은 미차단). */
    @Test
    fun CS10_firstCtrlZ_isUndo() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Undo)
    }

    /** CS-11: held Ctrl+Y (isRepeat=true) → Consume (hold 당 단일 redo, C2-D6 대칭). */
    @Test
    fun CS11_heldCtrlY_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Y, shiftPressed = false, transformActive = false, isRepeat = true
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /**
     * CS-12: Ctrl+편집 조합(Backspace/Delete/방향키/Enter) → Ignore.
     *
     * C2-UDQ-1 — 앱은 Ctrl+편집 조합을 문서 커맨드로 특별 처리하지 않는다(신규 도메인 편집 커맨드 0).
     * 본 순수 함수 테스트는 판정 SSoT 가 Ignore 를 반환한다는 사실만 봉인한다 — 이는 Ctrl-guard
     * 인터셉터가 소비하지 않고(consume=false) 자손 BasicTextField 로 pass-through 하기 위한
     * **필요조건**이다. resolver 의 else 분기는 key-agnostic 이므로 Ctrl+Enter 를 대표로 함께
     * 검증한다. 인터셉터 클로저 전체의 net pass-through 라우팅(하위 when 블록 미재포획)은 순수
     * 함수의 범위를 벗어나며 Stage 10 도달성 하니스(IT-2) + manual 게이트가 담당한다.
     */
    @Test
    fun CS12_ctrlEditCombo_isIgnore() {
        assertThat(
            resolveCtrlShortcut(
                Key.Backspace, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Ignore)
        assertThat(
            resolveCtrlShortcut(
                Key.Delete, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Ignore)
        assertThat(
            resolveCtrlShortcut(
                Key.DirectionLeft, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Ignore)
        assertThat(
            resolveCtrlShortcut(
                Key.Enter, shiftPressed = false, transformActive = false, isRepeat = false
            )
        ).isEqualTo(CtrlShortcutAction.Ignore)
    }
}
