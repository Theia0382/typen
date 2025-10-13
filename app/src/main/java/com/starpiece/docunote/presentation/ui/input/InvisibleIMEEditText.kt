package com.starpiece.docunote.presentation.ui.input

import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.InputType
import android.text.Spannable
import android.text.TextWatcher
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import androidx.appcompat.widget.AppCompatEditText

/**
 * 투명 IME 입력 EditText
 *
 * 소프트 키보드 입력을 받기 위한 투명한 EditText 컴포넌트입니다.
 * 한글 IME 처리를 포함한 모든 입력 처리 로직을 캡슐화합니다.
 *
 * 책임:
 * - 한글 IME composing 상태 감지 및 처리
 * - 텍스트 커밋 감지 및 콜백 호출
 * - 특수 키(Backspace, Delete, Enter, 화살표) 처리
 * - 투명도 및 포커스 상태 유지
 * - Enter 키 후 상태 복원
 *
 * 투명 EditText 원칙:
 * - visibility = VISIBLE (포커스를 받으려면 필수)
 * - alpha = 0f (완전히 투명)
 * - background = null (회색 화면 방지)
 * - 1x1 픽셀 크기, Z-order -100 (화면에서 보이지 않음)
 *
 * MVP Phase 1:
 * - 소프트 키보드 입력만 처리
 * - 단일 줄 모드 강제 (엔터 시 크기 변화 방지)
 *
 * Phase 2:
 * - 하드웨어 키보드 지원 개선
 * - 복사/붙여넣기 지원
 *
 * 사용 예시:
 * ```kotlin
 * val imeEditText = InvisibleIMEEditText(context, object : InvisibleIMEEditText.IMECallbacks {
 *     override fun onTextCommitted(text: String) = viewModel.insertText(text)
 *     override fun onComposingText(text: String) = viewModel.setComposingText(text)
 *     override fun onBackspace() = viewModel.deleteText()
 *     override fun onForwardDelete() = viewModel.deleteForward()
 *     override fun onEnter() = viewModel.createNewParagraph()
 *     override fun onArrowKey(direction: ArrowDirection) { /* 화살표 처리 */ }
 * })
 *
 * // Layout에 추가
 * rootLayout.addView(imeEditText, ViewGroup.MarginLayoutParams(1, 1))
 * imeEditText.z = -100f
 * imeEditText.requestFocus()
 *
 * // 정리
 * imeEditText.cleanup()
 * rootLayout.removeView(imeEditText)
 * ```
 *
 * @property callbacks IME 이벤트를 처리할 콜백 인터페이스
 */
class InvisibleIMEEditText(
    context: Context,
    private val callbacks: IMECallbacks
) : AppCompatEditText(context) {

    /**
     * IME 이벤트 콜백 인터페이스
     *
     * InvisibleIMEEditText가 감지한 입력 이벤트를 외부로 전달합니다.
     */
    interface IMECallbacks {
        /**
         * 텍스트가 커밋되었을 때 (완성된 문자 입력)
         *
         * 한글 예시: "가" → "갑" → "갑" (커밋)
         * 영문 예시: "H" → "e" → "l" → "l" → "o" (각각 커밋)
         *
         * @param text 커밋된 텍스트
         */
        fun onTextCommitted(text: String)

        /**
         * 조합 중인 텍스트가 변경되었을 때 (한글 IME)
         *
         * 한글 예시: "ㄱ" → "가" → "갑" (조합 중)
         *
         * @param text 조합 중인 텍스트 (빈 문자열이면 조합 종료)
         */
        fun onComposingText(text: String)

        /**
         * Backspace 키 (커서 앞 삭제)
         */
        fun onBackspace()

        /**
         * Delete 키 (커서 뒤 삭제)
         */
        fun onForwardDelete()

        /**
         * Enter 키
         */
        fun onEnter()

        /**
         * 화살표 키
         *
         * @param direction 이동 방향
         */
        fun onArrowKey(direction: ArrowDirection)
    }

    /**
     * 화살표 키 방향
     */
    enum class ArrowDirection {
        LEFT, RIGHT, UP, DOWN
    }

    companion object {
        private const val TAG = "InvisibleIMEEditText"
    }

    // 리스너 참조 (메모리 누수 방지를 위해 저장)
    private val textWatcher: TextWatcher
    private val keyListener: OnKeyListener

    init {
        setupAppearance()
        setupIME()

        textWatcher = createTextWatcher()
        addTextChangedListener(textWatcher)

        keyListener = createKeyListener()
        setOnKeyListener(keyListener)

        setupFocusListener()
    }

    /**
     * 외관 설정 (투명 EditText)
     *
     * 화면에 보이지 않도록 투명도, 배경, 색상을 설정합니다.
     *
     * Phase 1.5 개선:
     * - 멀티라인 모드로 Enter 키 줄바꿈 지원
     * - 시각적 단일 줄 유지 (setHorizontallyScrolling)
     */
    private fun setupAppearance() {
        // 완전히 투명하게
        alpha = 0f
        background = null
        setTextColor(Color.TRANSPARENT)
        setHintTextColor(Color.TRANSPARENT)

        // 포커스는 받되 터치는 무시
        isFocusableInTouchMode = true
        isFocusable = true
        isClickable = false

        // 멀티라인 모드 (Enter 키 줄바꿈 지원)
        // setSingleLine(true) + maxLines = 1 제거 → Enter가 IME Action으로 트리거되는 문제 해결
        setSingleLine(false)
        // maxLines 명시 제거 (사용자 요청)

        // 시각적 단일 줄 유지 (가로 스크롤)
        // 멀티라인이지만 화면에서는 한 줄처럼 보임 (투명 EditText이므로 실제로는 보이지 않음)
        setHorizontallyScrolling(true)

        // 선택 및 롱 클릭 방지
        isLongClickable = false
        setTextIsSelectable(false)
    }

    /**
     * IME 설정 (한글 입력 최적화 + Enter 키 줄바꿈 지원)
     *
     * Phase 1.5 개선:
     * - IME_FLAG_NO_FULLSCREEN 추가 (가로 모드 전체 화면 방지, dimming 방지)
     * - TYPE_TEXT_FLAG_MULTI_LINE 추가 (Enter 키 줄바꿈)
     * - TYPE_TEXT_FLAG_NO_SUGGESTIONS 제거 (자동완성 유지, 사용자 요청)
     */
    private fun setupIME() {
        // IME 동작 최적화
        // - IME_FLAG_NO_EXTRACT_UI: Extract UI 비활성화 (전체 화면 키보드 모드 방지)
        // - IME_FLAG_NO_FULLSCREEN: 풀스크린 모드 비활성화 (가로 모드에서 화면 회색빛 방지)
        // - IME_ACTION_NONE: IME 액션 없음 (Enter가 줄바꿈으로 동작)
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                     EditorInfo.IME_FLAG_NO_FULLSCREEN or
                     EditorInfo.IME_ACTION_NONE

        // 멀티라인 모드로 Enter 키 줄바꿈 지원
        // TYPE_TEXT_FLAG_NO_SUGGESTIONS 제거: 자동완성 유지 (사용자 요청)
        inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
    }

    /**
     * 포커스 리스너 설정 (투명도 유지)
     */
    private fun setupFocusListener() {
        setOnFocusChangeListener { view, hasFocus ->
            // 포커스 변경 시에도 투명도 강제 유지
            if (view.alpha != 0f) {
                view.alpha = 0f
            }
            // 배경 강제 제거 (안전장치)
            view.background = null
        }
    }

    /**
     * TextWatcher 생성 (옵션 A: 간결한 선택적 삭제 방식)
     *
     * 옵션 A 특징:
     * - afterTextChanged만 사용 (beforeTextChanged, onTextChanged 사용 안 함)
     * - composing 시작 위치를 기준으로 확정 텍스트와 조합 텍스트 분리
     * - editable.delete(0, composingStart)로 선택적 삭제
     * - isEmpty() 체크로 재귀 방지
     */
    private fun createTextWatcher() = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            // 사용 안 함
        }

        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            // 사용 안 함
        }

        override fun afterTextChanged(s: Editable?) {
            s?.let { editable ->
                // composing 시작 위치 (composing 없으면 editable.length)
                val composingStart = getComposingStart(editable)
                Log.d(TAG, "afterTextChanged: editable='$editable', composingStart=$composingStart")

                // composing 텍스트 콜백 (조합 중일 때만)
                val composingText = extractComposingText(editable)
                if (composingText != null && composingText.isNotEmpty()) {
                    Log.d(TAG, "composing text: '$composingText'")
                    callbacks.onComposingText(composingText)
                } else {
                    // composing 종료 시 명시적으로 빈 문자열 전달
                    Log.d(TAG, "composing text cleared (empty string)")
                    callbacks.onComposingText("")
                }

                // 확정된 텍스트 처리 (0부터 composingStart까지)
                if (composingStart > 0) {
                    val committedText = editable.subSequence(0, composingStart).toString()
                    Log.d(TAG, "committed text: '$committedText' (deleting 0..$composingStart)")
                    callbacks.onTextCommitted(committedText)
                    editable.delete(0, composingStart)
                }
            }
        }
    }

    /**
     * KeyListener 생성 (특수 키 처리)
     */
    private fun createKeyListener() = OnKeyListener { _, keyCode, event ->
        if (event.action != KeyEvent.ACTION_DOWN) return@OnKeyListener false

        when (keyCode) {
            KeyEvent.KEYCODE_DEL -> {
                // Backspace: Composing 중이면 EditText가 처리, 아니면 콜백 호출
                val currentText = text
                if (currentText == null || !currentText.isComposing()) {
                    callbacks.onBackspace()
                    true
                } else {
                    false  // EditText가 처리하도록 함
                }
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                callbacks.onForwardDelete()
                true
            }
            KeyEvent.KEYCODE_ENTER -> {
                callbacks.onEnter()
                maintainInvisibility()  // Enter 후 투명도 복원
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                callbacks.onArrowKey(ArrowDirection.LEFT)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                callbacks.onArrowKey(ArrowDirection.RIGHT)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                callbacks.onArrowKey(ArrowDirection.UP)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                callbacks.onArrowKey(ArrowDirection.DOWN)
                true
            }
            else -> false
        }
    }

    /**
     * composing이 시작되는 위치를 반환합니다.
     * composing이 없으면 editable.length를 반환합니다.
     *
     * @param text EditText 텍스트
     * @return composing 시작 위치 (composing 없으면 text.length)
     */
    private fun getComposingStart(text: CharSequence): Int {
        if (text !is Spannable) return text.length

        val start = BaseInputConnection.getComposingSpanStart(text)
        val end = BaseInputConnection.getComposingSpanEnd(text)

        // composing이 유효하면 시작 위치, 아니면 텍스트 끝
        return if (start >= 0 && end > start) start else text.length
    }

    /**
     * Composing 텍스트 추출 (한글 조합 중인 텍스트)
     *
     * @param text EditText 텍스트
     * @return 조합 중인 텍스트, 없으면 null
     */
    private fun extractComposingText(text: CharSequence): String? {
        if (text !is Spannable) return null

        val start = BaseInputConnection.getComposingSpanStart(text)
        val end = BaseInputConnection.getComposingSpanEnd(text)

        return if (start >= 0 && end >= 0) {
            text.subSequence(start, end).toString()
        } else {
            null
        }
    }

    /**
     * Composing 상태 확인
     */
    private fun CharSequence.isComposing(): Boolean {
        if (this !is Spannable) return false
        val start = BaseInputConnection.getComposingSpanStart(this)
        return start >= 0
    }

    /**
     * 투명도 유지 (Enter 키 후 복원)
     *
     * Enter 키 입력 후 EditText가 보이는 문제를 방지하기 위해
     * 투명도와 배경을 강제로 복원합니다.
     */
    private fun maintainInvisibility() {
        post {
            // VISIBLE 유지 (포커스를 받으려면 VISIBLE이어야 함)
            if (visibility != View.VISIBLE) {
                visibility = View.VISIBLE
            }
            // 투명도 강제 설정
            if (alpha != 0f) {
                alpha = 0f
            }
            // 배경 제거
            if (background != null) {
                background = null
            }
            // 포커스 복원
            requestFocus()
            postDelayed({
                if (!hasFocus()) {
                    requestFocus()
                }
            }, 50)
        }
    }

    /**
     * 리소스 정리 (메모리 누수 방지)
     *
     * Activity의 onDestroy()에서 호출하여 리스너를 해제합니다.
     */
    fun cleanup() {
        removeTextChangedListener(textWatcher)
        setOnKeyListener(null)
        setOnFocusChangeListener(null)
    }
}
