package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import com.starpiece.docunote.application.viewmodel.EditorViewModel

/**
 * `EditorScreenHost` 가 텍스트 클립보드 액션(Cut/Copy/Paste/Delete + 붙여넣기 활성 술어)을
 * 라우팅하는 대상 계약.
 *
 * `EditorScreenHost` 가 `context as? MainActivity` 캐스트로 구체 Activity 에 직접 의존하던
 * 경로를 제거하기 위한 seam 이다 — Activity 를 값이 아니라 [EditorViewModel] 을 인자로 받는
 * 형태로 유지하는 이유는 Cut/Copy/Paste/Delete/canPaste helper 본체를 `MainActivity` 에
 * 무변경으로 남기고, 이 인터페이스는 그 5개 helper 로만 위임하는 얇은 라우팅 계층이기
 * 때문이다.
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
