package com.starpiece.docunote.presentation.compose.components

import android.content.res.Configuration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.tooling.preview.Preview
import com.starpiece.docunote.presentation.compose.preview.LightDarkPreviews
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * Docunote 앱의 확인 다이얼로그
 *
 * @param title 제목
 * @param message 메시지
 * @param onConfirm 확인 버튼 클릭
 * @param onDismiss 취소 또는 닫기
 * @param confirmText 확인 버튼 텍스트
 * @param dismissText 취소 버튼 텍스트
 */
@Composable
fun DocunoteAlertDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = "확인",
    dismissText: String = "취소"
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            DocunoteTextButton(
                text = confirmText,
                onClick = onConfirm
            )
        },
        dismissButton = {
            DocunoteTextButton(
                text = dismissText,
                onClick = onDismiss
            )
        }
    )
}

// ===== Preview =====

@LightDarkPreviews
@Composable
private fun DocunoteDialogPreview() {
    DocunoteTheme {
        DocunoteAlertDialog(
            title = "Delete Document?",
            message = "Are you sure you want to delete this document? This action cannot be undone.",
            onConfirm = {},
            onDismiss = {}
        )
    }
}
