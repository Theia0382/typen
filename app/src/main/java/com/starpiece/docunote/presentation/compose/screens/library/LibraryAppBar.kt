package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Library 화면 상단 AppBar (DOCUNOTE-136 Stage 1, Planning §3.3 / P4 / P9).
 *
 * # 책임
 *
 * - 제목 "라이브러리" 표시 (Planning P4 / P10 한국어 통일)
 *
 * # 본 이슈 범위 (DOCUNOTE-136)
 *
 * - 제목 표시만 — 액션 버튼 없음
 *
 * # 후속 이슈
 *
 * - 검색 / 정렬 / Import 액션은 Library Module HLD §10.2 v1.1+ 에서 추가 (YAGNI)
 *
 * # 디자인 결정
 *
 * - Material 3 [TopAppBar] (좌측 정렬)
 * - 제목은 [com.starpiece.docunote.presentation.compose.screens.editor.EditorAppBar]와 동일하게
 *   `MaterialTheme.typography` 기본값 사용 — 별도 스타일 지정 없음
 *
 * # SRP
 *
 * Composable 은 정적 UI 만 표시. 콜백 없음 (본 이슈에서는 액션 부재).
 *
 * @param modifier Compose Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryAppBar(modifier: Modifier = Modifier) {
    TopAppBar(
        title = {
            Text(text = "라이브러리")
        },
        modifier = modifier,
    )
}
