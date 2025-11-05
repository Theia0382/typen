package com.starpiece.docunote.ui.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.presentation.viewstate.FormattingViewState
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * HOME 탭 컨텐츠 (텍스트 서식 도구)
 *
 * Phase 2 Stage 2: UI Shell 마이그레이션
 *
 * 책임:
 * - Bold, Italic, Underline 토글 버튼
 * - 텍스트 정렬 버튼 (Left, Center, Right, Justify) - Phase 2 기본 구조
 * - 글꼴 크기, 글꼴 선택 (Phase 2 기본 구조)
 *
 * Phase 2 간소화:
 * - 서식 버튼만 구현, 정렬 버튼은 TODO 주석
 * - Preview로 시각적 상태 확인 가능
 *
 * Phase 3 확장:
 * - 글꼴 선택 드롭다운
 * - 글꼴 크기 슬라이더
 * - 색상 선택기
 *
 * @param formattingState 현재 서식 상태
 * @param onFormatChanged 서식 변경 콜백
 * @param onAlignmentChanged 정렬 변경 콜백
 * @param modifier Modifier
 */
@Composable
fun HomeTab(
    formattingState: FormattingViewState,
    onFormatChanged: (SimpleTextFormat) -> Unit,
    onAlignmentChanged: (TextAlignment) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 서식 섹션
        Text(
            text = "서식",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Bold, Italic, Underline 버튼
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Bold 버튼
            IconButton(
                onClick = {
                    val newFormat = formattingState.currentFormat.copy(
                        isBold = !formattingState.currentFormat.isBold
                    )
                    onFormatChanged(newFormat)
                }
            ) {
                Icon(
                    imageVector = Icons.Default.FormatBold,
                    contentDescription = "Bold",
                    tint = if (formattingState.currentFormat.isBold)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            }

            // Italic 버튼
            IconButton(
                onClick = {
                    val newFormat = formattingState.currentFormat.copy(
                        isItalic = !formattingState.currentFormat.isItalic
                    )
                    onFormatChanged(newFormat)
                }
            ) {
                Icon(
                    imageVector = Icons.Default.FormatItalic,
                    contentDescription = "Italic",
                    tint = if (formattingState.currentFormat.isItalic)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            }

            // Underline 버튼
            IconButton(
                onClick = {
                    val newFormat = formattingState.currentFormat.copy(
                        isUnderline = !formattingState.currentFormat.isUnderline
                    )
                    onFormatChanged(newFormat)
                }
            ) {
                Icon(
                    imageVector = Icons.Default.FormatUnderlined,
                    contentDescription = "Underline",
                    tint = if (formattingState.currentFormat.isUnderline)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 정렬 섹션 (Phase 2 기본 구조)
        Text(
            text = "정렬",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // TODO: 정렬 버튼 구현 (Left, Center, Right, Justify)
        // Phase 3에서 FormatAlignLeft, FormatAlignCenter, FormatAlignRight, FormatAlignJustify 아이콘 사용
    }
}

/**
 * HomeTab Preview (기본 상태)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun HomeTabPreview() {
    DocunoteTheme {
        HomeTab(
            formattingState = FormattingViewState(
                currentFormat = SimpleTextFormat(isBold = false, isItalic = false, isUnderline = false)
            ),
            onFormatChanged = {},
            onAlignmentChanged = {}
        )
    }
}

/**
 * HomeTab Preview (Bold 활성)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun HomeTabBoldPreview() {
    DocunoteTheme {
        HomeTab(
            formattingState = FormattingViewState(
                currentFormat = SimpleTextFormat(isBold = true, isItalic = false, isUnderline = false)
            ),
            onFormatChanged = {},
            onAlignmentChanged = {}
        )
    }
}

/**
 * HomeTab Preview (모든 서식 활성)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun HomeTabAllFormatsPreview() {
    DocunoteTheme {
        HomeTab(
            formattingState = FormattingViewState(
                currentFormat = SimpleTextFormat(isBold = true, isItalic = true, isUnderline = true)
            ),
            onFormatChanged = {},
            onAlignmentChanged = {}
        )
    }
}

/**
 * HomeTab Dark Preview
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun HomeTabDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        HomeTab(
            formattingState = FormattingViewState(
                currentFormat = SimpleTextFormat(isBold = true, isItalic = false, isUnderline = true)
            ),
            onFormatChanged = {},
            onAlignmentChanged = {}
        )
    }
}
