package com.starpiece.docunote.presentation.ui.init

import com.starpiece.docunote.presentation.ui.view.MainEditorView
import com.starpiece.docunote.presentation.ui.view.PageThumbnailPanel
import com.starpiece.docunote.presentation.ui.view.EditorToolbar
import com.starpiece.docunote.presentation.ui.view.StatusBar
import com.starpiece.docunote.presentation.ui.view.ToolbarPanel

/**
 * EditorActivity의 View 컴포넌트 집합
 *
 * MVP Phase 1: 핵심 View들만 존재
 * - MainEditorView: 중앙 편집 영역
 * - ToolbarPanel: 우측 도구 패널 (HOME 탭만 활성화)
 * - PageThumbnailPanel, EditorToolbar, StatusBar: visibility="gone" 상태
 *
 * Phase 2 확장 계획:
 * - PageThumbnailPanel 활성화 (페이지 썸네일 목록)
 * - EditorToolbar 활성화 (Undo/Redo, 줌 컨트롤)
 * - StatusBar 활성화 (페이지 정보, 단어 수, 커서 위치)
 *
 * ComponentInitializer 패턴의 일부로서 UI 컴포넌트를 구조화된 방식으로 관리합니다.
 */
data class EditorViews(
    val mainEditorView: MainEditorView,
    val toolbarPanel: ToolbarPanel,
    val pageThumbnailPanel: PageThumbnailPanel,
    val editorToolbar: EditorToolbar,
    val statusBar: StatusBar
)
