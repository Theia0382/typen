package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties

/**
 * 저장 실패 복구 제안 다이얼로그.
 *
 * # 필수 선택
 *
 * 뒤로가기·바깥 클릭으로 닫히지 않는다 — [DialogProperties] 의 `dismissOnBackPress` /
 * `dismissOnClickOutside` 를 모두 `false` 로 고정한다. 편집 세션(`EditorContent`)이
 * composition 되기 전에 사용자가 [onRecover](복구) 또는 [onDiscard](폐기) 중 하나를 명시
 * 선택하게 강제하는 것이 이 다이얼로그의 존재 이유다 — 선택 전에는 자동 저장이 기동하지
 * 않는다. 다만 Library 이름 변경이 본 파일 수정 시각을 바꾸면 다음 진입의 제시 판정이
 * 미선택 사이드카를 지운다.
 *
 * @param message 표시할 본문 — 실패 시각·사유(+ 재진입 로드 실패라면 그 사유까지 병기)를
 *   조합한 값. 문면 조립 자체는 이 Composable 의 책임이 아니다(호출자가 순수 함수로
 *   조립해 넘긴다).
 * @param onRecover "복구" 선택 콜백
 * @param onDiscard "폐기" 선택 콜백 — destructive 동작이므로 [MaterialTheme.colorScheme.error]
 *   색상을 사용한다
 * @param modifier Compose Modifier
 */
@Composable
fun RecoveryProposalDialog(
    message: String,
    onRecover: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = { /* 필수 선택 — 바깥 클릭/뒤로가기로 닫히지 않는다 */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        title = { Text(text = "저장 실패 복구") },
        text = { Text(text = message) },
        confirmButton = {
            TextButton(onClick = onRecover) {
                Text(text = "복구")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDiscard,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(text = "폐기")
            }
        },
    )
}
