package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 레이아웃 설정 ViewModel (DOCUNOTE-117 Stage 3)
 *
 * Section 수준 레이아웃 속성(용지 크기, 여백, 방향)을 전담 관리합니다.
 * SRP 원칙에 따라 기존 ViewModel(FormattingViewModel, DocumentManager 등)과 책임을 분리합니다.
 *
 * ## 책임:
 * - PageSettings 상태 관리 (StateFlow)
 * - 용지 크기 변경 (PageSizePreset 적용)
 * - 여백 변경 (MarginPreset 적용, 개별 여백 변경)
 * - 페이지 방향 변경 (Portrait/Landscape)
 * - LayoutEngine.calculateLayout() 재호출 트리거
 *
 * ## 데이터 흐름:
 * ```
 * LayoutTab (UI) → onPageSettingsChanged → LayoutViewModel.updatePageSettings()
 *   → document.sections[i].pageSettings = newSettings
 *   → layoutEngine.calculateLayout(document)
 *   → pageSettingsState 업데이트
 *   → onLayoutChanged 콜백 (렌더링 트리거)
 * ```
 *
 * ## 패턴 참조:
 * - HandwritingViewModel: ViewModel() 직접 상속, EditorScreen에서 remember 생성
 * - FormattingViewModel: textEditorEngine + layoutEngine 주입, calculateLayout 호출
 *
 * @property textEditorEngine 텍스트 편집 엔진 (Document 접근)
 * @property layoutEngine 레이아웃 엔진 (레이아웃 재계산)
 * @property onLayoutChanged 레이아웃 변경 후 렌더링 트리거 콜백
 */
class LayoutViewModel(
    private val textEditorEngine: TextEditorEngine,
    private val layoutEngine: LayoutEngine,
    private val onLayoutChanged: () -> Unit = {}
) : ViewModel() {

    companion object {
        private const val TAG = "LayoutViewModel"
    }

    /**
     * 현재 PageSettings 상태
     *
     * Document의 첫 번째 Section의 pageSettings를 초기값으로 사용합니다.
     * 단일 Section 전제 (MVP 제약).
     */
    private val _pageSettingsState = MutableStateFlow(
        textEditorEngine.getDocument().sections.firstOrNull()?.pageSettings
            ?: PageSettings()
    )
    val pageSettingsState: StateFlow<PageSettings> = _pageSettingsState.asStateFlow()

    /**
     * PageSettings 업데이트
     *
     * 1. Document의 모든 Section에 동일한 PageSettings 적용 (MVP: 단일 Section)
     * 2. LayoutEngine.calculateLayout() 재호출
     * 3. StateFlow 업데이트
     * 4. 렌더링 트리거 콜백 호출
     *
     * @param newSettings 새 PageSettings
     */
    fun updatePageSettings(newSettings: PageSettings) {
        viewModelScope.launch {
            try {
                val document = textEditorEngine.getDocument()

                // 1. 모든 Section에 PageSettings 적용
                document.sections.forEach { section ->
                    section.pageSettings = newSettings
                }

                // 2. 레이아웃 재계산
                layoutEngine.calculateLayout(document)

                // 3. StateFlow 업데이트
                _pageSettingsState.value = newSettings

                // 4. 렌더링 트리거
                onLayoutChanged()

                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "PageSettings updated: preset=${newSettings.preset}, " +
                        "orientation=${newSettings.orientation}, " +
                        "size=${newSettings.pageWidth}x${newSettings.pageHeight} EMU, " +
                        "margins=T${newSettings.marginTop}/B${newSettings.marginBottom}/" +
                        "L${newSettings.marginLeft}/R${newSettings.marginRight} EMU")
                }
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.e(TAG, "Failed to update PageSettings", e)
                }
            }
        }
    }

    /**
     * 문서 변경 후 상태 동기화
     *
     * 문서 로드 등으로 Document가 교체된 경우,
     * 현재 Document의 PageSettings로 StateFlow를 갱신합니다.
     */
    fun syncWithDocument() {
        val currentSettings = textEditorEngine.getDocument().sections.firstOrNull()?.pageSettings
            ?: PageSettings()
        _pageSettingsState.value = currentSettings

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Synced with document: preset=${currentSettings.preset}")
        }
    }
}
