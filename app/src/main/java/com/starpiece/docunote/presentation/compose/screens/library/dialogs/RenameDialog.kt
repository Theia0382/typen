package com.starpiece.docunote.presentation.compose.screens.library.dialogs

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.starpiece.docunote.presentation.compose.components.OutlinedStateTextField

/**
 * 라이브러리 항목 이름 변경 다이얼로그.
 *
 * # 책임
 *
 * - 현재 `displayName` 을 초깃값으로 보유한 한 줄 이름 칸 표시 — 상태 기반 외곽선 필드
 *   ([OutlinedStateTextField])
 * - 사용자 입력의 유효성 (blank 아님 + 기존과 다름) 에 따라 "확인" 버튼 활성/비활성
 * - 확인 시 trim 된 새 이름을 [onConfirm] 으로 전달
 * - 취소 / 외부 클릭 시 [onDismiss] 호출
 *
 * # 유효성 정책
 *
 * - blank → "확인" 비활성 + 오류 표시(보조 문구 · 오류 의미 속성 `"이름을 입력해 주세요"`)
 * - `initialName` 과 동일 → "확인" 비활성 (변경 사항 없음 UX 회피)
 * - 그 외 → "확인" 활성
 *
 * # 한 줄 칸
 *
 * 다중 라인 입력은 파일명 부적합 + UI 안정성 저하로 차단한다.
 *
 * # 상태 기반 칸
 *
 * 칸 텍스트는 [TextFieldState] 다. 붙여넣기(하드웨어 Ctrl+V · 텍스트 메뉴) · IME 명령(한글 조합
 * 확정 포함) · 하드웨어 키가 모두 이 한 상태를 편집하고 IME 연결이 그 상태를 직접 읽고 쓰므로,
 * 붙여넣기 직후 다음 재구성 전에 도착한 IME 편집 명령이 붙여넣기 전 이름을 다시 올려 붙여넣기를
 * 지우는 경로가 없다. 완료 동작은 지정하지 않는다 — 한 줄 칸의 하드웨어 Enter 는 기본 동작이 없다.
 *
 * # 책임 분리
 *
 * 본 Composable 은 입력 검증 + 콜백 호출까지만 담당한다. 실제 [LibraryRepository.rename]
 * 호출 / 결과 토스트 / Dialog dismiss 는 [com.starpiece.docunote.presentation.compose
 * .screens.library.LibraryScreen] 에서 결선한다.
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
    val state = remember(initialName) { TextFieldState(initialName) }
    val input = state.text.toString()
    val trimmed = input.trim()
    val isBlank = trimmed.isEmpty()
    val isUnchanged = trimmed == initialName.trim()
    val isValid = !isBlank && !isUnchanged

    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text("이름 변경") },
        text = {
            OutlinedStateTextField(
                state = state,
                label = "새 이름",
                modifier = Modifier.fillMaxWidth(),
                isError = isBlank,
                errorMessage = "이름을 입력해 주세요",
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
