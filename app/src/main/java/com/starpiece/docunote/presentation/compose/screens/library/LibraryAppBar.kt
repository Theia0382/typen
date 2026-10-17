package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * Library 화면 상단 AppBar.
 *
 * # 책임
 *
 * - 제목 "라이브러리" 표시
 * - Import 액션 IconButton 노출 ([Icons.Outlined.FileDownload])
 * - 맨 오른쪽 더보기 버튼([Icons.Filled.MoreVert], 설명 "더보기") + 메뉴 — 항목 "오픈소스 라이선스" 하나
 *
 * # Import 액션
 *
 * Import 는 외부 `.dnote` 파일을 라이브러리에 가져오는 동작이므로 시각 메타포는 "다운로드".
 * 카드 메뉴의 "내보내기"([androidx.compose.material.icons.filled.FileUpload]) 와 시각적
 * 대칭을 이룬다 (Outlined ↔ Filled 차이는 Top-level vs item-level 컨텍스트 구분).
 *
 * # 더보기 메뉴
 *
 * 앱 바 동작의 마지막(가져오기 오른쪽)에 둔다. 메뉴 열림은 이 앱 바의 화면 상태이고, 항목을 누르면 메뉴를 닫은 뒤
 * 콜백을 부른다(카드 메뉴와 같은 꼴 — [LibraryItemCard]).
 *
 * # SRP
 *
 * 본 Composable 은 앱 바 UI 와 더보기 메뉴의 열림 상태만 다룬다 — 동작은 `onImport` · `onOpenLicenses` 콜백 호출까지만 담당한다. 선택기를 띄우는 것은
 * 호출자([com.starpiece.docunote.presentation.compose.screens.library.LibraryScreen])이고, 선택기 결과의
 * [com.starpiece.docunote.domain.library.repository.LibraryRepository.importFromStream] 호출은 SAF 결선
 * 컴포넌트([com.starpiece.docunote.presentation.saf.SafDocumentTransfers])의 몫이다. 라이선스 화면 이동은 내비게이션
 * 호스트가 한다.
 *
 * @param onImport AppBar 의 Import 액션 클릭 콜백 — 호출자가 SAF [OpenableOpenDocument]
 *   launcher 트리거
 * @param onOpenLicenses 더보기 메뉴 "오픈소스 라이선스" 클릭 콜백
 * @param modifier Compose Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryAppBar(
    onImport: () -> Unit,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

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
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "더보기",
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(text = "오픈소스 라이선스") },
                        onClick = {
                            menuExpanded = false
                            onOpenLicenses()
                        },
                    )
                }
            }
        },
        modifier = modifier,
    )
}
