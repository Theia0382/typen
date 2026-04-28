package com.starpiece.docunote.presentation.compose.screens.library.dialogs

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * 라이브러리 항목 이름 변경 다이얼로그 (DOCUNOTE-137 Stage 2, Planning §3.4.4, D2).
 *
 * # 책임
 *
 * - 현재 `displayName` 을 초깃값으로 보유한 [OutlinedTextField] 표시
 * - 사용자 입력의 유효성 (blank 아님 + 기존과 다름) 에 따라 "확인" 버튼 활성/비활성
 * - 확인 시 trim 된 새 이름을 [onConfirm] 으로 전달
 * - 취소 / 외부 클릭 시 [onDismiss] 호출
 *
 * # 유효성 정책 (Planning §3.4.4)
 *
 * - blank → "확인" 비활성 + supportingText `"이름을 입력해 주세요"` (사용자 결정 A2)
 * - `initialName` 과 동일 → "확인" 비활성 (변경 사항 없음 UX 회피)
 * - 그 외 → "확인" 활성
 *
 * # `singleLine`
 *
 * 다중 라인 입력은 파일명 부적합 + UI 안정성 저하로 차단한다.
 *
 * # 책임 분리
 *
 * 본 Composable 은 입력 검증 + 콜백 호출까지만 담당한다. 실제 [LibraryRepository.rename]
 * 호출 / 결과 토스트 / Dialog dismiss 는 [com.starpiece.docunote.presentation.compose
 * .screens.library.LibraryScreen] 에서 결선한다 (Stage 3).
 *
 * @param initialName 현재 [com.starpiece.docunote.domain.library.model.LibraryItem.displayName]
 * @param onConfirm 새 이름 확정 콜백 — 인자는 trim 된 사용자 입력
 * @param onDismiss 취소 / 외부 클릭 콜백
 * @param modifier Compose Modifier (호출자 위치 보정용)
 */
@Composable
fun RenameDialog(
    initialName: String,
    onConfirm: (newName: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var input by remember(initialName) { mutableStateOf(initialName) }
    val trimmed = input.trim()
    val isBlank = trimmed.isEmpty()
    val isUnchanged = trimmed == initialName.trim()
    val isValid = !isBlank && !isUnchanged

    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text("이름 변경") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("새 이름") },
                singleLine = true,
                isError = isBlank,
                supportingText = if (isBlank) {
                    { Text("이름을 입력해 주세요") }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(trimmed) },
                enabled = isValid,
            ) {
                Text("확인")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        },
    )
}
