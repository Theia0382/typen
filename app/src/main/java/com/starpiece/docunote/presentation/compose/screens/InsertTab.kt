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
 * INSERT 탭 컨텐츠 (Placeholder)
 *
 * Phase 2 Stage 2: UI Shell 마이그레이션
 *
 * Phase 2 범위:
 * - 탭은 비활성 상태 (enabled = false)
 * - Placeholder 메시지만 표시
 *
 * Phase 3 구현 예정:
 * - 이미지 삽입
 * - 수식 삽입
 * - 도형 삽입
 * - 표 삽입 (Phase 4+)
 *
 * @param modifier Modifier
 */
@Composable
fun InsertTab(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(16.dp)
            .fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "INSERT 탭\n(Phase 3 구현 예정)",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * InsertTab Preview
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 400)
@Composable
fun InsertTabPreview() {
    DocunoteTheme {
        InsertTab()
    }
}
