package com.starpiece.docunote.ui.thumbnail

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.viewstate.DocumentViewState
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * 좌측 페이지 썸네일 패널 (Composable)
 *
 * 책임:
 * - 페이지 썸네일 목록 표시 (LazyColumn)
 * - 페이지 선택 및 네비게이션
 * - 현재 페이지 하이라이트
 *
 * Phase 2 간소화:
 * - 썸네일 이미지 생성 없음 (페이지 번호만 표시)
 * - 기본 구조만 구현
 *
 * Phase 3 확장:
 * - Bitmap 캐싱 및 썸네일 렌더링
 * - 드래그 앤 드롭 (페이지 순서 변경)
 *
 * @param documentState 문서 상태 (페이지 수, 현재 페이지)
 * @param onPageSelected 페이지 선택 콜백
 * @param modifier Modifier
 */
@Composable
fun PageThumbnailPanel(
    documentState: DocumentViewState,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier = modifier) {
        itemsIndexed(
            items = (1..documentState.totalPages).toList(),
            key = { _, page -> page }
        ) { index, pageNumber ->
            ThumbnailItem(
                pageNumber = pageNumber,
                isSelected = pageNumber == documentState.currentPage,
                onClick = { onPageSelected(pageNumber) }
            )
        }
    }
}

// Preview - Single Page
@Preview(showBackground = true, heightDp = 600, widthDp = 120)
@Composable
fun PageThumbnailPanelSinglePreview() {
    DocunoteTheme {
        PageThumbnailPanel(
            documentState = DocumentViewState(currentPage = 1, totalPages = 1),
            onPageSelected = {}
        )
    }
}

// Preview - Multiple Pages
@Preview(showBackground = true, heightDp = 600, widthDp = 120)
@Composable
fun PageThumbnailPanelMultiplePreview() {
    DocunoteTheme {
        PageThumbnailPanel(
            documentState = DocumentViewState(currentPage = 2, totalPages = 5),
            onPageSelected = {}
        )
    }
}

// Preview - Many Pages (Scrollable)
@Preview(showBackground = true, heightDp = 600, widthDp = 120)
@Composable
fun PageThumbnailPanelManyPreview() {
    DocunoteTheme {
        PageThumbnailPanel(
            documentState = DocumentViewState(currentPage = 7, totalPages = 15),
            onPageSelected = {}
        )
    }
}
