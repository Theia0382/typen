package com.starpiece.docunote.presentation.view

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel

/**
 * 우측 도구 패널 (MVP Phase 1: HOME 탭만)
 *
 * 책임:
 * - 탭 UI 관리 (HOME, INSERT, LAYOUT)
 * - 탭 전환 처리
 * - 현재 탭에 따른 도구 UI 표시
 *
 * MVP Phase 1 간소화:
 * - HOME 탭만 구현 (텍스트 서식 도구)
 * - INSERT, LAYOUT 탭은 비활성 상태 (Phase 2)
 *
 * Phase 2 확장:
 * - INSERT 탭 (도형, 이미지, 수식)
 * - LAYOUT 탭 (페이지 설정, 여백)
 * - 탭별 상태 저장
 *
 * Phase 3 개선 (DOCUNOTE-64 Stage 2):
 * - RenderingViewModel 직접 주입으로 ISP 준수
 * - DrawTabView는 RenderingViewModel 사용 (완료)
 * - HomeTabView는 EditorViewModel 유지 (Stage 3에서 FormattingViewModel로 변경 예정)
 * - 필요한 메서드만 사용 (setInputMode, setPenConfig, setStylusOnlyMode)
 *
 * 과도기 상태 (Stage 2-3):
 * - 두 개의 ViewModel을 받음 (EditorViewModel, RenderingViewModel)
 * - Stage 3 완료 후 EditorViewModel 제거 예정
 *
 * 사용 예시:
 * ```kotlin
 * val toolbarPanel = ToolbarPanel(panelView, viewModel, renderingViewModel)
 * toolbarPanel.setupTabs()
 * ```
 *
 * @property panelView 패널 ViewGroup (R.id.toolbar_panel)
 * @property editorViewModel 편집 ViewModel (HomeTabView용, Stage 3에서 제거 예정)
 * @property renderingViewModel 렌더링 ViewModel (DrawTabView용, 입력 모드 및 펜 설정 관리)
 */
class ToolbarPanel(
    private val panelView: ViewGroup,
    @Deprecated("Stage 3에서 제거 예정 - HomeTabView를 FormattingViewModel로 마이그레이션 후 삭제")
    private val editorViewModel: EditorViewModel,
    private val renderingViewModel: RenderingViewModel
) {

    // 탭 버튼
    private lateinit var btnHomeTab: Button
    private lateinit var btnInsertTab: Button
    private lateinit var btnDrawTab: Button
    private lateinit var btnLayoutTab: Button

    // 탭 컨텐츠
    private lateinit var homeTabView: HomeTabView
    private lateinit var drawTabView: DrawTabView
    private lateinit var homeTabContent: ViewGroup
    private lateinit var insertTabContent: ViewGroup
    private lateinit var drawTabContent: ViewGroup
    private lateinit var layoutTabContent: ViewGroup

    // 현재 활성 탭
    private var currentTab: ToolbarTab = ToolbarTab.HOME

    /**
     * 탭 설정
     *
     * 레이아웃에서 탭 버튼과 컨텐츠를 찾아서 초기화합니다.
     */
    fun setupTabs() {
        // 탭 버튼 찾기
        btnHomeTab = panelView.findViewById(R.id.tab_home_button)
        btnInsertTab = panelView.findViewById(R.id.tab_insert_button)
        btnDrawTab = panelView.findViewById(R.id.tab_draw_button)
        btnLayoutTab = panelView.findViewById(R.id.tab_layout_button)

        // 탭 컨텐츠 찾기
        homeTabContent = panelView.findViewById(R.id.tab_home_content)
        insertTabContent = panelView.findViewById(R.id.tab_insert_content)
        drawTabContent = panelView.findViewById(R.id.tab_draw_content)
        layoutTabContent = panelView.findViewById(R.id.tab_layout_content)

        // HOME 탭 뷰 초기화
        // Note: Stage 3에서 FormattingViewModel로 변경 예정
        homeTabView = HomeTabView(homeTabContent, editorViewModel)
        homeTabView.setup()

        // DRAW 탭 뷰 초기화 (MVP Phase 2)
        // Phase 3 Stage 2: RenderingViewModel의 메서드 직접 사용 (ISP 준수)
        drawTabView = DrawTabView(
            tabContentView = drawTabContent,
            onInputModeChanged = { mode -> renderingViewModel.setInputMode(mode) },
            onPenConfigChanged = { penConfig -> renderingViewModel.setPenConfig(penConfig) },
            onUndoClicked = { /* TODO: Implement undo for handwriting */ },
            onRedoClicked = { /* TODO: Implement redo for handwriting */ },
            onStylusOnlyModeChanged = { enabled -> renderingViewModel.setStylusOnlyMode(enabled) }
        )
        drawTabView.setup()

        // 탭 버튼 클릭 리스너 설정
        btnHomeTab.setOnClickListener { switchTab(ToolbarTab.HOME) }
        btnInsertTab.setOnClickListener { switchTab(ToolbarTab.INSERT) }
        btnDrawTab.setOnClickListener { switchTab(ToolbarTab.DRAW) }
        btnLayoutTab.setOnClickListener { switchTab(ToolbarTab.LAYOUT) }

        // 초기 탭 표시
        switchTab(ToolbarTab.HOME)
    }

    /**
     * 탭 전환
     *
     * @param tab 전환할 탭
     */
    fun switchTab(tab: ToolbarTab) {
        if (!tab.isEnabled) {
            // Phase 2: 비활성 탭 클릭 시 무시
            return
        }

        currentTab = tab

        // 모든 탭 컨텐츠 숨기기
        hideTab(ToolbarTab.HOME)
        hideTab(ToolbarTab.INSERT)
        hideTab(ToolbarTab.DRAW)
        hideTab(ToolbarTab.LAYOUT)

        // 선택된 탭 표시
        showTab(tab)

        // 탭 버튼 상태 업데이트
        updateTabButtonStates()
    }

    /**
     * 탭 표시
     *
     * @param tab 표시할 탭
     */
    fun showTab(tab: ToolbarTab) {
        when (tab) {
            ToolbarTab.HOME -> homeTabContent.visibility = View.VISIBLE
            ToolbarTab.INSERT -> insertTabContent.visibility = View.VISIBLE
            ToolbarTab.DRAW -> drawTabContent.visibility = View.VISIBLE
            ToolbarTab.LAYOUT -> layoutTabContent.visibility = View.VISIBLE
        }
    }

    /**
     * 탭 숨기기
     *
     * @param tab 숨길 탭
     */
    fun hideTab(tab: ToolbarTab) {
        when (tab) {
            ToolbarTab.HOME -> homeTabContent.visibility = View.GONE
            ToolbarTab.INSERT -> insertTabContent.visibility = View.GONE
            ToolbarTab.DRAW -> drawTabContent.visibility = View.GONE
            ToolbarTab.LAYOUT -> layoutTabContent.visibility = View.GONE
        }
    }

    /**
     * 탭 버튼 상태 업데이트
     *
     * 현재 활성 탭의 버튼을 강조 표시합니다.
     */
    private fun updateTabButtonStates() {
        setTabButtonState(btnHomeTab, currentTab == ToolbarTab.HOME)
        setTabButtonState(btnInsertTab, currentTab == ToolbarTab.INSERT)
        setTabButtonState(btnDrawTab, currentTab == ToolbarTab.DRAW)
        setTabButtonState(btnLayoutTab, currentTab == ToolbarTab.LAYOUT)
    }

    /**
     * 탭 버튼의 상태를 설정합니다.
     *
     * 활성/비활성 상태에 따라 텍스트 색상과 배경색을 변경합니다.
     *
     * @param button 대상 버튼
     * @param isActive 활성 상태 여부
     */
    private fun setTabButtonState(button: Button, isActive: Boolean) {
        val context = panelView.context
        if (isActive) {
            button.setTextColor(context.getColor(R.color.accent_blue))
            button.setBackgroundColor(context.getColor(R.color.background_white))
        } else {
            button.setTextColor(context.getColor(R.color.text_secondary))
            button.setBackgroundColor(context.getColor(android.R.color.transparent))
        }
    }

    /**
     * 서식 상태 업데이트 (HOME 탭)
     *
     * ViewModel의 서식 상태가 변경될 때 호출됩니다.
     *
     * @param format 현재 서식 상태
     */
    fun updateFormatState(format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat) {
        homeTabView.updateFormatState(format)
    }

    /**
     * 정렬 상태 업데이트 (HOME 탭)
     *
     * ViewModel의 정렬 상태가 변경될 때 호출됩니다.
     *
     * @param alignment 현재 정렬 상태
     */
    fun updateAlignmentState(alignment: com.starpiece.docunote.domain.document.model.TextAlignment) {
        homeTabView.updateAlignmentState(alignment)
    }
}

/**
 * 툴바 탭 열거형
 *
 * MVP Phase 1: HOME만 활성화
 * MVP Phase 2: DRAW 활성화 (Handwriting Module)
 * Phase 3: INSERT, LAYOUT 활성화
 */
enum class ToolbarTab(val isEnabled: Boolean) {
    HOME(true),
    INSERT(false), // Phase 3에서 활성화
    DRAW(true),    // MVP Phase 2 - 손글씨 모듈
    LAYOUT(false)  // Phase 3에서 활성화
}
