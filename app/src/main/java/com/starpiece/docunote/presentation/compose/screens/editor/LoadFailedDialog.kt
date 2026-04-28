package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/**
 * 문서 로드 실패 다이얼로그 (DOCUNOTE-138, Planning P6).
 *
 * # 표시 시점
 *
 * - LibraryItem 미존재 (`LibraryRepository.get(itemId) == null`)
 * - .dnote 파일 손상 (역직렬화 실패)
 * - I/O 오류 (파일 권한 / FS 오류)
 *
 * # 동작
 *
 * 사용자가 확인 클릭 시 [onDismiss] 호출 → EditorScreenHost 가 popBackStack 으로 Library 복귀.
 *
 * # 디자인 결정 (Planning P6)
 *
 * 사용자 데이터 안전 우선 — 무음 fallback (createEmpty) 대신 명시적 다이얼로그로 사용자에게
 * 상황을 알리고 Library 로 복귀시킨다. AlertDialog 단일, 액션 1개 (확인).
 *
 * @param reason 사용자 표시용 실패 사유 (예: "항목을 찾을 수 없습니다", "문서 열기 실패: ...")
 * @param onDismiss 다이얼로그 종료 + Library 복귀 콜백
 */
@Composable
fun LoadFailedDialog(
    reason: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "문서를 열 수 없습니다") },
        text = { Text(text = reason) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "확인")
            }
        },
    )
}
