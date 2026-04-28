package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Library 빈 상태 UI (DOCUNOTE-136 Stage 1, DOCUNOTE-140 흡수, Planning §3.5 / P5 / P10).
 *
 * # 책임
 *
 * - 라이브러리에 [com.starpiece.docunote.domain.library.model.LibraryItem] 이 0개일 때 표시
 * - 사용자에게 빈 상태임을 시각적으로 명확히 전달 + 다음 행동 유도
 *
 * # 레이아웃 (Planning §3.5)
 *
 * ```
 * Column(center) {
 *   Icon(Outlined.Description, 80dp, onSurfaceVariant)
 *   Spacer(16dp)
 *   Text("문서가 없습니다", headlineSmall)
 *   Spacer(8dp)
 *   Text("새 문서를 만들어 시작하세요", bodyMedium, onSurfaceVariant)
 * }
 * ```
 *
 * # 디자인 결정
 *
 * - 별도 액션 버튼 미배치: FAB 가 우측 하단에 상시 노출되므로 중복 회피 (KISS, DRY).
 * - 한국어 통일 (Planning P10): "문서가 없습니다" / "새 문서를 만들어 시작하세요".
 * - 아이콘은 Material Icons Extended `Outlined.Description` (Planning P5).
 *
 * # 호출자
 *
 * [LibraryScreen] (Stage 3 도입) 의 빈 라이브러리 분기에서만 호출.
 *
 * @param modifier Compose Modifier — 호출자가 Scaffold padding 적용
 */
@Composable
fun LibraryEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Description,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "문서가 없습니다",
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "새 문서를 만들어 시작하세요",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
