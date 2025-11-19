package com.starpiece.docunote.presentation.input

import android.app.Activity
import android.util.Log
import android.view.KeyEvent
import com.starpiece.docunote.domain.common.input.KeyInput
import com.starpiece.docunote.presentation.utils.toKeyInput
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel

/**
 * 키보드 단축키 관리
 *
 * 하드웨어 키보드 단축키를 처리합니다.
 * Phase 1: 스켈레톤만 구현
 * Phase 2: Ctrl+B/I/U (서식), Ctrl+Z/Y (Undo/Redo), Ctrl+S (저장) 등 활성화
 *
 * 설계 원칙:
 * - 단일 책임 원칙 (SRP): 단축키 처리만 담당
 * - 개방-폐쇄 원칙 (OCP): Phase 2에서 메서드만 활성화하면 됨
 * - 테스트 가능성: Activity, ViewModel을 주입받아 테스트 가능
 *
 * 사용 예시:
 * ```kotlin
 * val manager = KeyboardShortcutManager(activity, viewModel)
 * override fun dispatchKeyEvent(event: KeyEvent): Boolean {
 *     if (manager.handleKeyEvent(event)) return true
 *     return super.dispatchKeyEvent(event)
 * }
 * ```
 */
class KeyboardShortcutManager(
    private val activity: Activity,
    private val viewModel: EditorViewModel
) {

    /**
     * Platform-independent 키 이벤트 처리
     *
     * @param keyInput 도메인 레벨 키 입력 (no Android Framework dependencies)
     * @return true if consumed (이벤트를 처리함)
     */
    fun handleKeyInput(keyInput: KeyInput): Boolean {
        // Ctrl+ 단축키
        if (keyInput.isCtrlPressed) {
            return handleCtrlShortcut(keyInput)
        }

        // Shift+ 단축키
        if (keyInput.isShiftPressed) {
            return handleShiftShortcut(keyInput)
        }

        // 일반 키
        return handleRegularKey(keyInput)
    }

    /**
     * Legacy Android KeyEvent handler (deprecated)
     *
     * @deprecated Use [handleKeyInput] instead
     * @param event Android KeyEvent
     * @return result of handleKeyInput with converted KeyInput
     */
    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val keyInput = event.toKeyInput()
        return handleKeyInput(keyInput)
    }

    /**
     * Ctrl+ 단축키 처리
     *
     * Phase 2에서 활성화 예정:
     * - Ctrl+B: 굵게
     * - Ctrl+I: 기울임
     * - Ctrl+U: 밑줄
     * - Ctrl+Z: Undo
     * - Ctrl+Y: Redo
     * - Ctrl+C: 복사
     * - Ctrl+V: 붙여넣기
     * - Ctrl+X: 잘라내기
     * - Ctrl+A: 모두 선택
     * - Ctrl+S: 저장
     * - Ctrl++: 확대
     * - Ctrl+-: 축소
     */
    private fun handleCtrlShortcut(keyInput: KeyInput): Boolean {
        // Phase 1: 로그만 출력
        Log.d("KeyboardShortcutManager", "Ctrl shortcut detected: keyCode=${keyInput.keyCode}")

        // Phase 2에서 활성화할 코드:
        /*
        return when (keyInput.keyCode) {
            KeyCode.UNKNOWN -> false  // Map specific keys in Phase 2
            else -> false
        }
        */

        return false  // Phase 1: 아직 처리 안 함
    }

    /**
     * Shift+ 단축키 처리
     *
     * Phase 2에서 활성화 예정:
     * - Shift+Tab: 내어쓰기
     */
    private fun handleShiftShortcut(keyInput: KeyInput): Boolean {
        // Phase 1: 로그만 출력
        Log.d("KeyboardShortcutManager", "Shift shortcut detected: keyCode=${keyInput.keyCode}")

        // Phase 2에서 활성화할 코드:
        /*
        return when (keyInput.keyCode) {
            KeyCode.TAB -> { viewModel.outdent(); true }
            else -> false
        }
        */

        return false  // Phase 1: 아직 처리 안 함
    }

    /**
     * 일반 키 처리
     *
     * Phase 2에서 활성화 예정:
     * - Tab: 들여쓰기
     */
    private fun handleRegularKey(keyInput: KeyInput): Boolean {
        // Phase 1: 로그만 출력
        Log.d("KeyboardShortcutManager", "Regular key detected: keyCode=${keyInput.keyCode}")

        // Phase 2에서 활성화할 코드:
        /*
        return when (keyInput.keyCode) {
            KeyCode.TAB -> { viewModel.indent(); true }
            else -> false
        }
        */

        return false  // Phase 1: 아직 처리 안 함
    }
}
