package com.starpiece.docunote.presentation.compose.thumbnail

import android.util.Log
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.application.viewstate.DocumentViewState
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * 좌측 페이지 썸네일 패널 (Composable)
 *
 * 책임:
 * - 페이지 썸네일 목록 표시 (LazyColumn)
 * - 페이지 선택 및 네비게이션
 * - 현재 페이지 하이라이트
 *
 * # Recomposition 최적화
 * - LazyColumn의 key 파라미터로 아이템별 recomposition 제어 (이미 적용됨)
 * - SideEffect로 recomposition 횟수 추적
 * - 페이지 선택 시에만 선택된 아이템과 이전 선택 아이템만 recomposition
 *
 * **성능 검증 목표**:
 * - 탭 전환 시: PageThumbnailPanel recomposition 없음
 * - 페이지 선택 시: 2개 아이템만 recomposition (선택/해제)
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
    // Recomposition 추적
    val recompositionCount = remember { mutableIntStateOf(0) }
    SideEffect {
        recompositionCount.intValue++
        Log.d("Compose_PageThumbnailPanel", "Recomposition count: ${recompositionCount.intValue}")
    }

    // LazyListState로 프로그래밍적 스크롤 지원
    val listState = rememberLazyListState()

    // currentPage 변경 시 해당 썸네일로 자동 스크롤
    LaunchedEffect(documentState.currentPage) {
        val targetIndex = documentState.currentPage - 1  // 1-based → 0-based
        if (targetIndex in 0 until documentState.totalPages) {
            listState.animateScrollToItem(targetIndex)
        }
    }

    // LazyColumn with key() for optimized item recomposition
    LazyColumn(
        state = listState,
        modifier = modifier
    ) {
        itemsIndexed(
            items = (1..documentState.totalPages).toList(),
            key = { _, page -> page }  // 아이템별 stable key for 최적화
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
