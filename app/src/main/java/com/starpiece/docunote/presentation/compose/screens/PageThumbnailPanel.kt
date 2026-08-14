package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * 좌측 페이지 썸네일 패널 (Composable)
 *
 * 책임:
 * - 페이지 썸네일 목록 표시 (LazyColumn)
 * - 페이지 선택 및 네비게이션
 * - 현재 페이지 하이라이트
 *
 * `currentPage` 는 호출자가 파생한 값(현재는 뷰포트 세로 중앙점을 포함하는 페이지)을 그대로
 * 받는 live 값이다 — 본 Composable 은 파생 로직을 갖지 않는다 (SSoT 는 호출자 단일 지점).
 *
 * @param currentPage 현재 선택/하이라이트할 페이지 번호 (1-based).
 * @param totalPages 전체 페이지 수.
 * @param onPageSelected 페이지 선택 콜백 (1-based 페이지 번호).
 * @param modifier Modifier
 */
@Composable
fun PageThumbnailPanel(
    currentPage: Int,
    totalPages: Int,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // LazyListState로 프로그래밍적 스크롤 지원
    val listState = rememberLazyListState()

    // currentPage 변경 시 해당 썸네일로 자동 스크롤
    LaunchedEffect(currentPage) {
        val targetIndex = currentPage - 1  // 1-based → 0-based
        if (targetIndex in 0 until totalPages) {
            listState.animateScrollToItem(targetIndex)
        }
    }

    // LazyColumn with key() for optimized item recomposition
    LazyColumn(
        state = listState,
        modifier = modifier.testTag(PageThumbnailPanelTestTags.PANEL)
    ) {
        items(
            items = (1..totalPages).toList(),
            key = { page -> page }  // 아이템별 stable key for 최적화
        ) { pageNumber ->
            ThumbnailItem(
                pageNumber = pageNumber,
                isSelected = pageNumber == currentPage,
                onClick = { onPageSelected(pageNumber) },
                modifier = Modifier
                    .testTag(PageThumbnailPanelTestTags.ITEM_PREFIX + pageNumber)
                    .semantics { selected = (pageNumber == currentPage) }
            )
        }
    }
}

/**
 * [PageThumbnailPanel] / [ThumbnailItem] 실노드 식별을 위한 테스트 전용 태그.
 *
 * 프로덕션 동작·레이아웃에 영향을 주지 않는다 ([androidx.compose.ui.platform.testTag] 는
 * semantics 메타데이터만 부여).
 */
object PageThumbnailPanelTestTags {
    /** 패널 [LazyColumn] 자체의 태그. */
    const val PANEL: String = "page_thumbnail_panel"

    /** 개별 항목 태그 접두 — `ITEM_PREFIX + pageNumber` (1-based). */
    const val ITEM_PREFIX: String = "page_thumbnail_item_"
}

// Preview - Single Page
@Preview(showBackground = true, heightDp = 600, widthDp = 120)
@Composable
fun PageThumbnailPanelSinglePreview() {
    DocunoteTheme {
        PageThumbnailPanel(
            currentPage = 1,
            totalPages = 1,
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
            currentPage = 2,
            totalPages = 5,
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
            currentPage = 7,
            totalPages = 15,
            onPageSelected = {}
        )
    }
}
