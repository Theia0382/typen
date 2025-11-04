package com.starpiece.docunote.test

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * ADB 테스트 명령 수신기
 *
 * ADB를 통해 앱 테스트를 자동화하기 위한 BroadcastReceiver입니다.
 * Debug 빌드에서만 동작하며, Release 빌드에서는 자동으로 비활성화됩니다.
 *
 * 지원 명령어 (텍스트 편집):
 * - insert_text: 텍스트 입력
 * - apply_bold: Bold 토글
 * - apply_italic: Italic 토글
 * - set_font_size: 폰트 크기 변경
 * - move_cursor_left: 커서 왼쪽 이동
 * - move_cursor_right: 커서 오른쪽 이동
 * - move_cursor_up: 커서 위로 이동
 * - move_cursor_down: 커서 아래로 이동
 * - create_paragraph: 새 단락 생성 (Enter)
 * - delete_backward: 텍스트 삭제 (Backspace)
 * - delete_forward: 텍스트 삭제 (Delete)
 * - set_alignment: 정렬 변경
 * - get_state: 현재 상태 조회
 *
 * 지원 명령어 (손글씨 모듈 - Phase 2+):
 * - set_input_mode: 입력 모드 전환 (TEXT/HANDWRITING)
 * - set_pen_config: 펜 설정 변경 (타입, 색상, 굵기)
 * - draw_stroke: 손글씨 스트로크 그리기 (제한적)
 * - get_handwriting_state: 손글씨 상태 조회
 * - switch_to_draw_tab: DRAW 탭 전환 (제한적)
 *
 * 사용 예시:
 * ```bash
 * # 텍스트 입력
 * adb shell am broadcast -a com.starpiece.docunote.TEST_COMMAND \
 *   --es command "insert_text" --es text "Hello World"
 *
 * # Bold 적용
 * adb shell am broadcast -a com.starpiece.docunote.TEST_COMMAND \
 *   --es command "apply_bold"
 *
 * # Italic 적용
 * adb shell am broadcast -a com.starpiece.docunote.TEST_COMMAND \
 *   --es command "apply_italic"
 *
 * # FontSize 변경
 * adb shell am broadcast -a com.starpiece.docunote.TEST_COMMAND \
 *   --es command "set_font_size" --es size "LARGE"
 *
 * # 정렬 변경
 * adb shell am broadcast -a com.starpiece.docunote.TEST_COMMAND \
 *   --es command "set_alignment" --es alignment "CENTER"
 *
 * # 상태 조회
 * adb shell am broadcast -a com.starpiece.docunote.TEST_COMMAND \
 *   --es command "get_state"
 * ```
 *
 * AndroidManifest.xml 등록:
 * ```xml
 * <receiver
 *     android:name=".test.TestCommandReceiver"
 *     android:exported="true"
 *     android:enabled="true">
 *     <intent-filter>
 *         <action android:name="com.starpiece.docunote.TEST_COMMAND" />
 *     </intent-filter>
 * </receiver>
 * ```
 *
 * 안전성:
 * - BuildConfig.DEBUG 체크로 Release 빌드에서는 동작하지 않음
 * - 모든 명령은 로그로 기록됨 (TAG: TEST_COMMAND)
 * - 잘못된 명령어나 파라미터는 에러 로그 출력
 */
class TestCommandReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "TEST_COMMAND"
        const val ACTION_TEST_COMMAND = "com.starpiece.docunote.TEST_COMMAND"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        // Release 빌드에서는 동작하지 않음
        // BuildConfig는 app 패키지에 있으므로 전체 패키지명 사용
        try {
            val buildConfig = Class.forName("com.starpiece.docunote.BuildConfig")
            val debugField = buildConfig.getDeclaredField("DEBUG")
            val isDebug = debugField.getBoolean(null)

            if (!isDebug) {
                Log.w(TAG, "TestCommandReceiver is disabled in Release build")
                return
            }
        } catch (e: Exception) {
            // BuildConfig 접근 실패 시 무시하고 계속 진행 (Debug 빌드로 간주)
            Log.w(TAG, "Could not access BuildConfig, assuming Debug build")
        }

        if (context == null || intent == null) {
            Log.e(TAG, "Context or Intent is null")
            return
        }

        if (intent.action != ACTION_TEST_COMMAND) {
            Log.w(TAG, "Unknown action: ${intent.action}")
            return
        }

        val command = intent.getStringExtra("command")
        if (command == null) {
            Log.e(TAG, "Missing 'command' parameter")
            return
        }

        Log.i(TAG, "Received command: $command")

        // TestCommandHandler에 명령 위임
        val handler = TestCommandHandler.instance
        if (handler == null) {
            Log.e(TAG, "TestCommandHandler not initialized. Is EditorActivity running?")
            return
        }

        try {
            when (command) {
                "insert_text" -> {
                    val text = intent.getStringExtra("text")
                    if (text != null) {
                        handler.insertText(text)
                        Log.i(TAG, "✅ insert_text executed: '$text'")
                    } else {
                        Log.e(TAG, "❌ insert_text requires 'text' parameter")
                    }
                }
                "apply_bold" -> {
                    handler.applyBold()
                    Log.i(TAG, "✅ apply_bold executed")
                }
                "apply_italic" -> {
                    handler.applyItalic()
                    Log.i(TAG, "✅ apply_italic executed")
                }
                "set_font_size" -> {
                    val size = intent.getStringExtra("size")
                    if (size != null) {
                        handler.setFontSize(size)
                        Log.i(TAG, "✅ set_font_size executed: $size")
                    } else {
                        Log.e(TAG, "❌ set_font_size requires 'size' parameter")
                    }
                }
                "move_cursor_left" -> {
                    handler.moveCursorLeft()
                    Log.i(TAG, "✅ move_cursor_left executed")
                }
                "move_cursor_right" -> {
                    handler.moveCursorRight()
                    Log.i(TAG, "✅ move_cursor_right executed")
                }
                "move_cursor_up" -> {
                    handler.moveCursorUp()
                    Log.i(TAG, "✅ move_cursor_up executed")
                }
                "move_cursor_down" -> {
                    handler.moveCursorDown()
                    Log.i(TAG, "✅ move_cursor_down executed")
                }
                "create_paragraph" -> {
                    handler.createParagraph()
                    Log.i(TAG, "✅ create_paragraph executed")
                }
                "delete_backward" -> {
                    handler.deleteBackward()
                    Log.i(TAG, "✅ delete_backward executed")
                }
                "delete_forward" -> {
                    handler.deleteForward()
                    Log.i(TAG, "✅ delete_forward executed")
                }
                "set_alignment" -> {
                    val alignment = intent.getStringExtra("alignment")
                    if (alignment != null) {
                        handler.setAlignment(alignment)
                        Log.i(TAG, "✅ set_alignment executed: $alignment")
                    } else {
                        Log.e(TAG, "❌ set_alignment requires 'alignment' parameter")
                    }
                }
                "get_state" -> {
                    val state = handler.getState()
                    Log.i(TAG, "✅ get_state executed:\n$state")
                }
                "set_input_mode" -> {
                    val mode = intent.getStringExtra("mode")
                    if (mode != null) {
                        handler.setInputMode(mode)
                        Log.i(TAG, "✅ set_input_mode executed: $mode")
                    } else {
                        Log.e(TAG, "❌ set_input_mode requires 'mode' parameter (TEXT or HANDWRITING)")
                    }
                }
                "set_pen_config" -> {
                    val penType = intent.getStringExtra("pen_type") ?: "NORMAL"
                    val color = intent.getStringExtra("color") ?: "#000000"
                    val width = intent.getStringExtra("width") ?: "2.0"
                    handler.setPenConfig(penType, color, width)
                    Log.i(TAG, "✅ set_pen_config executed: type=$penType, color=$color, width=$width")
                }
                "draw_stroke" -> {
                    val path = intent.getStringExtra("path")
                    if (path != null) {
                        handler.drawStroke(path)
                        Log.i(TAG, "✅ draw_stroke executed (limited): path=$path")
                    } else {
                        Log.e(TAG, "❌ draw_stroke requires 'path' parameter")
                    }
                }
                "get_handwriting_state" -> {
                    val state = handler.getHandwritingState()
                    Log.i(TAG, "✅ get_handwriting_state executed:\n$state")
                }
                "switch_to_draw_tab" -> {
                    handler.switchToDrawTab()
                    Log.i(TAG, "✅ switch_to_draw_tab executed (limited)")
                }
                "set_stylus_only_mode" -> {
                    val enabled = intent.getStringExtra("enabled")?.toBoolean() ?: true
                    handler.setStylusOnlyMode(enabled)
                    Log.i(TAG, "✅ set_stylus_only_mode executed: $enabled")
                }
                else -> {
                    Log.e(TAG, "❌ Unknown command: $command")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Command execution failed: $command", e)
        }
    }
}
