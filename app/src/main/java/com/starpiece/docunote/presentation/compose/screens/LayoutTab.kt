package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * LAYOUT 탭 컨텐츠 (Placeholder)
 *
 * Phase 2 Stage 2: UI Shell 마이그레이션
 *
 * Phase 2 범위:
 * - 탭은 비활성 상태 (enabled = false)
 * - Placeholder 메시지만 표시
 *
 * Phase 3 구현 예정:
 * - 페이지 설정 (크기, 여백)
 * - 단 레이아웃
 * - 머리글/바닥글
 * - 페이지 번호
 *
 * @param modifier Modifier
 */
@Composable
fun LayoutTab(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(16.dp)
            .fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "LAYOUT 탭\n(Phase 3 구현 예정)",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * LayoutTab Preview
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 400)
@Composable
fun LayoutTabPreview() {
    DocunoteTheme {
        LayoutTab()
    }
}
