package com.starpiece.docunote.ui.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.viewmodel.RenderingViewState
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * DRAW 탭 컨텐츠 (손글씨 도구)
 *
 * Phase 2 Stage 2: UI Shell 마이그레이션
 *
 * 책임:
 * - 입력 모드 선택 (PEN, HIGHLIGHTER, ERASER)
 * - 펜 설정 (색상, 두께, 투명도)
 * - Stylus-only 모드 토글
 *
 * Phase 2 간소화:
 * - 입력 모드 표시만 구현 (기본 구조)
 * - 펜 설정 UI는 TODO 주석
 * - 현재 상태 텍스트로 확인 가능
 *
 * Phase 3 확장:
 * - 입력 모드 토글 버튼 (PEN, HIGHLIGHTER, ERASER)
 * - 색상 선택기
 * - 두께 슬라이더
 * - Stylus-only 스위치
 *
 * @param renderingState 렌더링 상태
 * @param onInputModeChanged 입력 모드 변경 콜백
 * @param onPenConfigChanged 펜 설정 변경 콜백
 * @param modifier Modifier
 */
@Composable
fun DrawTab(
    renderingState: RenderingViewState,
    onInputModeChanged: (InputMode) -> Unit,
    onPenConfigChanged: (PenConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 입력 모드 섹션
        Text(
            text = "입력 모드",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // TODO: 입력 모드 버튼 (PEN, HIGHLIGHTER, ERASER)
        // Phase 3에서 SegmentedButton 또는 RadioButton 그룹으로 구현
        // Icons: Create (펜), Highlight (형광펜), EraseAll (지우개)

        // 현재 모드 표시 (Phase 2 기본 구현)
        Text(
            text = "현재 모드: ${renderingState.inputMode.displayName()}",
            style = MaterialTheme.typography.bodyMedium
        )

        // TODO: 펜 설정 섹션
        // Phase 3에서 색상 선택기 (ColorPicker) 구현
        // Phase 3에서 두께 슬라이더 (Slider) 구현

        // TODO: Stylus-only 모드
        // Phase 3에서 Switch 구현
        // Text: "Stylus-only 모드"
        // Description: "스타일러스 펜으로만 입력"
    }
}

/**
 * DrawTab Preview (TextInput 모드)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun DrawTabTextInputPreview() {
    DocunoteTheme {
        DrawTab(
            renderingState = RenderingViewState(
                renderVersion = 0,
                inputMode = InputMode.TextInput,
                stylusOnlyMode = true
            ),
            onInputModeChanged = {},
            onPenConfigChanged = {}
        )
    }
}

/**
 * DrawTab Preview (HandwritingInput 모드)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun DrawTabHandwritingPreview() {
    DocunoteTheme {
        DrawTab(
            renderingState = RenderingViewState(
                renderVersion = 0,
                inputMode = InputMode.HandwritingInput,
                stylusOnlyMode = true
            ),
            onInputModeChanged = {},
            onPenConfigChanged = {}
        )
    }
}

/**
 * DrawTab Preview (ShapeDrawing 모드)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun DrawTabShapeDrawingPreview() {
    DocunoteTheme {
        DrawTab(
            renderingState = RenderingViewState(
                renderVersion = 0,
                inputMode = InputMode.ShapeDrawing,
                stylusOnlyMode = false
            ),
            onInputModeChanged = {},
            onPenConfigChanged = {}
        )
    }
}

/**
 * DrawTab Dark Preview
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun DrawTabDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        DrawTab(
            renderingState = RenderingViewState(
                renderVersion = 0,
                inputMode = InputMode.HandwritingInput,
                stylusOnlyMode = true
            ),
            onInputModeChanged = {},
            onPenConfigChanged = {}
        )
    }
}
