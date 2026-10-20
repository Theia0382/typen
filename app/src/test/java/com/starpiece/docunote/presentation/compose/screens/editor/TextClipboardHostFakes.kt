package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementClipMarker

/**
 * [TextClipboardHost] fail-fast fake — 테스트 하네스의 기본값.
 *
 * `cut`/`copy`/`paste`/`delete` 호출은 즉시 실패한다 — 클립보드 액션을 관측하지 않는 테스트는
 * 액션이 호출될 일이 없어 그대로 통과하고, 어떤 테스트가 실수로 메뉴 tap 을 흘리면 조용한
 * 축퇴 대신 큰 실패로 provide 누락 또는 결선 오류를 알린다. `canPaste()` 는 예외적으로
 * `false` 를 반환한다 — `remember` 로 첫 composition 에서도 평가되는 소비 지점이 있어 throw
 * 하면 전 호스팅이 깨진다.
 */
internal object FailingTextClipboardHost : TextClipboardHost {
    override fun cut(editorViewModel: EditorViewModel): Nothing =
        error("TextClipboardHost 액션이 호출됐다 — 클립보드 액션을 관측하는 테스트는 RecordingTextClipboardHost 를 hostEditor 에 넘겨라")

    override fun copy(editorViewModel: EditorViewModel): Nothing =
        error("TextClipboardHost 액션이 호출됐다 — 클립보드 액션을 관측하는 테스트는 RecordingTextClipboardHost 를 hostEditor 에 넘겨라")

    override fun paste(editorViewModel: EditorViewModel): Nothing =
        error("TextClipboardHost 액션이 호출됐다 — 클립보드 액션을 관측하는 테스트는 RecordingTextClipboardHost 를 hostEditor 에 넘겨라")

    override fun delete(editorViewModel: EditorViewModel): Nothing =
        error("TextClipboardHost 액션이 호출됐다 — 클립보드 액션을 관측하는 테스트는 RecordingTextClipboardHost 를 hostEditor 에 넘겨라")

    override fun canPaste(): Boolean = false
}

/**
 * [TextClipboardHost] 호출 계수 기록 fake — F1 AC2 종단 가드가 액션 dispatch 여부·인자를
 * 직접 관측하는 데 쓴다.
 */
internal class RecordingTextClipboardHost : TextClipboardHost {
    var cutCalls: Int = 0
        private set
    var copyCalls: Int = 0
        private set
    var pasteCalls: Int = 0
        private set
    var deleteCalls: Int = 0
        private set
    var canPasteCalls: Int = 0
        private set
    var lastViewModel: EditorViewModel? = null
        private set
    var canPasteResult: Boolean = true

    override fun cut(editorViewModel: EditorViewModel) {
        cutCalls++
        lastViewModel = editorViewModel
    }

    override fun copy(editorViewModel: EditorViewModel) {
        copyCalls++
        lastViewModel = editorViewModel
    }

    override fun paste(editorViewModel: EditorViewModel) {
        pasteCalls++
        lastViewModel = editorViewModel
    }

    override fun delete(editorViewModel: EditorViewModel) {
        deleteCalls++
        lastViewModel = editorViewModel
    }

    override fun canPaste(): Boolean {
        canPasteCalls++
        return canPasteResult
    }
}

/**
 * [ElementClipMarker] 무동작 fake — 편집 호스트를 띄우는 테스트 하네스의 기본값. 표지가 없으므로(최신 클립 아님) 묶음 붙여넣기
 * 경로는 열리지 않는다.
 */
internal object InertElementClipMarker : ElementClipMarker {
    override fun write(token: String) = Unit
    override fun latestToken(): String? = null
}
