package com.starpiece.docunote.presentation.ui.input

import android.view.View

/**
 * 텍스트 입력 View 제공자 인터페이스
 *
 * Android 플랫폼 의존성을 추상화하여 InputHandlerManager와 TextInputHandler가
 * Activity에 직접 의존하지 않도록 합니다.
 *
 * 책임:
 * - InvisibleIMEEditText View 생성
 * - View를 Activity의 레이아웃에 추가/제거
 * - IME 이벤트 콜백 연결
 *
 * 구현:
 * - EditorActivity가 구현
 * - EditorViewModelFactory에서 ViewModel 생성 시 주입
 *
 * Clean Architecture 준수:
 * - Presentation Layer 인터페이스
 * - ViewModel은 인터페이스에만 의존
 * - Activity가 구현체 제공
 *
 * Phase 2 재설계 배경:
 * - 기존: InputHandlerManager가 Context, ViewGroup 직접 의존
 * - 개선: 인터페이스 추상화로 의존성 역전
 * - 효과: ViewModel이 InputHandlerManager를 소유 가능, 테스트 가능성 향상
 */
interface TextInputViewProvider {

    /**
     * IME 입력 View 생성
     *
     * InvisibleIMEEditText를 생성하고 초기화합니다.
     * 생성된 View는 addInputView()를 통해 레이아웃에 추가됩니다.
     *
     * @param callbacks IME 이벤트 콜백
     * @return 생성된 IME 입력 View
     */
    fun createInputView(callbacks: InvisibleIMEEditText.IMECallbacks): View

    /**
     * IME 입력 View를 레이아웃에 추가
     *
     * rootLayout에 View를 추가하고 Z-index를 설정합니다.
     *
     * @param view 추가할 View (createInputView()로 생성)
     */
    fun addInputView(view: View)

    /**
     * IME 입력 View를 레이아웃에서 제거
     *
     * @param view 제거할 View
     */
    fun removeInputView(view: View)
}
