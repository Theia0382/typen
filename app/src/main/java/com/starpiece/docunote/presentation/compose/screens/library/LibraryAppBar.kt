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
 * Library 화면 상단 AppBar (DOCUNOTE-136 Stage 1, DOCUNOTE-137 Stage 3 확장).
 *
 * # 책임
 *
 * - 제목 "라이브러리" 표시 (DOCUNOTE-136 Planning P4 / P10 한국어 통일)
 * - Import 액션 IconButton 노출 ([Icons.Outlined.FileDownload], DOCUNOTE-137 D7)
 *
 * # DOCUNOTE-137 Stage 3 (Planning §3.4.6 / D7)
 *
 * Import 는 외부 `.dnote` 파일을 라이브러리에 가져오는 동작이므로 시각 메타포는 "다운로드".
 * 카드 메뉴의 "내보내기"([androidx.compose.material.icons.filled.FileUpload], D11) 와 시각적
 * 대칭을 이룬다 (Outlined ↔ Filled 차이는 Top-level vs item-level 컨텍스트 구분).
 *
 * # SRP
 *
 * 본 Composable 은 정적 UI 만 표시한다 — `onImport` 콜백 호출까지만 담당하며,
 * SAF launcher 결선 및 [com.starpiece.docunote.domain.library.repository.LibraryRepository
 * .importFromStream] 호출은 호출자([com.starpiece.docunote.presentation.compose.screens
 * .library.LibraryScreen]) 의 책임 (Stage 3 Planning §3.4.7).
 *
 * @param onImport AppBar 의 Import 액션 클릭 콜백 — 호출자가 SAF
 *   [androidx.activity.result.contract.ActivityResultContracts.OpenDocument] launcher 트리거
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
