package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Editor 화면 상단 AppBar (DOCUNOTE-138, Planning P3 / P8).
 *
 * # 책임
 *
 * - 현재 문서 [displayName] 표시 (LibraryItem.displayName SSoT)
 * - 뒤로가기 버튼 → [onNavigateUp] (NavController.popBackStack)
 * - 저장 중 spinner 표시 ([saving])
 *
 * # 자동 저장 정책 (Planning P1)
 *
 * 저장 버튼 / dirty asterisk 모두 부재 — 자동 저장 (debounce 2초 + 종료/onPause flush) 가
 * 사용자에게 영속성을 자연스럽게 보장한다. UI 점유 최소.
 *
 * # 디자인 결정 (Planning §2.5)
 *
 * - Material 3 [TopAppBar] (CenterAligned 미사용 — 일반 좌측 정렬)
 * - saving spinner: 24dp `CircularProgressIndicator` 우측 끝, padding-end 12dp
 * - displayName 한 줄 표시 + ellipsis (긴 이름 화면 깨짐 방지)
 *
 * # 호출자
 *
 * [EditorScreenHost] 내부 `Scaffold(topBar = ...)` 만 호출. 다른 화면에서 재사용 불가
 * (책임 한정).
 *
 * @param displayName 현재 문서 이름 ([com.starpiece.docunote.domain.library.model.LibraryItem.displayName])
 * @param saving 저장 중 여부 — true 시 spinner 표시
 * @param onNavigateUp 뒤로가기 액션 (NavController.popBackStack)
 * @param modifier Compose Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorAppBar(
    displayName: String,
    saving: Boolean,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
        },
        modifier = modifier,
    )
}
