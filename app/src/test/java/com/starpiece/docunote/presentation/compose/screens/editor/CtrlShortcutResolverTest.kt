package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.input.key.Key
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.presentation.compose.editor.CtrlShortcutAction
import com.starpiece.docunote.presentation.compose.editor.isElementTransformActive
import com.starpiece.docunote.presentation.compose.editor.resolveCtrlShortcut
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 키보드 Undo/Redo 단축키 판정 단위 테스트.
 *
 * EditorScreen 의 `onPreviewKeyEvent` Ctrl-guard 가 실제로 호출하는 순수 판정 함수
 * [resolveCtrlShortcut] 와 transform 활성 게이트 [isElementTransformActive] 를 직접
 * 검증한다 (forward replica 가 아니라 production 이 호출하는 단일 판정 함수). `Key.Z`/`Key.Y`
 * 상수는 내부적으로 `android.view.KeyEvent` keycode 를 참조하므로 Robolectric 으로 실행한다.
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
 * | **CS-6** | Ctrl+Shift+Z 미바인딩 — 'z' 는 Undo 단일, redo 단축키는 Ctrl+Y 단일 | Key.Z→Undo 유지 |
 * | **CS-7** | transform-active 게이트 매핑 | MOVING/RESIZING/ROTATING=true, IDLE/SELECTED=false |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CtrlShortcutResolverTest : BaseTest() {

    /** CS-1: Ctrl+Z (transform 비활성) → Undo. */
    @Test
    fun CS1_ctrlZ_inactive_isUndo() {
        assertThat(resolveCtrlShortcut(Key.Z, transformActive = false))
            .isEqualTo(CtrlShortcutAction.Undo)
    }

    /** CS-2: Ctrl+Y (transform 비활성) → Redo (단일 Redo 바인딩). */
    @Test
    fun CS2_ctrlY_inactive_isRedo() {
        assertThat(resolveCtrlShortcut(Key.Y, transformActive = false))
            .isEqualTo(CtrlShortcutAction.Redo)
    }

    /** CS-3: Ctrl+Z (transform 활성) → Consume (소비만, dispatch 0). */
    @Test
    fun CS3_ctrlZ_active_isConsume() {
        assertThat(resolveCtrlShortcut(Key.Z, transformActive = true))
            .isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-4: Ctrl+Y (transform 활성) → Consume (소비만, dispatch 0). */
    @Test
    fun CS4_ctrlY_active_isConsume() {
        assertThat(resolveCtrlShortcut(Key.Y, transformActive = true))
            .isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-5: 그 외 Ctrl 조합(Ctrl+A) → Ignore (미처리, IME/system 위임). */
    @Test
    fun CS5_otherCtrlCombo_isIgnore() {
        assertThat(resolveCtrlShortcut(Key.A, transformActive = false))
            .isEqualTo(CtrlShortcutAction.Ignore)
        // transform 활성 여부와 무관하게 미처리.
        assertThat(resolveCtrlShortcut(Key.A, transformActive = true))
            .isEqualTo(CtrlShortcutAction.Ignore)
    }

    /**
     * CS-6: Redo 단축키는 Ctrl+Y 단일 — Ctrl+Z 는 transform 비활성 시 항상 Undo 로 판정된다
     * (Ctrl+Shift+Z 미바인딩이므로 Shift modifier 는 판정 입력에 포함되지 않는다).
     */
    @Test
    fun CS6_ctrlZ_isAlwaysUndoWhenInactive_noShiftBinding() {
        // 판정 입력은 (key, transformActive) 만 — Shift 가 별도 redo 분기를 만들지 않음.
        assertThat(resolveCtrlShortcut(Key.Z, transformActive = false))
            .isEqualTo(CtrlShortcutAction.Undo)
    }

    /** CS-7: transform-active 게이트 — drag 3종만 true, IDLE/SELECTED 는 false. */
    @Test
    fun CS7_transformActiveGate_mapping() {
        assertThat(ElementTransformMode.MOVING.isElementTransformActive()).isTrue()
        assertThat(ElementTransformMode.RESIZING.isElementTransformActive()).isTrue()
        assertThat(ElementTransformMode.ROTATING.isElementTransformActive()).isTrue()
        assertThat(ElementTransformMode.IDLE.isElementTransformActive()).isFalse()
        assertThat(ElementTransformMode.SELECTED.isElementTransformActive()).isFalse()
    }
}
