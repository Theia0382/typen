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
 * 키보드 Undo/Redo 단축키 판정 단위 테스트 + 편집형 양보 claim 보유자 focus 중 전 Ctrl 조합
 * pass-through(D2, UDQ-2=A) 게이트.
 *
 * EditorScreen 의 `onPreviewKeyEvent` Ctrl-guard 가 실제로 호출하는 순수 판정 함수
 * [resolveCtrlShortcut] 와 transform 활성 게이트 [ElementTransformMode.isTransforming] 를 직접
 * 검증한다 (forward replica 가 아니라 production 이 호출하는 단일 판정 함수). `Key.Z`/`Key.Y`
 * 상수는 내부적으로 `android.view.KeyEvent` keycode 를 참조하므로 Robolectric 으로 실행한다.
 *
 * 판정 입력은 `(key, shiftPressed, transformActive, isRepeat, editableFieldFocused)` 이며,
 * Shift/repeat 게이트는 Ctrl+Shift+Z 무동작·held key-repeat hold 당 단일 undo 를 순수 함수
 * SSoT 로 봉인한다.
 *
 * # 검증 시나리오 — `editableFieldFocused = false` (문서 편집 상태, 기존 오라클 무변경 R6)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **CS-1** | Ctrl+Z (transform 비활성) | [CtrlShortcutAction.Undo] |
 * | **CS-2** | Ctrl+Y (transform 비활성) | [CtrlShortcutAction.Redo] |
 * | **CS-3** | Ctrl+Z (transform 활성) | [CtrlShortcutAction.Consume] (무dispatch) |
 * | **CS-4** | Ctrl+Y (transform 활성) | [CtrlShortcutAction.Consume] (무dispatch) |
 * | **CS-5** | Ctrl+A (게이트 비활성, editor Spec §24.8) | [CtrlShortcutAction.SelectAll] |
 * | **CS-6** | Ctrl+Z (shiftPressed=false) — Shift 는 이제 판정 입력 | Key.Z→Undo (no-shift 경로) |
 * | **CS-7** | transform-active 게이트 매핑 | MOVING/RESIZING/ROTATING=true, IDLE/SELECTED=false |
 * | **CS-8** | Ctrl+Shift+Z (shiftPressed=true) | [CtrlShortcutAction.Consume] (무동작 소비) |
 * | **CS-9** | held Ctrl+Z (isRepeat=true, transform 비활성) | [CtrlShortcutAction.Consume] |
 * | **CS-10** | 첫 Ctrl+Z (isRepeat=false) | [CtrlShortcutAction.Undo] (첫 누름 미차단) |
 * | **CS-11** | held Ctrl+Y (isRepeat=true) | [CtrlShortcutAction.Consume] |
 * | **CS-12** | Ctrl+편집 조합 (Backspace/Delete/방향키/Enter) | [CtrlShortcutAction.Consume] (no-op swallow) |
 * | **CS-13** | else-family 확장 (Ctrl+PageUp/PageDown/Tab/Q, Q 는 transform 활성에서도) | [CtrlShortcutAction.Consume] (no-op swallow) |
 *
 * # 검증 시나리오 — `editableFieldFocused = true` (D2, 신설)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **CS-14** | Ctrl+Z / Ctrl+Y — `false` 축이면 Undo/Redo 로 귀착하는 조합 | [CtrlShortcutAction.PassThrough] (문서 Undo/Redo 로 귀착하지 않는다) |
 * | **CS-15** | 그 외 Ctrl 조합(Shift+Z/A/isRepeat) | [CtrlShortcutAction.PassThrough] (다른 게이트보다 우선) |
 *
 * # 검증 시나리오 — Ctrl+Home/End 페이지 전환 (AC5, D6=A, 신설)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **CS-16** | Ctrl+Home (게이트 비활성) | [CtrlShortcutAction.JumpFirstPage] |
 * | **CS-17** | Ctrl+End (게이트 비활성) | [CtrlShortcutAction.JumpLastPage] |
 * | **CS-18** | Ctrl+Shift+Home/End | [CtrlShortcutAction.Consume] (무동작 소비, Z/Y 와 동일 보수 정책) |
 * | **CS-19** | Ctrl+Home/End (transform 활성) | [CtrlShortcutAction.Consume] |
 * | **CS-20** | held Ctrl+Home/End (isRepeat=true) | [CtrlShortcutAction.Consume] (First/Last 는 멱등이라 hold 반복 무의미) |
 * | **CS-21** | `editableFieldFocused = true` 의 Ctrl+Home/End | [CtrlShortcutAction.PassThrough] |
 *
 * # 검증 시나리오 — Ctrl+X/C/V 클립보드(editor Spec §24.4, 신설)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **CS-22** | Ctrl+X (게이트 비활성) | [CtrlShortcutAction.Cut] |
 * | **CS-23** | Ctrl+C (게이트 비활성) | [CtrlShortcutAction.Copy] |
 * | **CS-24** | Ctrl+V (게이트 비활성) | [CtrlShortcutAction.Paste] |
 * | **CS-25** | Ctrl+Shift+X/C/V | [CtrlShortcutAction.Consume] (무동작 소비, Z/Y 와 동일 보수 정책) |
 * | **CS-26** | Ctrl+X/C/V (transform 활성) | [CtrlShortcutAction.Consume] |
 * | **CS-27** | held Ctrl+X/C/V (isRepeat=true) | [CtrlShortcutAction.Consume] |
 * | **CS-28** | `editableFieldFocused = true` 의 Ctrl+X/C/V | [CtrlShortcutAction.PassThrough] |
 *
 * # 검증 시나리오 — Ctrl+A 전체 선택(editor Spec §24.8, 신설)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **CS-29** | Ctrl+Shift+A | [CtrlShortcutAction.Consume] (무동작 소비, Z/Y 와 동일 보수 정책) |
 * | **CS-30** | Ctrl+A (transform 활성) | [CtrlShortcutAction.Consume] |
 * | **CS-31** | held Ctrl+A (isRepeat=true) | [CtrlShortcutAction.Consume] (hold 당 단일 실행) |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CtrlShortcutResolverTest : BaseTest() {

    /** CS-1: Ctrl+Z (transform 비활성) → Undo. */
    @Test
    fun CS1_ctrlZ_inactive_isUndo() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Undo)
    }

    /** CS-2: Ctrl+Y (transform 비활성) → Redo (단일 Redo 바인딩). */
    @Test
    fun CS2_ctrlY_inactive_isRedo() {
        assertThat(
            resolveCtrlShortcut(
                Key.Y, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Redo)
    }

    /** CS-3: Ctrl+Z (transform 활성) → Consume (소비만, dispatch 0). */
    @Test
    fun CS3_ctrlZ_active_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = true, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-4: Ctrl+Y (transform 활성) → Consume (소비만, dispatch 0). */
    @Test
    fun CS4_ctrlY_active_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Y, shiftPressed = false, transformActive = true, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-5: Ctrl+A(게이트 비활성, editor Spec §24.8) → SelectAll (표시 페이지 텍스트 전체 선택). */
    @Test
    fun CS5_ctrlA_inactive_isSelectAll() {
        assertThat(
            resolveCtrlShortcut(
                Key.A, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.SelectAll)
    }

    /**
     * CS-6: Shift 는 이제 판정 입력이다 — Ctrl+Z 는 shiftPressed=false 경로에서만 Undo 로 판정된다
     * (Ctrl+Shift+Z 는 CS-8 에서 Consume). Redo 단축키는 Ctrl+Y 단일 바인딩을 유지한다.
     */
    @Test
    fun CS6_ctrlZ_noShift_isUndo() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Undo)
    }

    /**
     * CS-7: transform-active 게이트(SSoT 술어) — MOVING/RESIZING/ROTATING/CROPPING 4종 true,
     * IDLE/SELECTED 는 false. crop 세션 중에도 단축키(Undo/Redo/Delete 등)는 차단되어야 하므로
     * CROPPING 도 게이트 활성이다.
     */
    @Test
    fun CS7_transformActiveGate_mapping() {
        assertThat(ElementTransformMode.MOVING.isTransforming).isTrue()
        assertThat(ElementTransformMode.RESIZING.isTransforming).isTrue()
        assertThat(ElementTransformMode.ROTATING.isTransforming).isTrue()
        assertThat(ElementTransformMode.CROPPING.isTransforming).isTrue()
        assertThat(ElementTransformMode.IDLE.isTransforming).isFalse()
        assertThat(ElementTransformMode.SELECTED.isTransforming).isFalse()
    }

    /** CS-8: Ctrl+Shift+Z (shiftPressed=true) → Consume (무동작 소비, 내장 redo 유령 누수 차단). */
    @Test
    fun CS8_ctrlShiftZ_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = true, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-9: held Ctrl+Z (isRepeat=true, transform 비활성) → Consume (hold 당 단일 undo). */
    @Test
    fun CS9_heldCtrlZ_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = true,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-10: 첫 Ctrl+Z (isRepeat=false) → Undo (repeat 가드가 첫 누름은 미차단). */
    @Test
    fun CS10_firstCtrlZ_isUndo() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Undo)
    }

    /** CS-11: held Ctrl+Y (isRepeat=true) → Consume (hold 당 단일 redo, C2-D6 대칭). */
    @Test
    fun CS11_heldCtrlY_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Y, shiftPressed = false, transformActive = false, isRepeat = true,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /**
     * CS-12: Ctrl+편집 조합(Backspace/Delete/방향키/Enter) → Consume (no-op swallow).
     *
     * 앱은 Ctrl+편집 조합을 문서 커맨드로 특별 처리하지 않으며(신규 도메인 편집 커맨드 0), 동시에
     * 하위 BasicTextField 로 새어 삭제/이동을 유발하지도 않게 한다. 판정 SSoT 가 Consume 을 반환하면
     * Ctrl-guard 인터셉터가 소비(consume=true)하여 focus 자손 BasicTextField 의 InputConnection 에
     * 도달 0 → 진짜 no-op. resolver 의 else 분기는 key-agnostic 이므로 Ctrl+Enter 를 대표로 함께
     * 검증한다. 인터셉터 클로저 전체의 net swallow 라우팅은 순수 함수의 범위를 벗어나며 도달성
     * 하니스 + manual 게이트가 담당한다.
     */
    @Test
    fun CS12_ctrlEditCombo_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.Backspace, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
        assertThat(
            resolveCtrlShortcut(
                Key.Delete, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
        assertThat(
            resolveCtrlShortcut(
                Key.DirectionLeft, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
        assertThat(
            resolveCtrlShortcut(
                Key.Enter, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /**
     * CS-13: else-family 확장 — Ctrl+PageUp/PageDown/Tab/Q → Consume.
     *
     * Z/Y/X/C/V/A/Home/End 를 제외한 **모든** Ctrl 조합이 no-op swallow 로 귀착한다. Ctrl+X/V/C 는
     * editor Spec §24.4 로, Ctrl+A 는 editor Spec §24.8 로 각각 전용 액션(Cut/Copy/Paste, CS-22~CS-24 / SelectAll, CS-5)에
     * 귀착하므로 이 else-family 목록에서 빠졌다 — Ctrl+PageUp/PageDown/Tab(커서 이동 변이)까지
     * 판정 SSoT 가 Consume 을 반환함을 봉인한다. Ctrl+Home/End 는 참고: editor Spec §9.4 로
     * JumpFirstPage/JumpLastPage 에 귀착하므로 이 else-family 목록에서 제외됐다(CS-16~CS-20 이
     * 별도로 검증). `Key.Q` 는 Ctrl+A 가 SelectAll 로 편입된 뒤에도 "그 외 Ctrl 조합" 이 여전히
     * transform 게이트와 무관하게 Consume 임을 보존한다(CS-5 구 오라클이 `Key.A` 로 검증하던
     * transform 불변성을 대표 키 교체로 이어받음).
     */
    @Test
    fun CS13_elseFamilyExpanded_isConsume() {
        val keys = listOf(
            Key.PageUp, Key.PageDown,
            Key.Tab, Key.Q,
        )
        for (key in keys) {
            assertThat(
                resolveCtrlShortcut(
                    key, shiftPressed = false, transformActive = false, isRepeat = false,
                    editableFieldFocused = false,
                )
            ).isEqualTo(CtrlShortcutAction.Consume)
        }
        // transform 활성 여부와 무관한 no-op swallow(구 CS-5 가 Key.A 로 검증하던 축).
        assertThat(
            resolveCtrlShortcut(
                Key.Q, shiftPressed = false, transformActive = true, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /**
     * CS-14: `editableFieldFocused = true` 상태의 Ctrl+Z/Ctrl+Y — UDQ-2=A(전 Ctrl 조합
     * pass-through) 로 문서 Undo/Redo 에 귀착하지 않는다. `false` 축(CS-1/CS-2)이면 Undo/Redo 로
     * 귀착하는 정확히 같은 입력이 이 축에서는 [CtrlShortcutAction.PassThrough] 로 뒤집힘을 봉인한다
     * — mm 필드 focus 중 Ctrl+Z/Y 가 필드로 통과하고 문서 Undo 는 focus 복귀 후로 지연된다.
     */
    @Test
    fun CS14_editableFieldFocused_ctrlZY_passThrough() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = true,
            )
        ).isEqualTo(CtrlShortcutAction.PassThrough)
        assertThat(
            resolveCtrlShortcut(
                Key.Y, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = true,
            )
        ).isEqualTo(CtrlShortcutAction.PassThrough)
    }

    /**
     * CS-15: `editableFieldFocused = true` 상태의 그 외 Ctrl 조합(Ctrl+Shift+Z / Ctrl+A / held
     * repeat) — 다른 게이트(shift/transform/repeat)보다 `editableFieldFocused` 가 우선하여 전건
     * [CtrlShortcutAction.PassThrough] 다.
     */
    @Test
    fun CS15_editableFieldFocused_otherCombos_passThrough() {
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = true, transformActive = false, isRepeat = false,
                editableFieldFocused = true,
            )
        ).isEqualTo(CtrlShortcutAction.PassThrough)
        assertThat(
            resolveCtrlShortcut(
                Key.A, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = true,
            )
        ).isEqualTo(CtrlShortcutAction.PassThrough)
        assertThat(
            resolveCtrlShortcut(
                Key.Z, shiftPressed = false, transformActive = false, isRepeat = true,
                editableFieldFocused = true,
            )
        ).isEqualTo(CtrlShortcutAction.PassThrough)
    }

    /** CS-16: Ctrl+Home (게이트 비활성) → JumpFirstPage (AC5, D6=A). */
    @Test
    fun CS16_ctrlHome_inactive_isJumpFirstPage() {
        assertThat(
            resolveCtrlShortcut(
                Key.MoveHome, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.JumpFirstPage)
    }

    /** CS-17: Ctrl+End (게이트 비활성) → JumpLastPage. */
    @Test
    fun CS17_ctrlEnd_inactive_isJumpLastPage() {
        assertThat(
            resolveCtrlShortcut(
                Key.MoveEnd, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.JumpLastPage)
    }

    /**
     * CS-18: Ctrl+Shift+Home/End → Consume (무동작 소비) — Z/Y 와 동일 보수 정책. Ctrl+Shift+Home/End
     * 는 선택 확장 관례이나 미지원이므로 무동작 소비한다.
     */
    @Test
    fun CS18_ctrlShiftHomeEnd_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.MoveHome, shiftPressed = true, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
        assertThat(
            resolveCtrlShortcut(
                Key.MoveEnd, shiftPressed = true, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-19: Ctrl+Home/End (transform 활성) → Consume — drag 좌표 정합 보호. */
    @Test
    fun CS19_ctrlHomeEnd_transformActive_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.MoveHome, shiftPressed = false, transformActive = true, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
        assertThat(
            resolveCtrlShortcut(
                Key.MoveEnd, shiftPressed = false, transformActive = true, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /**
     * CS-20: held Ctrl+Home/End (isRepeat=true) → Consume — First/Last 는 멱등이라 hold 반복이
     * 무의미하다(Prev/Next 의 R18 과 대비되는 비대칭).
     */
    @Test
    fun CS20_heldCtrlHomeEnd_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.MoveHome, shiftPressed = false, transformActive = false, isRepeat = true,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
        assertThat(
            resolveCtrlShortcut(
                Key.MoveEnd, shiftPressed = false, transformActive = false, isRepeat = true,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /**
     * CS-21: `editableFieldFocused = true` 의 Ctrl+Home/End — `false` 축이면 JumpFirstPage/
     * JumpLastPage 로 귀착하는 정확히 같은 입력이 이 축에서는 PassThrough 로 뒤집힘을 봉인한다.
     */
    @Test
    fun CS21_editableFieldFocused_ctrlHomeEnd_passThrough() {
        assertThat(
            resolveCtrlShortcut(
                Key.MoveHome, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = true,
            )
        ).isEqualTo(CtrlShortcutAction.PassThrough)
        assertThat(
            resolveCtrlShortcut(
                Key.MoveEnd, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = true,
            )
        ).isEqualTo(CtrlShortcutAction.PassThrough)
    }

    /** CS-22: Ctrl+X (게이트 비활성) → Cut (editor Spec §24.4). */
    @Test
    fun CS22_ctrlX_inactive_isCut() {
        assertThat(
            resolveCtrlShortcut(
                Key.X, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Cut)
    }

    /** CS-23: Ctrl+C (게이트 비활성) → Copy (editor Spec §24.4). */
    @Test
    fun CS23_ctrlC_inactive_isCopy() {
        assertThat(
            resolveCtrlShortcut(
                Key.C, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Copy)
    }

    /** CS-24: Ctrl+V (게이트 비활성) → Paste (editor Spec §24.4). */
    @Test
    fun CS24_ctrlV_inactive_isPaste() {
        assertThat(
            resolveCtrlShortcut(
                Key.V, shiftPressed = false, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Paste)
    }

    /** CS-25: Ctrl+Shift+X/C/V → Consume (무동작 소비) — Z/Y 와 동일 보수 정책. */
    @Test
    fun CS25_ctrlShiftXCV_isConsume() {
        for (key in listOf(Key.X, Key.C, Key.V)) {
            assertThat(
                resolveCtrlShortcut(
                    key, shiftPressed = true, transformActive = false, isRepeat = false,
                    editableFieldFocused = false,
                )
            ).isEqualTo(CtrlShortcutAction.Consume)
        }
    }

    /** CS-26: Ctrl+X/C/V (transform 활성) → Consume — drag 좌표 정합 보호. */
    @Test
    fun CS26_ctrlXCV_transformActive_isConsume() {
        for (key in listOf(Key.X, Key.C, Key.V)) {
            assertThat(
                resolveCtrlShortcut(
                    key, shiftPressed = false, transformActive = true, isRepeat = false,
                    editableFieldFocused = false,
                )
            ).isEqualTo(CtrlShortcutAction.Consume)
        }
    }

    /** CS-27: held Ctrl+X/C/V (isRepeat=true) → Consume (hold 당 단일 실행). */
    @Test
    fun CS27_heldCtrlXCV_isConsume() {
        for (key in listOf(Key.X, Key.C, Key.V)) {
            assertThat(
                resolveCtrlShortcut(
                    key, shiftPressed = false, transformActive = false, isRepeat = true,
                    editableFieldFocused = false,
                )
            ).isEqualTo(CtrlShortcutAction.Consume)
        }
    }

    /**
     * CS-28: `editableFieldFocused = true` 의 Ctrl+X/C/V — `false` 축이면 Cut/Copy/Paste 로
     * 귀착하는 정확히 같은 입력이 이 축에서는 PassThrough 로 뒤집힘을 봉인한다.
     */
    @Test
    fun CS28_editableFieldFocused_ctrlXCV_passThrough() {
        for (key in listOf(Key.X, Key.C, Key.V)) {
            assertThat(
                resolveCtrlShortcut(
                    key, shiftPressed = false, transformActive = false, isRepeat = false,
                    editableFieldFocused = true,
                )
            ).isEqualTo(CtrlShortcutAction.PassThrough)
        }
    }

    /** CS-29: Ctrl+Shift+A → Consume (무동작 소비) — Z/Y 와 동일 보수 정책. */
    @Test
    fun CS29_ctrlShiftA_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.A, shiftPressed = true, transformActive = false, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-30: Ctrl+A (transform 활성) → Consume — drag 좌표 정합 보호. */
    @Test
    fun CS30_ctrlA_transformActive_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.A, shiftPressed = false, transformActive = true, isRepeat = false,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }

    /** CS-31: held Ctrl+A (isRepeat=true) → Consume (hold 당 단일 실행). */
    @Test
    fun CS31_heldCtrlA_isConsume() {
        assertThat(
            resolveCtrlShortcut(
                Key.A, shiftPressed = false, transformActive = false, isRepeat = true,
                editableFieldFocused = false,
            )
        ).isEqualTo(CtrlShortcutAction.Consume)
    }
}
