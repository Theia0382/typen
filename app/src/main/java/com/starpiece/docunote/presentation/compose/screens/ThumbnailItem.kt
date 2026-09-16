package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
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
 * 페이지 썸네일 아이템 (Composable)
 *
 * 책임:
 * - 페이지 번호 표시
 * - 선택 상태 시각적 피드백
 * - 클릭 이벤트 처리
 *
 * 현재 페이지 번호만 표시 (향후 Bitmap 썸네일 확장 예정).
 *
 * @param pageNumber 페이지 번호
 * @param isSelected 선택 상태
 * @param onClick 클릭 콜백
 * @param modifier Modifier
 */
@Composable
fun ThumbnailItem(
    pageNumber: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.7f) // 고정 비율 — 페이지별 용지·방향을 반영하지 않는다(editor Spec §26.6)
            .padding(8.dp)
            .background(
                color = if (isSelected)
                    MaterialTheme.colorScheme.primaryContainer
                else
                    MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.small
            )
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected)
                    MaterialTheme.colorScheme.primary
                else
                    MaterialTheme.colorScheme.outline,
                shape = MaterialTheme.shapes.small
            )
            .clickable { onClick() }
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = pageNumber.toString(),
            style = MaterialTheme.typography.titleLarge,
            color = if (isSelected)
                MaterialTheme.colorScheme.onPrimaryContainer
            else
                MaterialTheme.colorScheme.onSurface
        )
    }
}

// Preview - Selected State
@Preview(showBackground = true, widthDp = 120)
@Composable
fun ThumbnailItemSelectedPreview() {
    DocunoteTheme {
        ThumbnailItem(
            pageNumber = 1,
            isSelected = true,
            onClick = {}
        )
    }
}

// Preview - Unselected State
@Preview(showBackground = true, widthDp = 120)
@Composable
fun ThumbnailItemUnselectedPreview() {
    DocunoteTheme {
        ThumbnailItem(
            pageNumber = 2,
            isSelected = false,
            onClick = {}
        )
    }
}
