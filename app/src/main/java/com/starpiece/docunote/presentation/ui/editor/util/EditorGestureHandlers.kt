package com.starpiece.docunote.presentation.ui.editor.util

import android.util.Log
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.application.viewmodel.CursorViewModel

/**
 * Editor Gesture Handlers - 공용 제스처 처리 함수 (DOCUNOTE-88 Stage 25, DOCUNOTE-74 Stage 8-1)
 *
 * 책임:
 * - 텍스트 레이어와 손글씨 레이어에서 공통으로 사용하는 제스처 처리 로직 제공
 * - DRY 원칙 준수: 중복 코드 제거
 * - SRP 원칙 준수: 제스처 처리 로직만 담당
 *
 * Architecture:
 * - Presentation Layer의 유틸리티 함수
 * - CursorViewModel과 EditorViewModel에 대한 의존성 가짐 (Stage 8-1)
 * - MVVM 패턴 유지 (View → ViewModel → Domain)
 * - Stage 8-1: 커서 이동을 CursorViewModel으로 분리
 *
 * Stage 25 Implementation:
 * - handleTap(): 공용 Tap 제스처 처리
 *   - 커서 이동 (setCursorByScreenTouch)
 *   - IME 활성화 (focusRequester.requestFocus)
 *   - Context Menu 숨김 (hideContextMenu)
 *
 * Stage 8-1 Implementation:
 * - handleTap(): CursorViewModel 사용으로 마이그레이션
 *   - EditorViewModel에서 커서 이동 책임 제거
 *   - CursorViewModel.setCursorByScreenTouch() 호출
 *
 * Usage:
 * ```kotlin
 * // UnifiedGestureLayer의 onTextTap 콜백에서 호출
 * EditorGestureHandlers.handleTap(offset, cursorViewModel, focusRequester)
 *
 * // HandwritingInput 모드의 Tap 처리
 * EditorGestureHandlers.handleTap(offset, cursorViewModel, focusRequester)
 * ```
 */
object EditorGestureHandlers {

    /**
     * Tap 제스처 처리 (공용 로직)
     *
     * 처리 흐름:
     * 1. 터치 위치로 커서 이동 (CursorViewModel.setCursorByScreenTouch)
     * 2. BasicTextField focus 요청 (IME 활성화)
     *
     * Design Rationale:
     * - UnifiedGestureLayer의 onTextTap과 HandwritingInput 모드에서 동일한 Tap 동작 필요
     * - 중복 코드 제거 (DRY 원칙)
     * - 한 곳에서 Tap 로직 관리 → 유지보수 용이
     * - Stage 8-1: 커서 이동을 CursorViewModel으로 분리
     *
     * Note:
     * - Context Menu 숨김은 커서 이동 시 SelectionManager에서 자동 처리
     * - 선택 영역 해제 시 Context Menu가 자동으로 사라짐
     *
     * @param offset 터치 위치 (화면 좌표)
     * @param cursorViewModel Cursor ViewModel (커서 이동)
     * @param editorViewModel Editor ViewModel (viewport 관리)
     * @param focusRequester BasicTextField FocusRequester (IME 활성화)
     */
    fun handleTap(
        offset: Offset,
        cursorViewModel: CursorViewModel,
        focusRequester: FocusRequester
    ) {
        if (BuildConfig.DEBUG) {
            Log.d("EditorGestureHandlers", "[DOCUNOTE-74 Stage 8-3] handleTap at offset=$offset")
        }

        // 1. 터치 위치 → 커서 이동 (Stage 8-1: CursorViewModel 사용)
        // DOCUNOTE-74 Stage 8-4: EditorViewModel 제거, 기본 ViewportState 전달
        // Note: Phase 3에서 ViewportState 통합 시 실제 viewport와 dpi 값으로 업데이트 필요
        val defaultViewport = Rectangle2D(left = 0f, top = 0f, right = 1080f, bottom = 1920f)
        cursorViewModel.setCursorByScreenTouch(
            screenX = offset.x,
            screenY = offset.y,
            viewportState = ViewportState(viewport = defaultViewport, dpi = 160f)
        )

        // 2. BasicTextField focus 요청 (IME 활성화)
        focusRequester.requestFocus()

        if (BuildConfig.DEBUG) {
            Log.d("EditorGestureHandlers", "[DOCUNOTE-74 Stage 8-4] Cursor moved and IME activated")
        }
    }
}
