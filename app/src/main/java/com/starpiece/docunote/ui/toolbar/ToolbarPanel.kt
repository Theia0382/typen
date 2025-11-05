package com.starpiece.docunote.ui.toolbar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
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
 *
 * 책임:
 * - 4개 탭 UI (HOME, DRAW, INSERT, LAYOUT)
 * - 탭별 도구 컨텐츠 표시
 * - 서식/렌더링 상태 반영
 *
 * @param formattingState 서식 상태 (HOME 탭용)
 * @param renderingState 렌더링 상태 (DRAW 탭용)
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
    onFormatChanged: (SimpleTextFormat) -> Unit,
    onAlignmentChanged: (TextAlignment) -> Unit,
    onInputModeChanged: (InputMode) -> Unit,
    onPenConfigChanged: (PenConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTabIndex by remember { mutableStateOf(0) }

    Column(modifier = modifier) {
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

        // 탭 컨텐츠
        when (selectedTabIndex) {
            0 -> HomeTab(
                formattingState = formattingState,
                onFormatChanged = onFormatChanged,
                onAlignmentChanged = onAlignmentChanged,
                modifier = Modifier.fillMaxWidth()
            )
            1 -> DrawTab(
                renderingState = renderingState,
                onInputModeChanged = onInputModeChanged,
                onPenConfigChanged = onPenConfigChanged,
                modifier = Modifier.fillMaxWidth()
            )
            2 -> InsertTab(modifier = Modifier.fillMaxWidth())
            3 -> LayoutTab(modifier = Modifier.fillMaxWidth())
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
            onFormatChanged = {},
            onAlignmentChanged = {},
            onInputModeChanged = {},
            onPenConfigChanged = {}
        )
    }
}
