package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.unit.dp

/**
 * Toolbar 공용 치수 SSoT. 패널 폭(240dp)은 의도적으로 제외 — `EditorScreen.kt` 의
 * `.width(240.dp)` 리터럴은 3점 드리프트 게이트·CS1 force-text 가 소스 리터럴을 직접
 * 읽으므로 상수화하지 않는다. 콘텐츠 가용 폭 = 240 − 2×PanelContentPadding = 208dp.
 */
internal object ToolbarDimens {
    val PanelContentPadding = 16.dp   // 4중 산재 해소: HomeTab·DrawTab·InsertTab·LayoutTab 루트 padding
    val SwatchTouchSlot = 48.dp       // 인라인·팝업 공통 터치 슬롯
    val SwatchVisualDiameter = 36.dp
    val SwatchCheckIcon = 20.dp
    val SwatchGridGap = 8.dp          // 팝업 그리드 spacedBy
}
