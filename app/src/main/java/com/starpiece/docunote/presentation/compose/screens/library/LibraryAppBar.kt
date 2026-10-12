package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Library 화면 상단 AppBar.
 *
 * # 책임
 *
 * - 제목 "라이브러리" 표시
 * - Import 액션 IconButton 노출 ([Icons.Outlined.FileDownload])
 *
 * # Import 액션
 *
 * Import 는 외부 `.dnote` 파일을 라이브러리에 가져오는 동작이므로 시각 메타포는 "다운로드".
 * 카드 메뉴의 "내보내기"([androidx.compose.material.icons.filled.FileUpload]) 와 시각적
 * 대칭을 이룬다 (Outlined ↔ Filled 차이는 Top-level vs item-level 컨텍스트 구분).
 *
 * # SRP
 *
 * 본 Composable 은 정적 UI 만 표시한다 — `onImport` 콜백 호출까지만 담당한다. 선택기를 띄우는 것은
 * 호출자([com.starpiece.docunote.presentation.compose.screens.library.LibraryScreen])이고, 선택기 결과의
 * [com.starpiece.docunote.domain.library.repository.LibraryRepository.importFromStream] 호출은 SAF 결선
 * 컴포넌트([com.starpiece.docunote.presentation.saf.SafDocumentTransfers])의 몫이다.
 *
 * @param onImport AppBar 의 Import 액션 클릭 콜백 — 호출자가 SAF [OpenableOpenDocument]
 *   launcher 트리거
 * @param modifier Compose Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryAppBar(
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        title = {
            Text(text = "라이브러리")
        },
        actions = {
            IconButton(onClick = onImport) {
                Icon(
                    imageVector = Icons.Outlined.FileDownload,
                    contentDescription = "가져오기",
                )
            }
        },
        modifier = modifier,
    )
}
