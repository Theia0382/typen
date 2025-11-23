package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.StrikethroughS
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
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import androidx.compose.ui.graphics.Color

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
 * ## Stage 5: StateFlow 통합 검증 및 최적화
 *
 * **Recomposition 최적화**:
 * - ToolbarPanel에서 derivedStateOf로 추출한 개별 boolean 속성 수신
 * - 각 서식 속성 변경 시 해당 버튼만 recomposition
 * - currentFormat은 copy() 작업용으로만 사용
 *
 * @param isBold Bold 상태 (derivedStateOf 추출)
 * @param isItalic Italic 상태 (derivedStateOf 추출)
 * @param isUnderline Underline 상태 (derivedStateOf 추출)
 * @param isStrikethrough Strikethrough 상태 (derivedStateOf 추출)
 * @param currentFormat 현재 서식 (copy 작업용)
 * @param onFormatChanged 서식 변경 콜백
 * @param onAlignmentChanged 정렬 변경 콜백
 * @param onColorSelected 텍스트 색상 선택 콜백 (DOCUNOTE-36)
 * @param modifier Modifier
 */
@Composable
fun HomeTab(
    isBold: Boolean,
    isItalic: Boolean,
    isUnderline: Boolean,
    isStrikethrough: Boolean,
    currentFormat: SimpleTextFormat,
    onFormatChanged: (SimpleTextFormat) -> Unit,
    onAlignmentChanged: (TextAlignment) -> Unit,
    onColorSelected: (Int) -> Unit,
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

        // Bold, Italic, Underline 버튼 (Stage 5: 개별 속성 사용)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Bold 버튼
            IconButton(
                onClick = {
                    val newFormat = currentFormat.copy(isBold = !isBold)
                    onFormatChanged(newFormat)
                }
            ) {
                Icon(
                    imageVector = Icons.Default.FormatBold,
                    contentDescription = "Bold",
                    tint = if (isBold)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            }

            // Italic 버튼
            IconButton(
                onClick = {
                    val newFormat = currentFormat.copy(isItalic = !isItalic)
                    onFormatChanged(newFormat)
                }
            ) {
                Icon(
                    imageVector = Icons.Default.FormatItalic,
                    contentDescription = "Italic",
                    tint = if (isItalic)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            }

            // Underline 버튼
            IconButton(
                onClick = {
                    val newFormat = currentFormat.copy(isUnderline = !isUnderline)
                    onFormatChanged(newFormat)
                }
            ) {
                Icon(
                    imageVector = Icons.Default.FormatUnderlined,
                    contentDescription = "Underline",
                    tint = if (isUnderline)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            }

            // Strikethrough 버튼
            IconButton(
                onClick = {
                    val newFormat = currentFormat.copy(isStrikethrough = !isStrikethrough)
                    onFormatChanged(newFormat)
                }
            ) {
                Icon(
                    imageVector = Icons.Default.StrikethroughS,
                    contentDescription = "Strikethrough",
                    tint = if (isStrikethrough)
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

        // Phase 3에서 정렬 버튼 구현 예정 (FormatAlignLeft, FormatAlignCenter, FormatAlignRight, FormatAlignJustify 아이콘 사용)

        Spacer(modifier = Modifier.height(8.dp))

        // 텍스트 색상 섹션 (DOCUNOTE-36)
        Text(
            text = "텍스트 색상",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 3x4 Color Grid - Tab Column 전체 너비 활용
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextColors.palette.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { color ->
                        ColorButton(
                            color = color.toArgb(),
                            selected = color.toArgb() == currentFormat.color,
                            onClick = { onColorSelected(color.toArgb()) },
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * HomeTab Preview (기본 상태)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun HomeTabPreview() {
    val format = SimpleTextFormat(isBold = false, isItalic = false, isUnderline = false, isStrikethrough = false)
    DocunoteTheme {
        HomeTab(
            isBold = false,
            isItalic = false,
            isUnderline = false,
            isStrikethrough = false,
            currentFormat = format,
            onFormatChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {}
        )
    }
}

/**
 * HomeTab Preview (Bold 활성)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun HomeTabBoldPreview() {
    val format = SimpleTextFormat(isBold = true, isItalic = false, isUnderline = false, isStrikethrough = false)
    DocunoteTheme {
        HomeTab(
            isBold = true,
            isItalic = false,
            isUnderline = false,
            isStrikethrough = false,
            currentFormat = format,
            onFormatChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {}
        )
    }
}

/**
 * HomeTab Preview (모든 서식 활성)
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun HomeTabAllFormatsPreview() {
    val format = SimpleTextFormat(isBold = true, isItalic = true, isUnderline = true, isStrikethrough = true)
    DocunoteTheme {
        HomeTab(
            isBold = true,
            isItalic = true,
            isUnderline = true,
            isStrikethrough = true,
            currentFormat = format,
            onFormatChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {}
        )
    }
}

/**
 * HomeTab Dark Preview
 */
@Preview(showBackground = true, widthDp = 240)
@Composable
fun HomeTabDarkPreview() {
    val format = SimpleTextFormat(isBold = true, isItalic = false, isUnderline = true, isStrikethrough = false)
    DocunoteTheme(darkTheme = true) {
        HomeTab(
            isBold = true,
            isItalic = false,
            isUnderline = true,
            isStrikethrough = false,
            currentFormat = format,
            onFormatChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {}
        )
    }
}
