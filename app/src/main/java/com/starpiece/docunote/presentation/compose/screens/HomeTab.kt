package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * HOME 탭 컨텐츠 (텍스트 서식 도구)
 *
 * 책임:
 * - 폰트 크기 드롭다운
 * - 서식 토글 버튼 4종 (굵게 · 기울임 · 밑줄 · 취소선)
 * - 텍스트 색상 팔레트 ([ColorPaletteSelector])
 * - 정렬 섹션은 제목만 둔다 — 정렬 버튼은 없고 [onAlignmentChanged] 를 호출하지 않는다
 *
 * **파라미터 전달**:
 * - [ToolbarPanel] 이 `formattingState.currentFormat` 의 개별 boolean 속성을 파라미터로 직접 전달한다
 * - 각 서식 속성 변경 시 해당 버튼만 recomposition
 * - currentFormat은 copy() 작업용으로만 사용
 *
 * @param isBold Bold 상태 (`formattingState.currentFormat.isBold`)
 * @param isItalic Italic 상태 (`formattingState.currentFormat.isItalic`)
 * @param isUnderline Underline 상태 (`formattingState.currentFormat.isUnderline`)
 * @param isStrikethrough Strikethrough 상태 (`formattingState.currentFormat.isStrikethrough`)
 * @param currentFontSize 현재 폰트 크기
 * @param currentFormat 현재 서식 (copy 작업용)
 * @param onFormatChanged 서식 변경 콜백
 * @param onFontSizeChanged 폰트 크기 변경 콜백
 * @param onAlignmentChanged 정렬 변경 콜백
 * @param onColorSelected 텍스트 색상 선택 콜백
 * @param onFocusClaimChanged 색상 팔레트 모달 창이 열린 동안의 양보(claim) 신호 — 필수
 *   파라미터(기본값 없음, editor Spec §18.2 [계약]). [ToolbarPanel] 이 그대로 중계한다.
 * @param recentColors 앱 전역 최근 사용 색 목록 (RGB, 최신 우선) — [ColorPaletteSelector] 로
 *   그대로 관통한다. 기본값(`emptyList()`)은 이 탭을 단독 호스팅하는 계약 테스트가 배선 없이도
 *   동작하게 한다
 * @param onRecentColorUsed 최근 행 탭 또는 커스텀 색 편집 팝업 닫힘 시 기록할 RGB 콜백 —
 *   [ColorPaletteSelector] 로 그대로 관통한다. 기본값(`{}`)은 단독 호스팅 계약 테스트가 배선
 *   없이도 동작하게 한다
 * @param documentColorSnapshotProvider 색상 팔레트 스포이드용 효과 없는 문서 그림 provider —
 *   편집 화면이 편집 캔버스에서 받아 내린 것을 팔레트까지 그대로 관통한다. null 이면 팔레트에
 *   "스포이드" 항목이 뜨지 않는다
 * @param modifier Modifier
 */
@Composable
fun HomeTab(
    isBold: Boolean,
    isItalic: Boolean,
    isUnderline: Boolean,
    isStrikethrough: Boolean,
    currentFontSize: Float,
    currentFormat: SimpleTextFormat,
    onFormatChanged: (SimpleTextFormat) -> Unit,
    onFontSizeChanged: (Float) -> Unit,
    onAlignmentChanged: (TextAlignment) -> Unit,
    onColorSelected: (Int) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    recentColors: List<Int> = emptyList(),
    onRecentColorUsed: (Int) -> Unit = {},
    documentColorSnapshotProvider: (() -> DocumentColorSnapshot?)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(ToolbarDimens.PanelContentPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 폰트 크기 섹션
        Text(
            text = "폰트 크기",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FontSizeDropdown(
            currentSize = currentFontSize,
            onSizeSelected = onFontSizeChanged,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(4.dp))

        // 서식 섹션
        Text(
            text = "서식",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Bold · Italic · Underline · Strikethrough 버튼 — 개별 속성을 직접 사용한다.
        // 4×슬롯 SpaceEvenly 배치 — 208dp 콘텐츠 폭 안에서 4번째 아이콘까지 코어스 없이
        // 균등 배치된다.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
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
                    contentDescription = "굵게",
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
                    contentDescription = "기울임",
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
                    contentDescription = "밑줄",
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
                    contentDescription = "취소선",
                    tint = if (isStrikethrough)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 정렬 섹션 기본 구조
        Text(
            text = "정렬",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 정렬 버튼 구현 예정 (FormatAlignLeft, FormatAlignCenter, FormatAlignRight, FormatAlignJustify 아이콘 사용)

        Spacer(modifier = Modifier.height(8.dp))

        // 텍스트 색상 섹션
        Text(
            text = "텍스트 색상",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 인라인 프리셋 3색(검정·빨강·파랑, presetIndices=[0,4,8]) + 팝업 트리거 —
        // 12색 전체 팔레트는 팝업에서 노출된다.
        // 기본 [0,1,2] 를 쓰면 TextColors 의 행 0(무채색 3단계)이 노출돼 색 대비가
        // 0 이 되므로, 각 행의 대표색을 뽑는 [0,4,8] 로 그 손실을 막는다 (§2.2.2).
        ColorPaletteSelector(
            palette = TextColors.palette.flatten().map { it.toArgb() },
            currentColor = currentFormat.color,
            onColorSelected = onColorSelected,
            surfaceTag = "textColor",
            presetIndices = listOf(0, 4, 8),
            onFocusClaimChanged = onFocusClaimChanged,
            recentColors = recentColors,
            onRecentColorUsed = onRecentColorUsed,
            documentColorSnapshotProvider = documentColorSnapshotProvider,
        )
    }
}

/**
 * HomeTab Preview (기본 상태)
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun HomeTabPreview() {
    val format = SimpleTextFormat(isBold = false, isItalic = false, isUnderline = false, isStrikethrough = false)
    DocunoteTheme {
        HomeTab(
            isBold = false,
            isItalic = false,
            isUnderline = false,
            isStrikethrough = false,
            currentFontSize = format.fontSize,
            currentFormat = format,
            onFormatChanged = {},
            onFontSizeChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * HomeTab Preview (Bold 활성)
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun HomeTabBoldPreview() {
    val format = SimpleTextFormat(isBold = true, isItalic = false, isUnderline = false, isStrikethrough = false)
    DocunoteTheme {
        HomeTab(
            isBold = true,
            isItalic = false,
            isUnderline = false,
            isStrikethrough = false,
            currentFontSize = format.fontSize,
            currentFormat = format,
            onFormatChanged = {},
            onFontSizeChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * HomeTab Preview (모든 서식 활성)
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun HomeTabAllFormatsPreview() {
    val format = SimpleTextFormat(isBold = true, isItalic = true, isUnderline = true, isStrikethrough = true)
    DocunoteTheme {
        HomeTab(
            isBold = true,
            isItalic = true,
            isUnderline = true,
            isStrikethrough = true,
            currentFontSize = format.fontSize,
            currentFormat = format,
            onFormatChanged = {},
            onFontSizeChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * HomeTab Dark Preview
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun HomeTabDarkPreview() {
    val format = SimpleTextFormat(isBold = true, isItalic = false, isUnderline = true, isStrikethrough = false)
    DocunoteTheme(darkTheme = true) {
        HomeTab(
            isBold = true,
            isItalic = false,
            isUnderline = true,
            isStrikethrough = false,
            currentFontSize = format.fontSize,
            currentFormat = format,
            onFormatChanged = {},
            onFontSizeChanged = {},
            onAlignmentChanged = {},
            onColorSelected = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * 폰트 크기 드롭다운 Composable
 *
 * Material 3 ExposedDropdownMenuBox를 사용하여 폰트 크기를 선택합니다.
 * FontSizePresets.values의 15개 프리셋을 드롭다운 메뉴로 표시합니다.
 *
 * @param currentSize 현재 선택된 폰트 크기 (포인트)
 * @param onSizeSelected 폰트 크기 선택 콜백
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FontSizeDropdown(
    currentSize: Float,
    onSizeSelected: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = formatFontSize(currentSize),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                // 앵커는 focus 를 쥐지 않는다(editor Spec §18.9 — 편집 표면의 IME 중립).
                // 앵커가 focus 를 얻으면 문서 IME 필드가 focus 를 잃어 소프트 키보드가
                // 내려가고, 그 하강 에지가 IME 세션을 종료시킨다(editor Spec §18.8).
                .focusProperties { canFocus = false }
                .fillMaxWidth()
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            FontSizePresets.values.forEach { size ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = formatFontSize(size),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    onClick = {
                        onSizeSelected(size)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

/**
 * 폰트 크기를 "N pt" 형식의 문자열로 변환
 *
 * 정수인 경우 소수점 없이 표시하고, 소수인 경우 소수점 첫째 자리까지 표시합니다.
 *
 * @param size 폰트 크기 (포인트)
 * @return 포맷된 문자열 (예: "12 pt", "10.5 pt")
 */
private fun formatFontSize(size: Float): String {
    return if (size == size.toInt().toFloat()) {
        "${size.toInt()} pt"
    } else {
        "${"%.1f".format(size)} pt"
    }
}

/**
 * FontSizeDropdown Preview
 */
@Preview(showBackground = true, widthDp = 200)
@Composable
fun FontSizeDropdownPreview() {
    DocunoteTheme {
        FontSizeDropdown(
            currentSize = 12f,
            onSizeSelected = {}
        )
    }
}

/**
 * FontSizeDropdown Preview (큰 크기)
 */
@Preview(showBackground = true, widthDp = 200)
@Composable
fun FontSizeDropdownLargePreview() {
    DocunoteTheme {
        FontSizeDropdown(
            currentSize = 48f,
            onSizeSelected = {}
        )
    }
}
