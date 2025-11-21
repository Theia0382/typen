package com.starpiece.docunote.presentation.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.compose.preview.FontScalePreviews
import com.starpiece.docunote.presentation.compose.preview.LightDarkPreviews
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * Docunote 앱의 기본 버튼 컴포넌트
 *
 * @param text 버튼 텍스트
 * @param onClick 클릭 이벤트 핸들러
 * @param modifier Modifier
 * @param enabled 활성화 상태
 * @param icon 선택적 아이콘
 * @param contentPadding 내부 패딩
 */
@Composable
fun DocunoteButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding
    ) {
        if (icon != null) {
            icon()
            Spacer(modifier = Modifier.size(ButtonDefaults.IconSpacing))
        }
        Text(text)
    }
}

/**
 * Docunote 앱의 보조 버튼 (Outlined)
 */
@Composable
fun DocunoteOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding
    ) {
        if (icon != null) {
            icon()
            Spacer(modifier = Modifier.size(ButtonDefaults.IconSpacing))
        }
        Text(text)
    }
}

/**
 * Docunote 앱의 텍스트 버튼
 */
@Composable
fun DocunoteTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding
    ) {
        if (icon != null) {
            icon()
            Spacer(modifier = Modifier.size(ButtonDefaults.IconSpacing))
        }
        Text(text)
    }
}

// ===== Preview =====

/**
 * 기본 프리뷰: Light/Dark 모드 테스트
 *
 * Before: 2개의 @Preview 어노테이션 필요
 * After: @LightDarkPreviews 1개로 대체
 */
@LightDarkPreviews
@Composable
private fun DocunoteButtonPreview() {
    DocunoteTheme {
        Surface {
            Column(
                modifier = Modifier.height(300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DocunoteButton(
                    text = "Primary Button",
                    onClick = {}
                )

                DocunoteButton(
                    text = "With Icon",
                    onClick = {},
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    }
                )

                DocunoteButton(
                    text = "Disabled",
                    onClick = {},
                    enabled = false
                )

                DocunoteOutlinedButton(
                    text = "Outlined Button",
                    onClick = {}
                )

                DocunoteTextButton(
                    text = "Text Button",
                    onClick = {}
                )
            }
        }
    }
}

/**
 * 폰트 스케일 프리뷰: 접근성 테스트
 *
 * 버튼 텍스트가 큰 폰트에서도 올바르게 표시되는지 확인
 */
@FontScalePreviews
@Composable
private fun DocunoteButtonFontScalePreview() {
    DocunoteTheme {
        Surface {
            Column(
                modifier = Modifier.height(200.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DocunoteButton(
                    text = "Button with Long Text",
                    onClick = {}
                )

                DocunoteOutlinedButton(
                    text = "Outlined Button",
                    onClick = {}
                )
            }
        }
    }
}
