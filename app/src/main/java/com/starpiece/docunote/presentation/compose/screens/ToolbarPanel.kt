package com.starpiece.docunote.presentation.compose.toolbar

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.input.InputMode
// DOCUNOTE-158 Stage 1 (UDQ-1 = A): v1 RenderingViewModel / RenderingViewState 폐기에 따라
// Presentation Layer 전용 [ToolbarRenderingState] 로 대체.
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * 상단 도구 모음 패널.
 *
 * ## State Hoisting (DOCUNOTE-88 Phase 5 완료)
 *
 * **InputMode Parameter**:
 * - currentInputMode: EditorScreen에서 명시적으로 전달 (Required)
 * - onInputModeChanged: Callback으로 EditorScreen state 업데이트
 * - DrawTab에 전달하여 스위치 UI 상태 반영
 *
 * **Design Pattern**:
 * - Unidirectional Data Flow (UDF): State down, Events up
 * - ViewModel 의존성 제거 (formattingState, renderingState만 사용)
 * - Compose Best Practice: UI 컴포넌트는 State를 소유하지 않음
 *
 * ## 책임
 *
 * - 4개 탭 UI (HOME, DRAW, INSERT, LAYOUT)
 * - 탭별 도구 컨텐츠 표시
 * - 서식/렌더링 상태 반영
 * - 사용자 액션을 Callback으로 전달 (onFormatChanged, onInputModeChanged 등)
 *
 * ## Recomposition Optimization
 *
 * - 탭 전환 시 선택된 탭 컨텐츠만 recomposition
 * - formattingState/renderingState 변경 시 해당 탭만 recomposition
 * - SideEffect로 recomposition 횟수 추적
 *
 * @param formattingState 서식 상태 (HOME 탭용)
 * @param renderingState 렌더링 상태 (DRAW 탭용)
 * @param currentInputMode 현재 입력 모드 (EditorScreen에서 전달, Required)
 * @param currentPenConfig 현재 펜 설정 (DRAW 탭 UI용)
 * @param onFormatChanged 서식 변경 콜백
 * @param onFontSizeChanged 폰트 크기 변경 콜백 (DOCUNOTE-39)
 * @param onAlignmentChanged 정렬 변경 콜백
 * @param onColorSelected 텍스트 색상 선택 콜백 (DOCUNOTE-36)
 * @param onInputModeChanged 입력 모드 변경 콜백 (DRAW/INSERT 탭)
 * @param onPenConfigChanged 펜 설정 변경 콜백 (DRAW 탭)
 * @param selectedShapeType 현재 선택된 도형 타입 (INSERT 탭용, DOCUNOTE-112)
 * @param currentShapeStyle 현재 도형 스타일 (INSERT 탭용, DOCUNOTE-112)
 * @param onShapeTypeChanged 도형 타입 변경 콜백 (INSERT 탭용, DOCUNOTE-112)
 * @param onShapeStyleChanged 도형 스타일 변경 콜백 (INSERT 탭용, DOCUNOTE-112)
 * @param onImageInsertRequested 이미지 삽입 요청 콜백 (INSERT 탭용, DOCUNOTE-22)
 * @param onPageBreakInsertRequested 페이지 나누기 삽입 요청 콜백 (INSERT 탭용, DOCUNOTE-119)
 * @param currentPageSettings 현재 페이지 설정 (LAYOUT 탭용, DOCUNOTE-117)
 * @param onPageSettingsChanged 페이지 설정 변경 콜백 (LAYOUT 탭용, DOCUNOTE-117)
 * @param modifier Modifier
 *
 * @see com.starpiece.docunote.ui.editor.EditorScreen InputMode State 소유자
 * @see DrawTab 손글씨 모드 스위치 UI
 * @see InsertTab 도형 도구 UI (DOCUNOTE-112)
 */
@Composable
fun ToolbarPanel(
    formattingState: FormattingViewState,
    renderingState: ToolbarRenderingState,
    currentInputMode: InputMode,
    currentPenConfig: PenConfig,
    onFormatChanged: (SimpleTextFormat) -> Unit,
    onFontSizeChanged: (Float) -> Unit,
    onAlignmentChanged: (TextAlignment) -> Unit,
    onColorSelected: (Int) -> Unit,
    onInputModeChanged: (InputMode) -> Unit,
    onPenConfigChanged: (PenConfig) -> Unit,
    selectedShapeType: ShapeType = ShapeType.RECTANGLE,
    currentShapeStyle: ShapeStyle = ShapeStyle.DEFAULT,
    onShapeTypeChanged: (ShapeType) -> Unit = {},
    onShapeStyleChanged: (ShapeStyle) -> Unit = {},
    onImageInsertRequested: () -> Unit = {},
    onPageBreakInsertRequested: () -> Unit = {},
    // DOCUNOTE-117: LayoutTab 파라미터 추가
    currentPageSettings: PageSettings = PageSettings(),
    onPageSettingsChanged: (PageSettings) -> Unit = {},
    // DOCUNOTE-158 Iteration 6 Stage 4: DrawTab Section 0 Switch — fingerAsPenEnabled cascading
    //   (D_ITER6-3 = A + D_ITER6-8 = A + UDQ_ITER6-7 = A 정합).
    fingerAsPenEnabled: Boolean = false,
    onFingerAsPenEnabledChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Stage 5: Recomposition 추적
    val recompositionCount = remember { mutableIntStateOf(0) }
    SideEffect {
        recompositionCount.intValue++
        Log.d("Compose_ToolbarPanel", "Recomposition count: ${recompositionCount.intValue}")
    }

    var selectedTabIndex by remember { mutableStateOf(0) }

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
                onClick = { selectedTabIndex = 0 },
                text = { Text("HOME") }
            )
            Tab(
                selected = selectedTabIndex == 1,
                onClick = { selectedTabIndex = 1 },
                text = { Text("DRAW") }
            )
            Tab(
                selected = selectedTabIndex == 2,
                onClick = { selectedTabIndex = 2 },
                text = { Text("INSERT") },
                enabled = true  // DOCUNOTE-112: 도형 메뉴 활성화
            )
            Tab(
                selected = selectedTabIndex == 3,
                onClick = { selectedTabIndex = 3 },
                text = { Text("LAYOUT") },
                enabled = true  // DOCUNOTE-117: 용지 설정 활성화
            )
        }

        // 탭 컨텐츠 (DOCUNOTE-87 Stage 10: derivedStateOf 제거, 파라미터 값 직접 전달)
        // Stage 35: currentInputMode 파라미터 우선 전달
        when (selectedTabIndex) {
            0 -> HomeTab(
                isBold = formattingState.currentFormat.isBold,
                isItalic = formattingState.currentFormat.isItalic,
                isUnderline = formattingState.currentFormat.isUnderline,
                isStrikethrough = formattingState.currentFormat.isStrikethrough,
                currentFontSize = formattingState.currentFormat.fontSize,
                currentFormat = formattingState.currentFormat,
                onFormatChanged = onFormatChanged,
                onFontSizeChanged = onFontSizeChanged,
                onAlignmentChanged = onAlignmentChanged,
                onColorSelected = onColorSelected,
                modifier = Modifier.fillMaxWidth()
            )
            1 -> DrawTab(
                currentInputMode = currentInputMode,
                currentPenConfig = currentPenConfig,
                fingerAsPenEnabled = fingerAsPenEnabled,
                onInputModeChanged = onInputModeChanged,
                onPenConfigChanged = onPenConfigChanged,
                onFingerAsPenEnabledChanged = onFingerAsPenEnabledChanged,
                modifier = Modifier.fillMaxWidth()
            )
            2 -> InsertTab(
                currentInputMode = currentInputMode,
                selectedShapeType = selectedShapeType,
                currentShapeStyle = currentShapeStyle,
                onShapeTypeChanged = onShapeTypeChanged,
                onShapeStyleChanged = onShapeStyleChanged,
                onImageInsertRequested = onImageInsertRequested,
                onPageBreakInsertRequested = onPageBreakInsertRequested,
                modifier = Modifier.fillMaxWidth()
            )
            3 -> LayoutTab(
                    currentPageSettings = currentPageSettings,
                    onPageSettingsChanged = onPageSettingsChanged,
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
            renderingState = ToolbarRenderingState(),
            currentInputMode = InputMode.TextInput,  // Stage 37: Required parameter
            currentPenConfig = PenConfig.default(),  // Phase 3 Stage 8
            onFormatChanged = {},
            onFontSizeChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {},
            onInputModeChanged = {},
            onPenConfigChanged = {}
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
            renderingState = ToolbarRenderingState(),
            currentInputMode = InputMode.TextInput,  // Stage 37: Required parameter
            currentPenConfig = PenConfig.default(),  // Phase 3 Stage 8
            onFormatChanged = {},
            onFontSizeChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {},
            onInputModeChanged = {},
            onPenConfigChanged = {}
        )
    }
}
