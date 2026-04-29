package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Editor 화면 상단 AppBar (DOCUNOTE-138, DOCUNOTE-99 Stage 4 확장).
 *
 * # 책임
 *
 * - 현재 문서 [displayName] 표시 (LibraryItem.displayName SSoT)
 * - 뒤로가기 버튼 → [onNavigateUp] (NavController.popBackStack)
 * - 저장 중 spinner 표시 ([saving])
 * - **DOCUNOTE-99 Stage 4 (D10)**: overflow ⋮ → "PDF로 내보내기" 메뉴 (D2 Editor 진입점)
 *
 * # 자동 저장 정책 (DOCUNOTE-138 Planning P1)
 *
 * 저장 버튼 / dirty asterisk 모두 부재 — 자동 저장 (debounce 2초 + 종료/onPause flush) 가
 * 사용자에게 영속성을 자연스럽게 보장한다. UI 점유 최소.
 *
 * # 디자인 결정 (DOCUNOTE-138 §2.5)
 *
 * - Material 3 [TopAppBar] (CenterAligned 미사용 — 일반 좌측 정렬)
 * - saving spinner: 24dp `CircularProgressIndicator` 우측 끝, padding-end 12dp
 * - displayName 한 줄 표시 + ellipsis (긴 이름 화면 깨짐 방지)
 *
 * # DOCUNOTE-99 Stage 4 — overflow 메뉴 (Planning §3.7.3)
 *
 * actions 슬롯에 saving spinner 우측으로 [Icons.Filled.MoreVert] IconButton + [DropdownMenu]
 * 추가. 메뉴 항목은 1개 ("PDF로 내보내기", [Icons.Filled.PictureAsPdf]) — 향후 (Phase 3+)
 * 항목 추가 가능성에 대비한 일반화된 overflow 패턴.
 *
 * | 위치 | 텍스트 | leadingIcon | 동작 |
 * |---|---|---|---|
 * | 1 | PDF로 내보내기 | [Icons.Filled.PictureAsPdf] | [onPdfExport] 호출 |
 *
 * 메뉴 클릭 시 즉시 `menuExpanded = false` → 콜백 호출. 호출자(EditorScreenHost) 가 SAF
 * launcher 를 트리거한다 (Planning §12.5 Editor 직접 호출 — 메모리 Document 사용).
 *
 * # 호출자
 *
 * [EditorScreenHost] 내부 `Scaffold(topBar = ...)` 만 호출. 다른 화면에서 재사용 불가
 * (책임 한정).
 *
 * @param displayName 현재 문서 이름 ([com.starpiece.docunote.domain.library.model.LibraryItem.displayName])
 * @param saving 저장 중 여부 — true 시 spinner 표시
 * @param onNavigateUp 뒤로가기 액션 (NavController.popBackStack)
 * @param onPdfExport "PDF로 내보내기" 메뉴 콜백 (DOCUNOTE-99 D10) — 호출자가 SAF
 *   `CreateDocument(application/pdf)` launcher 를 트리거하고 [PdfExporter.export] 직접 호출
 * @param modifier Compose Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorAppBar(
    displayName: String,
    saving: Boolean,
    onNavigateUp: () -> Unit,
    onPdfExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        title = {
            Text(
                text = displayName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = onNavigateUp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "뒤로가기",
                )
            }
        },
        actions = {
            if (saving) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
            // DOCUNOTE-99 Stage 4 — overflow ⋮ + DropdownMenu (D10)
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
                        text = { Text("PDF로 내보내기") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.PictureAsPdf,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onPdfExport()
                        },
                    )
                }
            }
        },
        modifier = modifier,
    )
}
