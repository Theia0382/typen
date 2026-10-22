package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementClipMarker

/**
 * `EditorScreenHost` 가 텍스트 클립보드 액션(Cut/Copy/Paste/Delete + 붙여넣기 활성 술어)을
 * 라우팅하는 대상 계약.
 *
 * 편집 화면은 이 계약만 알고 Activity 타입도 구현 클래스도 알지 않는다(ADR-0074). 네 액션은 편집
 * 상태 보유자([EditorViewModel])를 인자로 받아 그 위에서 dispatch 하고, 붙여넣기 가능 여부만 무인자다.
 * 프로덕션 구현은 [SystemTextClipboardHost] 다.
 *
 * editor Spec §24.4 참조.
 */
internal interface TextClipboardHost {
    fun cut(editorViewModel: EditorViewModel)
    fun copy(editorViewModel: EditorViewModel)
    fun paste(editorViewModel: EditorViewModel)
    fun delete(editorViewModel: EditorViewModel)
    fun canPaste(): Boolean
}

/**
 * [TextClipboardHost] 의 provide 지점 — `MainActivity.setContent` 가 프로덕션 구현을,
 * 테스트 하네스가 fake 구현을 provide 한다.
 *
 * `EditorScreenHost` 를 호스팅하는 모든 사이트(프로덕션 `MainActivity.setContent` · 테스트
 * 하네스)는 provide 의무를 진다.
 *
 * 기본값이 no-op 이 아니라 [error] 인 이유: provide 를 빠뜨린 채 `EditorScreenHost` 를
 * 호스팅하면 클립보드 액션이 조용히 아무 일도 하지 않는 축퇴 대신, composition 시점에 즉시
 * 실패해 provide 누락을 드러낸다. 값이 세션 중 바뀌지 않으므로 `static` 을 쓴다.
 */
internal val LocalTextClipboardHost: ProvidableCompositionLocal<TextClipboardHost> =
    staticCompositionLocalOf {
        error(
            "LocalTextClipboardHost 가 provide 되지 않았다 — MainActivity.setContent(프로덕션) " +
                "또는 테스트 호스팅이 provide 해야 한다"
        )
    }

/**
 * element 묶음 복사의 시스템 클립보드 표지([ElementClipMarker]) provide 지점 — `MainActivity.setContent` 가 [LocalTextClipboardHost] 와
 * **같은 인스턴스**(시스템 클립보드 접근 한 곳)를, 테스트 하네스가 fake 를 provide 한다. 기본값은 [LocalTextClipboardHost] 와 같은
 * 이유로 [error] 다 — provide 를 빠뜨리면 묶음 붙여넣기가 조용히 꺼지는 대신 composition 시점에 실패한다.
 */
internal val LocalElementClipMarker: ProvidableCompositionLocal<ElementClipMarker> =
    staticCompositionLocalOf {
        error(
            "LocalElementClipMarker 가 provide 되지 않았다 — MainActivity.setContent(프로덕션) " +
                "또는 테스트 호스팅이 provide 해야 한다"
        )
    }
