package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.TextFormatToggle
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.application.viewmodel.element.LassoKind

private const val TAG = "ToolbarPanel"

/**
 * [PageSizePreset]? Custom Saver — `name` 문자열 왕복. `EditorScreen.kt` 의
 * `MarginPresetSaver`/`PageIdSaver` 와 동형의 file-private sibling — 도메인 enum 이 Compose
 * Saveable runtime 에 의존하지 않는다.
 */
private val PageSizePresetSaver = Saver<PageSizePreset?, String>(
    save = { it?.name },
    restore = { saved -> PageSizePreset.entries.firstOrNull { it.name == saved } }
)

/**
 * 상단 도구 모음 패널.
 *
 * ## State Hoisting
 *
 * **InputMode Parameter**:
 * - currentInputMode: EditorScreen에서 명시적으로 전달 (Required)
 * - DrawTab에 전달하여 스위치 UI 상태 반영
 *
 * **Design Pattern**:
 * - Unidirectional Data Flow (UDF): State down, Events up
 * - ViewModel 에 의존하지 않는다 — 표시 상태는 전부 파라미터로 받는다
 * - Compose Best Practice: UI 컴포넌트는 State를 소유하지 않음
 *
 * ## 책임
 *
 * - 4개 탭 UI (HOME, DRAW, INSERT, LAYOUT)
 * - 탭별 도구 컨텐츠 표시
 * - 파라미터로 받은 서식 · 입력 모드 · 펜 · 도형 · 이미지 · 페이지 설정 상태 반영
 * - 사용자 액션을 Callback으로 전달 (onFormatToggled, onShapeTypeChanged 등)
 *
 * ## Recomposition Optimization
 *
 * - 탭 전환 시 선택된 탭 컨텐츠만 recomposition
 * - composition 에는 선택된 탭 하나만 있어 formattingState 등 파라미터가 바뀌어도 그 탭만
 *   recomposition 된다 — 탭 Composable 은 받은 파라미터가 직전과 같으면 skip 된다
 *
 * @param formattingState 서식 상태 (HOME 탭용)
 * @param currentInputMode 현재 입력 모드 (EditorScreen에서 전달, Required)
 * @param currentPenConfig 현재 펜 설정 (DRAW 탭 UI용)
 * @param onFormatToggled 서식 토글 콜백 (HOME 탭) — (토글, 적용할 값)
 * @param onFontSizeChanged 폰트 크기 변경 콜백
 * @param onAlignmentChanged 정렬 변경 콜백
 * @param onLineSpacingChanged 줄 간격 변경 콜백 (배수)
 * @param onColorSelected 텍스트 색상 선택 콜백
 * @param onPenConfigChanged 펜 설정 변경 콜백 (DRAW 탭)
 * @param selectedShapeType effective 도형 타입 (INSERT 탭용) — 도형 선택 중이면 선택
 *   element 의 shapeType, 비선택이면 다음-그리기 도구 타입 (EditorScreen 이 derive)
 * @param currentShapeStyle effective 도형 스타일 (INSERT 탭용) — 도형 선택 중이면 선택
 *   element 의 style, 비선택이면 다음-그리기 기본 스타일 (EditorScreen 이 derive,
 *   InsertTab 표시값 + with* builder base 로 사용)
 * @param onShapeTypeChanged 도형 타입 변경 콜백 (INSERT 탭용)
 * @param onShapeStyleChanged 도형 스타일 변경 콜백 (INSERT 탭용)
 * @param selectedImageStyle 선택 Image 의 스타일 (INSERT 탭용) — non-null 이면 Image 선택 중
 *   (선택 element 의 style 이 패널 표시값 + with* builder base), null 이면 Image 비선택
 *   (EditorScreen 이 derive)
 * @param onImageStyleChanged Image 스타일 변경 콜백 (INSERT 탭용)
 * @param cropActive 선택 Image 의 crop 편집 mode 활성 여부 (INSERT 탭용 crop 토글 표시)
 * @param onEnterCrop crop 편집 진입 콜백 (INSERT 탭용)
 * @param onCommitCrop crop 편집 종료·커밋 콜백 (INSERT 탭용)
 * @param onImageInsertRequested 이미지 삽입 요청 콜백 (INSERT 탭용)
 * @param onFormulaInsertRequested "수식 넣기" 요청 콜백 (INSERT 탭용)
 * @param onPageInsertRequested 새 페이지 삽입 요청 콜백 (INSERT 탭용)
 * @param onPageDeleteRequested 페이지 삭제 요청 콜백 (INSERT 탭용)
 * @param canDeleteCurrentPage 페이지 삭제 버튼 활성 여부 (INSERT 탭용, VM 파생 상태 단순 중계)
 * @param enabledReorders 선택 도형/이미지가 겹침 층 안에서 지금 받을 수 있는 [OverlayReorder]
 *   집합 (INSERT 탭용) — `null` 이면 INSERT "순서" 섹션 자체가 노출되지 않는다
 *   (EditorScreen 이 도형/이미지 두 VM 의 활성 집합을 병합해 파생)
 * @param onReorder 순서 조정 버튼 tap 콜백 (INSERT 탭용) — 선택된 [OverlayReorder] 전달
 * @param currentPageSettings 현재 페이지 설정 (LAYOUT 탭용)
 * @param onPageSettingsChanged 페이지 설정 변경 콜백 (LAYOUT 탭용)
 * @param ownerPageId 현재 표시 대상 [PageSettings] 의 소유 [PageId](LAYOUT 탭용) — 용지
 *   프리셋 명시 상태(본문의 `selectedPageSizePreset` 지역 상태, one-shot) 의 리셋 키 중
 *   하나. `null` 은 미주입(리셋 판정에서 owner 전환으로 보지 않는다).
 * @param selectedMarginPreset 여백 프리셋 명시 상태 (LAYOUT 탭용) — [LayoutTab] 파라미터
 *   단순 중계. `null` 은 명시 의도 미주입(파생 판정만 사용)
 * @param onMarginPresetSelected 여백 프리셋 선택 콜백 (LAYOUT 탭용) — [LayoutTab] 파라미터
 *   단순 중계
 * @param onFocusClaimChanged 편집형 필드(사용자 정의 여백·용지 mm — [LayoutTab], 줄 간격 칸 — [HomeTab])의 양보(claim)와
 *   색상 팔레트 모달 창([HomeTab]/[DrawTab]/[InsertTab] 의 [ColorPaletteSelector])의 컴포지션
 *   수명 양보(claim) 신호. 4탭 전부에 단순 중계된다. IME 기본 focus 소유자의 조건부 재획득
 *   판정을 구동한다.
 * @param onTabSelected 탭이 실제로 바뀔 때만 새 인덱스로 호출(재탭 미발화). 필수 파라미터 —
 *   기본값(no-op)은 결선 누락을 침묵시킨다.
 * @param recentColors 앱 전역 최근 사용 색 목록 (RGB, 최신 우선) — HOME·DRAW·INSERT 3탭에
 *   그대로 관통한다(LAYOUT 탭은 색상 표면이 없어 관통 대상 아님). 기본값(`emptyList()`)은 이
 *   패널을 단독 호스팅하는 계약 테스트가 배선 없이도 동작하게 한다
 * @param onRecentColorUsed 최근 행 탭 또는 커스텀 색 편집 팝업 닫힘 시 기록할 RGB 콜백 — 위 3탭에
 *   그대로 관통한다. 기본값(`{}`)은 단독 호스팅 계약 테스트가 배선 없이도 동작하게 한다
 * @param documentColorSnapshotProvider 색상 팔레트 스포이드용 효과 없는 문서 그림 provider —
 *   편집 화면이 편집 캔버스에서 받아 내린 것을 팔레트까지 그대로 관통한다. null 이면 팔레트에
 *   "스포이드" 항목이 뜨지 않는다
 * @param lassoKinds DRAW 탭 올가미 종류 필터의 켜진 칸.
 * @param onLassoToolSelected DRAW 탭 올가미 버튼.
 * @param onLassoKindToggled DRAW 탭 올가미 종류 필터 칸 토글.
 * @param modifier Modifier
 *
 * @see com.starpiece.docunote.presentation.compose.screens.editor.EditorToolState InputMode State 소유자
 * @see DrawTab 손글씨 모드 스위치 UI
 * @see InsertTab 도형 도구 UI
 */
@Composable
fun ToolbarPanel(
    formattingState: FormattingViewState,
    currentInputMode: InputMode,
    currentPenConfig: PenConfig,
    onFormatToggled: (TextFormatToggle, Boolean) -> Unit,
    onFontSizeChanged: (Float) -> Unit,
    onAlignmentChanged: (TextAlignment) -> Unit,
    onLineSpacingChanged: (Float) -> Unit,
    onColorSelected: (Int) -> Unit,
    onPenConfigChanged: (PenConfig) -> Unit,
    selectedShapeType: ShapeType = ShapeType.RECTANGLE,
    currentShapeStyle: ShapeStyle = ShapeStyle.DEFAULT,
    onShapeTypeChanged: (ShapeType) -> Unit = {},
    onShapeStyleChanged: (ShapeStyle) -> Unit = {},
    selectedImageStyle: ImageStyle? = null,
    onImageStyleChanged: (ImageStyle) -> Unit = {},
    cropActive: Boolean = false,
    onEnterCrop: () -> Unit = {},
    onCommitCrop: () -> Unit = {},
    onImageInsertRequested: () -> Unit = {},
    onFormulaInsertRequested: () -> Unit = {},
    onPageInsertRequested: () -> Unit = {},
    onPageDeleteRequested: () -> Unit = {},
    canDeleteCurrentPage: Boolean = false,
    enabledReorders: Set<OverlayReorder>? = null,
    onReorder: (OverlayReorder) -> Unit = {},
    // LayoutTab 파라미터
    currentPageSettings: PageSettings = PageSettings(),
    onPageSettingsChanged: (PageSettings) -> Unit = {},
    ownerPageId: PageId? = null,
    selectedMarginPreset: MarginPreset? = null,
    onMarginPresetSelected: (MarginPreset) -> Unit = {},
    onFocusClaimChanged: (Boolean) -> Unit,
    onTabSelected: (Int) -> Unit,
    // DrawTab Section 0 Switch — fingerAsPenEnabled cascading
    fingerAsPenEnabled: Boolean = false,
    onFingerAsPenEnabledChanged: (Boolean) -> Unit = {},
    recentColors: List<Int> = emptyList(),
    onRecentColorUsed: (Int) -> Unit = {},
    documentColorSnapshotProvider: (suspend () -> DocumentColorSnapshot?)? = null,
    lassoKinds: Set<LassoKind> = LassoKind.entries.toSet(),
    onLassoToolSelected: () -> Unit = {},
    onLassoKindToggled: (LassoKind) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTabIndex by rememberSaveable { mutableStateOf(0) }

    // 용지 프리셋 명시 상태(의도 채널, one-shot) — ToolbarPanel 자신이 소유한다(여백과 달리
    // EditorScreen 으로 상향하지 않는다, LayoutTab KDoc "# 용지 프리셋 명시 상태" 절 참조).
    // 리셋 키는 (ownerPageId, pageSize) 두 값이다 — 값이 바뀌거나(커밋·Undo·프리셋 적용) 대상
    // 페이지가 전환되면(owner 전환) 리셋된다. ToolbarPanel 은 이미 selectedTabIndex 를
    // rememberSaveable 로 소유하는 sibling 이라 탭 왕복에도 생존한다.
    var selectedPageSizePreset by rememberSaveable(
        ownerPageId, currentPageSettings.pageSize, stateSaver = PageSizePresetSaver
    ) { mutableStateOf<PageSizePreset?>(null) }

    fun selectTab(index: Int) {
        if (selectedTabIndex == index) return
        if (BuildConfig.DEBUG) AndroidLogger.debug(TAG, "selLifecycle tab old=$selectedTabIndex new=$index")
        selectedTabIndex = index
        onTabSelected(index)
    }

    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column {
            // 탭 헤더
            TabRow(selectedTabIndex = selectedTabIndex) {
            Tab(
                selected = selectedTabIndex == 0,
                onClick = { selectTab(0) },
                icon = { Icon(imageVector = Icons.Filled.Home, contentDescription = "홈") }
            )
            Tab(
                selected = selectedTabIndex == 1,
                onClick = { selectTab(1) },
                icon = { Icon(imageVector = Icons.Filled.Draw, contentDescription = "그리기") }
            )
            Tab(
                selected = selectedTabIndex == 2,
                onClick = { selectTab(2) },
                icon = { Icon(imageVector = Icons.Filled.AddBox, contentDescription = "삽입") },
                enabled = true
            )
            Tab(
                selected = selectedTabIndex == 3,
                onClick = { selectTab(3) },
                icon = { Icon(imageVector = Icons.Filled.AspectRatio, contentDescription = "레이아웃") },
                enabled = true
            )
        }

        // 탭 컨텐츠: 파라미터 값을 직접 전달한다.
        // currentInputMode 파라미터를 우선 전달한다.
        when (selectedTabIndex) {
            0 -> HomeTab(
                isBold = formattingState.isBold,
                isItalic = formattingState.isItalic,
                isUnderline = formattingState.isUnderline,
                isStrikethrough = formattingState.isStrikethrough,
                currentFontSize = formattingState.fontSize,
                currentColor = formattingState.color,
                customStartColor = formattingState.customStartColor,
                onFormatToggled = onFormatToggled,
                onFontSizeChanged = onFontSizeChanged,
                currentAlignment = formattingState.currentAlignment,
                currentLineSpacing = formattingState.currentLineSpacing,
                onAlignmentChanged = onAlignmentChanged,
                onLineSpacingChanged = onLineSpacingChanged,
                onColorSelected = onColorSelected,
                onFocusClaimChanged = onFocusClaimChanged,
                recentColors = recentColors,
                onRecentColorUsed = onRecentColorUsed,
                documentColorSnapshotProvider = documentColorSnapshotProvider,
                modifier = Modifier.fillMaxWidth()
            )
            1 -> DrawTab(
                currentInputMode = currentInputMode,
                currentPenConfig = currentPenConfig,
                fingerAsPenEnabled = fingerAsPenEnabled,
                onPenConfigChanged = onPenConfigChanged,
                onFingerAsPenEnabledChanged = onFingerAsPenEnabledChanged,
                onFocusClaimChanged = onFocusClaimChanged,
                recentColors = recentColors,
                onRecentColorUsed = onRecentColorUsed,
                documentColorSnapshotProvider = documentColorSnapshotProvider,
                lassoKinds = lassoKinds,
                onLassoToolSelected = onLassoToolSelected,
                onLassoKindToggled = onLassoKindToggled,
                modifier = Modifier.fillMaxWidth()
            )
            2 -> InsertTab(
                currentInputMode = currentInputMode,
                selectedShapeType = selectedShapeType,
                currentShapeStyle = currentShapeStyle,
                onShapeTypeChanged = onShapeTypeChanged,
                onShapeStyleChanged = onShapeStyleChanged,
                selectedImageStyle = selectedImageStyle,
                onImageStyleChanged = onImageStyleChanged,
                cropActive = cropActive,
                onEnterCrop = onEnterCrop,
                onCommitCrop = onCommitCrop,
                onImageInsertRequested = onImageInsertRequested,
                onFormulaInsertRequested = onFormulaInsertRequested,
                onPageInsertRequested = onPageInsertRequested,
                onPageDeleteRequested = onPageDeleteRequested,
                canDeleteCurrentPage = canDeleteCurrentPage,
                enabledReorders = enabledReorders,
                onReorder = onReorder,
                onFocusClaimChanged = onFocusClaimChanged,
                recentColors = recentColors,
                onRecentColorUsed = onRecentColorUsed,
                documentColorSnapshotProvider = documentColorSnapshotProvider,
                modifier = Modifier.fillMaxWidth()
            )
            3 -> LayoutTab(
                    currentPageSettings = currentPageSettings,
                    onPageSettingsChanged = onPageSettingsChanged,
                    selectedPageSizePreset = selectedPageSizePreset,
                    onPageSizePresetSelected = { selectedPageSizePreset = it },
                    selectedMarginPreset = selectedMarginPreset,
                    onMarginPresetSelected = onMarginPresetSelected,
                    onFocusClaimChanged = onFocusClaimChanged,
                    modifier = Modifier.fillMaxWidth()
                )
        }
        }
    }
}

/**
 * ToolbarPanel Preview
 *
 * Light 모드에서 240dp 너비로 Preview
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun ToolbarPanelPreview() {
    DocunoteTheme {
        ToolbarPanel(
            formattingState = FormattingViewState(),
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.default(),
            onFormatToggled = { _, _ -> },
            onFontSizeChanged = {},
            onAlignmentChanged = {},
            onLineSpacingChanged = {},
            onColorSelected = {},
            onPenConfigChanged = {},
            onFocusClaimChanged = {},
            onTabSelected = {}
        )
    }
}

/**
 * ToolbarPanel Dark Preview
 *
 * Dark 모드 확인용
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun ToolbarPanelDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        ToolbarPanel(
            formattingState = FormattingViewState(),
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.default(),
            onFormatToggled = { _, _ -> },
            onFontSizeChanged = {},
            onAlignmentChanged = {},
            onLineSpacingChanged = {},
            onColorSelected = {},
            onPenConfigChanged = {},
            onFocusClaimChanged = {},
            onTabSelected = {}
        )
    }
}
