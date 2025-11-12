package com.starpiece.docunote.ui.toolbar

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
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.viewmodel.RenderingViewState
import com.starpiece.docunote.presentation.viewstate.FormattingViewState
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * 우측 툴바 패널 (Composable)
 *
 * Phase 2 Stage 2: UI Shell 마이그레이션
 * Phase 3 Stage 8: DrawTab UI 지원 (penConfig 추가)
 *
 * 책임:
 * - 4개 탭 UI (HOME, DRAW, INSERT, LAYOUT)
 * - 탭별 도구 컨텐츠 표시
 * - 서식/렌더링 상태 반영
 *
 * ## Stage 5: StateFlow 통합 검증 및 최적화
 *
 * **Recomposition 최적화 전략**:
 * - derivedStateOf로 필요한 속성만 추출하여 자식 Composable에 전달
 * - 탭 전환 시 선택된 탭 컨텐츠만 recomposition
 * - SideEffect로 recomposition 횟수 추적
 *
 * **최적화 적용**:
 * - formattingState에서 개별 boolean 속성 추출 (isBold, isItalic, isUnderline)
 * - renderingState에서 inputMode 문자열 추출
 * - penConfig 직접 전달 (DrawTab UI용)
 * - 각 속성 변경 시 해당 탭만 recomposition
 *
 * ## Stage 35: InputMode State Hoisting (DOCUNOTE-88 Phase 5)
 *
 * **InputMode 파라미터 추가**:
 * - currentInputMode 파라미터 추가 (Backward Compatible)
 * - 기본값: renderingState.inputMode
 * - DrawTab에 파라미터 우선 전달
 *
 * ## Stage 37: InputMode Required Parameter (DOCUNOTE-88 Phase 5 Iteration 6)
 *
 * **InputMode 기본값 제거**:
 * - currentInputMode 기본값 제거 (Required parameter)
 * - EditorScreen만 inputMode를 제공하도록 강제
 *
 * @param formattingState 서식 상태 (HOME 탭용)
 * @param renderingState 렌더링 상태 (DRAW 탭용)
 * @param currentInputMode 현재 입력 모드 (EditorScreen에서 전달, Required)
 * @param currentPenConfig 현재 펜 설정 (DRAW 탭 UI용) - Phase 3 Stage 8
 * @param onFormatChanged 서식 변경 콜백
 * @param onAlignmentChanged 정렬 변경 콜백
 * @param onInputModeChanged 입력 모드 변경 콜백 (DRAW 탭)
 * @param onPenConfigChanged 펜 설정 변경 콜백 (DRAW 탭)
 * @param modifier Modifier
 */
@Composable
fun ToolbarPanel(
    formattingState: FormattingViewState,
    renderingState: RenderingViewState,
    currentInputMode: InputMode,
    currentPenConfig: PenConfig,
    onFormatChanged: (SimpleTextFormat) -> Unit,
    onAlignmentChanged: (TextAlignment) -> Unit,
    onInputModeChanged: (InputMode) -> Unit,
    onPenConfigChanged: (PenConfig) -> Unit,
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
                enabled = false // Phase 2: 비활성
            )
            Tab(
                selected = selectedTabIndex == 3,
                onClick = { selectedTabIndex = 3 },
                text = { Text("LAYOUT") },
                enabled = false // Phase 2: 비활성
            )
        }

        // 탭 컨텐츠 (DOCUNOTE-87 Stage 10: derivedStateOf 제거, 파라미터 값 직접 전달)
        // Stage 35: currentInputMode 파라미터 우선 전달
        when (selectedTabIndex) {
            0 -> HomeTab(
                isBold = formattingState.currentFormat.isBold,
                isItalic = formattingState.currentFormat.isItalic,
                isUnderline = formattingState.currentFormat.isUnderline,
                currentFormat = formattingState.currentFormat,
                onFormatChanged = onFormatChanged,
                onAlignmentChanged = onAlignmentChanged,
                modifier = Modifier.fillMaxWidth()
            )
            1 -> DrawTab(
                currentInputMode = currentInputMode,
                currentPenConfig = currentPenConfig,
                onInputModeChanged = onInputModeChanged,
                onPenConfigChanged = onPenConfigChanged,
                modifier = Modifier.fillMaxWidth()
            )
            2 -> InsertTab(modifier = Modifier.fillMaxWidth())
            3 -> LayoutTab(modifier = Modifier.fillMaxWidth())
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
            renderingState = RenderingViewState(),
            currentInputMode = InputMode.TextInput,  // Stage 37: Required parameter
            currentPenConfig = PenConfig.default(),  // Phase 3 Stage 8
            onFormatChanged = {},
            onAlignmentChanged = {},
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
            renderingState = RenderingViewState(),
            currentInputMode = InputMode.TextInput,  // Stage 37: Required parameter
            currentPenConfig = PenConfig.default(),  // Phase 3 Stage 8
            onFormatChanged = {},
            onAlignmentChanged = {},
            onInputModeChanged = {},
            onPenConfigChanged = {}
        )
    }
}
