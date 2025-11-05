package com.starpiece.docunote.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * Docunote 앱의 텍스트 입력 필드
 *
 * @param value 현재 텍스트 값
 * @param onValueChange 값 변경 콜백
 * @param modifier Modifier
 * @param label 라벨 텍스트
 * @param placeholder 플레이스홀더 텍스트
 * @param isError 에러 상태
 * @param errorMessage 에러 메시지
 * @param enabled 활성화 상태
 * @param singleLine 단일 라인 여부
 */
@Composable
fun DocunoteTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    isError: Boolean = false,
    errorMessage: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true
) {
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = if (label != null) {{ Text(label) }} else null,
            placeholder = if (placeholder != null) {{ Text(placeholder) }} else null,
            isError = isError,
            enabled = enabled,
            singleLine = singleLine,
            modifier = Modifier.fillMaxWidth()
        )

        if (isError && errorMessage != null) {
            Text(
                text = errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

// ===== Preview =====

@Preview(name = "Light - TextFields", showBackground = true)
@Preview(name = "Dark - TextFields", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DocunoteTextFieldPreview() {
    DocunoteTheme {
        Surface {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                var text1 by remember { mutableStateOf("") }
                DocunoteTextField(
                    value = text1,
                    onValueChange = { text1 = it },
                    label = "Label",
                    placeholder = "Enter text..."
                )

                var text2 by remember { mutableStateOf("Error text") }
                DocunoteTextField(
                    value = text2,
                    onValueChange = { text2 = it },
                    label = "With Error",
                    isError = true,
                    errorMessage = "This field has an error"
                )

                var text3 by remember { mutableStateOf("Disabled") }
                DocunoteTextField(
                    value = text3,
                    onValueChange = { text3 = it },
                    label = "Disabled",
                    enabled = false
                )
            }
        }
    }
}
