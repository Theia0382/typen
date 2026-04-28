package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.compose.navigation.AppRoutes

/**
 * Library 화면 placeholder.
 *
 * Library Module HLD v1.0 §6.2의 Library 진입점. 본 이슈(DOCUNOTE-132)에서는
 * 인프라 skeleton 검증을 위한 최소 UI만 제공한다.
 *
 * 본 이슈 범위:
 * - "Library (Placeholder)" 타이틀 표시
 * - "새 문서" 버튼 → [onOpenEditor] 콜백으로 [AppRoutes.EDITOR_NEW_ID] 전달
 *
 * 후속 이슈에서 교체:
 * - DOCUNOTE-133: LibraryRepository (데이터 소스)
 * - DOCUNOTE-136: 실제 LibraryScreen UI (그리드/리스트, AppBar, FAB 등)
 *
 * SRP: Compose Composable은 UI 표시 + 사용자 액션 콜백만 담당. NavController 직접 의존 0
 * (콜백으로 호출자에게 위임).
 *
 * @param onOpenEditor Editor 진입 콜백. itemId 인자 (LibraryItem.id 또는 [AppRoutes.EDITOR_NEW_ID])
 * @param modifier Compose Modifier
 */
@Composable
fun LibraryPlaceholderScreen(
    onOpenEditor: (itemId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Library (Placeholder)",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "DOCUNOTE-132 인프라 검증용. DOCUNOTE-136에서 실제 LibraryScreen으로 교체됩니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = { onOpenEditor(AppRoutes.EDITOR_NEW_ID) },
            ) {
                Text(text = "새 문서")
            }
        }
    }
}
