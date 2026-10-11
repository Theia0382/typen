package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/**
 * 페이지 삭제 확인 다이얼로그 (조건부 확인 — 참고: editor Spec §8.7.7).
 *
 * # 표시 시점
 *
 * INSERT 탭 "페이지 삭제" 버튼 tap 시점에 스냅숏한 삭제 대상(사이드바 하이라이트 페이지 —
 * `EditorViewModel.deletePageTarget`)에 파괴될 콘텐츠(표시 텍스트 또는 overlays)가 있으면
 * (`DeletePageTarget.contentEmpty == false`) 호출자(EditorScreen)가 본 다이얼로그를 표시한다. 콘텐츠가 없는 빈 페이지는 무마찰 즉시 삭제라
 * 본 다이얼로그를 거치지 않는다 — 그 분기 판정은 호출자 책임이며 본 Composable 은 표시된
 * 이후의 확인/취소만 담당한다.
 *
 * # 동작
 *
 * `EditorCommand.DeletePage` 는 파괴적 명령이며 Undo 로만 복원된다 — "삭제" 버튼을
 * [DeleteConfirmDialog][com.starpiece.docunote.presentation.compose.screens.library.dialogs.DeleteConfirmDialog]
 * 와 동형으로 [MaterialTheme.colorScheme.error] 강조 색으로 표시한다. 확인 시 [onConfirm],
 * 취소 / 외부 클릭 시 [onDismiss].
 *
 * @param targetPageNumber 대상 페이지의 1-based 평탄 번호(같은 스냅숏의 `DeletePageTarget.pageNumber`).
 *   `null` 이면 번호 없는 문면으로 낙하한다.
 * @param onConfirm 삭제 확정 콜백 — 호출자가 같은 스냅숏의 페이지로 `EditorViewModel.deletePage` 를
 *   부른다.
 * @param onDismiss 취소 / 외부 클릭 콜백.
 */
@Composable
fun DeletePageConfirmDialog(
    targetPageNumber: Int?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("페이지 삭제") },
        text = {
            val target = if (targetPageNumber != null) "$targetPageNumber 페이지" else "이 페이지"
            Text("${target}를 삭제하시겠습니까?\n페이지에 표시된 텍스트와 그림이 함께 삭제됩니다.\n이 작업은 Undo 로만 되돌릴 수 있습니다.")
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
