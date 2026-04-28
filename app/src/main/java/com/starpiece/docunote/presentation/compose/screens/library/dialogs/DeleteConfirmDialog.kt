package com.starpiece.docunote.presentation.compose.screens.library.dialogs

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 라이브러리 항목 삭제 확인 다이얼로그 (DOCUNOTE-137 Stage 2, Planning §3.4.5).
 *
 * # 책임
 *
 * - 삭제 대상의 `displayName` 을 명확히 표시 + "되돌릴 수 없습니다" 경고
 * - "삭제" 버튼은 destructive 동작이므로 [MaterialTheme.colorScheme.error] 색상 사용
 * - 확인 시 [onConfirm], 취소 / 외부 클릭 시 [onDismiss]
 *
 * # 책임 분리
 *
 * 본 Composable 은 사용자 확인까지만 담당한다. 실제 [LibraryRepository.delete] 호출 /
 * 인덱스 갱신 / Dialog dismiss 는 [com.starpiece.docunote.presentation.compose
 * .screens.library.LibraryScreen] 에서 결선한다 (Stage 3).
 *
 * @param displayName 삭제 대상 [com.starpiece.docunote.domain.library.model.LibraryItem.displayName]
 * @param onConfirm 삭제 확정 콜백
 * @param onDismiss 취소 / 외부 클릭 콜백
 * @param modifier Compose Modifier
 */
@Composable
fun DeleteConfirmDialog(
    displayName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text("문서 삭제") },
        text = {
            Text("\"$displayName\" 을(를) 삭제하시겠습니까?\n이 작업은 되돌릴 수 없습니다.")
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text("삭제")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        },
    )
}
