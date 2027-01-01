package com.starpiece.typen.presentation.compose.toolbar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.core.ui.components.OutlinedStateTextField
import com.starpiece.typen.core.ui.theme.TypenTheme
import com.starpiece.typen.core.ui.util.editableFocusClaim
import com.starpiece.typen.core.ui.util.rememberEditableFocusClaimState
import com.starpiece.typen.domain.editor.TextFormatToggle
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.Pt

/**
 * HOME 탭 컨텐츠 (텍스트 서식 도구)
 *
 * 책임:
 * - 폰트 크기 드롭다운
 * - 서식 토글 버튼 4종 (굵게 · 기울임 · 밑줄 · 취소선)
 * - 문단 정렬 버튼 4종 (왼쪽 · 가운데 · 오른쪽 · 양쪽)
 * - 줄 간격 칸 (직접 입력 + 프리셋 메뉴, [LineSpacingField])
 * - 텍스트 색상 팔레트 ([ColorPaletteSelector])
 *
 * **파라미터 전달**:
 * - [ToolbarPanel] 이 `formattingState`(편집 화면의 서식 표시 상태)의 필드를 파라미터로 직접 전달한다
 * - 선택 범위의 서식이 섞였을 때(혼합): 서식 토글은 꺼짐, 글자 크기는 `null`(빈 칸), 글자 색은
 *   `null`("정해진 색 없음") 로 들어온다 (ADR-0187). 문단 정렬 · 줄 간격도 범위 문단이 섞이면 `null` —
 *   정렬 버튼이 모두 꺼지고 줄 간격 칸이 빈 칸이다 (ADR-0267)
 *
 * **문단 서식**: 이미 켜진 정렬 버튼을 누르면 아무것도 보내지 않는다 — 켜짐은 범위 안 문단이 모두 그 값이라는
 * 뜻이라 보내도 문서가 바뀌지 않고, 문단 서식 명령은 문서가 그대로여도 Undo 단계를 남긴다. 줄 간격 칸도
 * 같은 규칙으로 현재 값과 다를 때만 보낸다.
 *
 * **서식 토글**: 버튼은 켜짐 여부를 [IconToggleButton] 의 `checked` 로 싣고, 누르면 그 반대 값을
 * [onFormatToggled] 로 넘긴다 — 바꾼 토글 필드 하나만 문서에 적용되고 다른 서식은 보존된다.
 *
 * @param isBold 굵게 켜짐 표시
 * @param isItalic 기울임 켜짐 표시
 * @param isUnderline 밑줄 켜짐 표시
 * @param isStrikethrough 취소선 켜짐 표시
 * @param currentFontSize 현재 글자 크기(포인트). `null` 이면 혼합 — 크기 칸이 빈 칸
 * @param currentColor 현재 글자 색(ARGB). `null` 이면 혼합 — [ColorPaletteSelector] 의 혼합 표시
 * @param customStartColor 사용자 지정 색 편집의 시작 색(ARGB)
 * @param onFormatToggled 서식 토글 콜백 — (토글, 적용할 값 = 현재 표시의 반대)
 * @param onFontSizeChanged 폰트 크기 변경 콜백
 * @param currentAlignment 문단 정렬 표시값. `null` 이면 혼합 — 정렬 버튼이 모두 꺼진다
 * @param currentLineSpacing 줄 간격 배수 표시값. `null` 이면 혼합 — 줄 간격 칸이 빈 칸
 * @param onAlignmentChanged 정렬 변경 콜백 — 꺼진 정렬 버튼을 눌렀을 때만 그 정렬로 부른다
 * @param onLineSpacingChanged 줄 간격 변경 콜백(배수) — 현재 값과 다른 값일 때만 부른다
 * @param onColorSelected 텍스트 색상 선택 콜백
 * @param onFocusClaimChanged 색상 팔레트 모달 창이 열린 동안 · 줄 간격 칸이 focus 를 가진 동안의 양보(claim)
 *   신호 — 필수 파라미터(기본값 없음, editor Spec §18.2 [계약]). [ToolbarPanel] 이 그대로 중계한다.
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
    currentFontSize: Pt?,
    currentColor: Int?,
    customStartColor: Int,
    onFormatToggled: (TextFormatToggle, Boolean) -> Unit,
    onFontSizeChanged: (Pt) -> Unit,
    currentAlignment: TextAlignment?,
    currentLineSpacing: Float?,
    onAlignmentChanged: (TextAlignment) -> Unit,
    onLineSpacingChanged: (Float) -> Unit,
    onColorSelected: (Int) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    recentColors: List<Int> = emptyList(),
    onRecentColorUsed: (Int) -> Unit = {},
    documentColorSnapshotProvider: (suspend () -> DocumentColorSnapshot?)? = null,
    modifier: Modifier = Modifier
) {
    val ownClaims = rememberEditableFocusClaimState()
    // 이 탭 하위 편집형 필드(줄 간격 칸)의 양보 상태를 함께 집계(tee)한다 — 신호를 그대로 상향하고,
    // 판단(아래 commitOwnEdit)은 이 탭 자신의 앵커에만 쓴다(editor Spec §18.2).
    val teeFocusClaim: (Boolean) -> Unit = { focused ->
        ownClaims.onClaimChanged(focused)
        onFocusClaimChanged(focused)
    }
    val lineSpacingEdit = remember { PendingEditCommit() }
    // 글꼴 크기 앵커 · 줄 간격 프리셋 버튼이 열리기 직전 — 줄 간격 칸이 focus 를 쥐고 있으면 편집 중 값을 그 자리에서
    // 확정한다(editor Spec §18.9). LAYOUT 탭 앵커와 달리 focus 를 해제하지 않는다 — HOME 탭의 서식 대상은 텍스트
    // 선택이고, focus 를 놓으면 양보가 풀려 편집 화면이 그 선택을 접으므로 메뉴에서 고른 값이 선택한 문단들에
    // 닿지 못한다. focus · 양보 · 선택은 그대로 둔다.
    val commitOwnEdit: () -> Unit = { if (ownClaims.claims > 0) lineSpacingEdit.commit() }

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
            onOpening = commitOwnEdit,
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
            FormatToggleButton(
                checked = isBold,
                onCheckedChange = { onFormatToggled(TextFormatToggle.BOLD, it) },
                icon = Icons.Default.FormatBold,
                description = "굵게"
            )
            FormatToggleButton(
                checked = isItalic,
                onCheckedChange = { onFormatToggled(TextFormatToggle.ITALIC, it) },
                icon = Icons.Default.FormatItalic,
                description = "기울임"
            )
            FormatToggleButton(
                checked = isUnderline,
                onCheckedChange = { onFormatToggled(TextFormatToggle.UNDERLINE, it) },
                icon = Icons.Default.FormatUnderlined,
                description = "밑줄"
            )
            FormatToggleButton(
                checked = isStrikethrough,
                onCheckedChange = { onFormatToggled(TextFormatToggle.STRIKETHROUGH, it) },
                icon = Icons.Default.StrikethroughS,
                description = "취소선"
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 정렬 섹션 — 켜진 버튼은 다시 보내지 않는다(문서 무변경 · 빈 Undo 단계 방지)
        Text(
            text = "정렬",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ALIGNMENT_BUTTONS.forEach { (alignment, icon, description) ->
                FormatToggleButton(
                    checked = currentAlignment == alignment,
                    onCheckedChange = { if (currentAlignment != alignment) onAlignmentChanged(alignment) },
                    icon = icon,
                    description = description
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 줄 간격 섹션
        Text(
            text = "줄 간격",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        LineSpacingField(
            currentLineSpacing = currentLineSpacing,
            onLineSpacingChanged = onLineSpacingChanged,
            onFocusClaimChanged = teeFocusClaim,
            onMenuOpening = commitOwnEdit,
            pendingEdit = lineSpacingEdit,
            modifier = Modifier.fillMaxWidth()
        )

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
            currentColor = currentColor,
            onColorSelected = onColorSelected,
            surfaceTag = "textColor",
            presetIndices = listOf(0, 4, 8),
            customStartColor = customStartColor,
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
    TypenTheme {
        HomeTab(
            isBold = false,
            isItalic = false,
            isUnderline = false,
            isStrikethrough = false,
            currentFontSize = TextFormat.DEFAULT_FONT_SIZE,
            currentColor = 0xFF000000.toInt(),
            customStartColor = 0xFF000000.toInt(),
            onFormatToggled = { _, _ -> },
            onFontSizeChanged = {},
            currentAlignment = TextAlignment.LEFT,
            currentLineSpacing = ParagraphFormat.DEFAULT_LINE_SPACING,
            onAlignmentChanged = {},
            onLineSpacingChanged = {},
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
    TypenTheme {
        HomeTab(
            isBold = true,
            isItalic = false,
            isUnderline = false,
            isStrikethrough = false,
            currentFontSize = TextFormat.DEFAULT_FONT_SIZE,
            currentColor = 0xFF000000.toInt(),
            customStartColor = 0xFF000000.toInt(),
            onFormatToggled = { _, _ -> },
            onFontSizeChanged = {},
            currentAlignment = TextAlignment.LEFT,
            currentLineSpacing = ParagraphFormat.DEFAULT_LINE_SPACING,
            onAlignmentChanged = {},
            onLineSpacingChanged = {},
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
    TypenTheme {
        HomeTab(
            isBold = true,
            isItalic = true,
            isUnderline = true,
            isStrikethrough = true,
            currentFontSize = TextFormat.DEFAULT_FONT_SIZE,
            currentColor = 0xFF000000.toInt(),
            customStartColor = 0xFF000000.toInt(),
            onFormatToggled = { _, _ -> },
            onFontSizeChanged = {},
            currentAlignment = TextAlignment.LEFT,
            currentLineSpacing = ParagraphFormat.DEFAULT_LINE_SPACING,
            onAlignmentChanged = {},
            onLineSpacingChanged = {},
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
    TypenTheme(darkTheme = true) {
        HomeTab(
            isBold = true,
            isItalic = false,
            isUnderline = true,
            isStrikethrough = false,
            currentFontSize = TextFormat.DEFAULT_FONT_SIZE,
            currentColor = 0xFF000000.toInt(),
            customStartColor = 0xFF000000.toInt(),
            onFormatToggled = { _, _ -> },
            onFontSizeChanged = {},
            currentAlignment = TextAlignment.LEFT,
            currentLineSpacing = ParagraphFormat.DEFAULT_LINE_SPACING,
            onAlignmentChanged = {},
            onLineSpacingChanged = {},
            onColorSelected = {},
            onFocusClaimChanged = {}
        )
    }
}

/** 정렬 버튼 Row 의 (정렬, 아이콘, 설명) — 왼쪽부터. */
private val ALIGNMENT_BUTTONS: List<Triple<TextAlignment, ImageVector, String>> = listOf(
    Triple(TextAlignment.LEFT, Icons.AutoMirrored.Filled.FormatAlignLeft, "왼쪽 정렬"),
    Triple(TextAlignment.CENTER, Icons.Default.FormatAlignCenter, "가운데 정렬"),
    Triple(TextAlignment.RIGHT, Icons.AutoMirrored.Filled.FormatAlignRight, "오른쪽 정렬"),
    Triple(TextAlignment.JUSTIFY, Icons.Default.FormatAlignJustify, "양쪽 정렬")
)

/** 줄 간격 칸 · 프리셋 메뉴 테스트 태그. */
internal object LineSpacingFieldTags {
    const val FIELD = "HomeTab.lineSpacingField"
    const val MENU_BUTTON = "HomeTab.lineSpacingMenuButton"
}

/**
 * 줄 간격 칸 — 직접 입력 칸 + 끝 자리 버튼이 여는 프리셋 메뉴([ParagraphFormat.lineSpacingPresets]).
 *
 * - 상태 기반 칸([OutlinedStateTextField] — 붙여넣기 · IME · 하드웨어 키가 한 상태를 편집해 붙여넣기 되울림이
 *   구조적으로 없다)이다. 표시값은 [currentLineSpacing] 을 소수 둘째 자리까지(끝 0 제거 — `1`, `1.15`),
 *   `null`(혼합)이면 빈 칸.
 * - 칸의 편집 상태(글자 · 무편집 기준 · 바깥 표시 동기화 · 확정)는 [LineSpacingEditState] 하나다
 *   ([rememberLineSpacingEditState] — 컴포지션 수명). 무편집 기준은 "마지막으로 칸에 맞춘 글자"(바깥 표시 또는
 *   직전 확정 글자)다 — 바깥 표시가 기준과 다르면 칸 글자가 기준 그대로(무편집)일 때만 새 표시로 맞추고, 사용자가
 *   고친 글자는 덮어쓰지 않는다. 어느 경우든 기준은 새 표시로 옮긴다(LAYOUT 탭 mm 칸의 "글자 == 업스트림 기준값
 *   표시" 와 같은 의미).
 * - 입력은 완료 또는 focus 상실에서 확정한다. 칸의 글자가 무편집 기준과 같으면 아무것도 하지 않는다(표시
 *   문자열과 저장값이 다른 문단 — 손으로 만든 1.155 등 — 에 focus 만 넣었다 빼도 값이 바뀌지 않는다). 글자가
 *   다르면 숫자로 읽고([parseLineSpacingOrNull]), 숫자가 아니면 기준으로 되돌리며, 숫자면
 *   [ParagraphFormat.normalizeLineSpacing] 로 범위 · 0.01 단위로 접은 글자를 칸과 기준에 두고 현재 값과 다를 때만
 *   [onLineSpacingChanged].
 * - 칸이 focus 를 가진 동안 [onFocusClaimChanged] 로 양보(claim)를 건다 — 편집 화면이 문서 IME 세션을
 *   끄되 텍스트 선택은 보존하므로, 확정한 값이 그 선택의 문단들에 적용된다(LAYOUT 탭 mm 칸과 같은 관용구).
 * - 프리셋 버튼은 focus 를 갖지 않는다(툴바 앵커 규약 — 누르는 것만으로 문서 IME 세션을 건드리지 않는다).
 *   누르면 먼저 [onMenuOpening](칸이 focus 를 쥐고 있으면 그 값을 확정)을 부르고 메뉴를 연다. 항목은 즉시
 *   확정한다(현재 값과 같으면 보내지 않는다).
 * - 프리셋 메뉴 팝업도 focus 를 갖지 않는다(`focusable = false` — 편집 화면의 문서 위 메뉴와 같은 IME 중립:
 *   열려도 문서 IME 세션 · 소프트 키보드 · 선택이 그대로다). focus 를 갖지 않는 팝업은 뒤로 가기를 받지 않으므로
 *   메뉴가 열린 동안 뒤로 가기는 메뉴만 닫는다.
 * - [pendingEdit] 에 이 칸의 확정 처리를 걸어 둔다 — 같은 탭의 앵커가 focus 를 건드리지 않고 편집 중 값을
 *   확정할 때 쓴다. 확정한 뒤에도 칸은 focus 를 유지하며, 이어지는 blur 는 같은 글자라 다시 확정하지 않는다.
 */
@Composable
private fun LineSpacingField(
    currentLineSpacing: Float?,
    onLineSpacingChanged: (Float) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    onMenuOpening: () -> Unit,
    pendingEdit: PendingEditCommit,
    modifier: Modifier = Modifier
) {
    val display = currentLineSpacing?.let(::formatLineSpacing) ?: ""
    val edit = rememberLineSpacingEditState(display)
    var menuExpanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val currentValue by rememberUpdatedState(currentLineSpacing)
    val currentOnChanged by rememberUpdatedState(onLineSpacingChanged)

    fun commit() {
        val normalized = edit.commit() ?: return
        if (normalized != currentValue) currentOnChanged(normalized)
    }
    SideEffect { pendingEdit.commit = ::commit }
    BackHandler(enabled = menuExpanded) { menuExpanded = false }

    Box(modifier = modifier) {
        OutlinedStateTextField(
            state = edit.text,
            label = null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(LineSpacingFieldTags.FIELD)
                .editableFocusClaim(onFocusClaimChanged, onLoseFocus = ::commit),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            onKeyboardAction = KeyboardActionHandler { focusManager.clearFocus() },
            trailingIcon = {
                IconButton(
                    onClick = {
                        onMenuOpening()
                        menuExpanded = true
                    },
                    modifier = Modifier
                        .focusProperties { canFocus = false }
                        .testTag(LineSpacingFieldTags.MENU_BUTTON)
                ) {
                    Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = "줄 간격 프리셋")
                }
            }
        )
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            properties = PopupProperties(focusable = false)
        ) {
            ParagraphFormat.lineSpacingPresets.forEach { value ->
                DropdownMenuItem(
                    text = { Text(text = formatLineSpacing(value), style = MaterialTheme.typography.bodyMedium) },
                    onClick = {
                        menuExpanded = false
                        if (value != currentValue) onLineSpacingChanged(value)
                    }
                )
            }
        }
    }
}

/**
 * 줄 간격 칸의 편집 상태 — 칸 글자, 무편집 기준(마지막으로 칸에 맞춘 글자), 바깥 표시 동기화, 확정.
 *
 * 무편집 기준([baseline])은 스냅샷 상태다. [rememberLineSpacingEditState] 가 컴포지션 본문에서 읽으므로 확정 · 동기화의
 * 기준 쓰기가 그 컴포지션의 재구성을 예약한다 — 확정 직후 커서가 옮겨져 바깥 표시가 확정 전과 같은 값으로 끝나(칸의
 * 인자가 바뀌지 않아) 칸이 건너뛰어질 때도, 기준 쓰기가 재구성을 부르고 그 재구성이 칸을 바깥 표시로 맞춘다.
 *
 * @param initialDisplay 처음 칸 글자이자 무편집 기준 — 바깥 표시
 */
@Stable
internal class LineSpacingEditState(initialDisplay: String) {

    /** 칸 글자 — 붙여넣기 · IME · 하드웨어 키가 편집하는 상태. */
    val text = TextFieldState(initialDisplay)

    /** 무편집 기준 — 칸 글자가 이와 같으면 확정할 편집이 없다. */
    var baseline by mutableStateOf(initialDisplay)
        private set

    /** 바깥 표시 [display] 로 맞춘다 — 칸 글자가 기준 그대로(무편집)일 때만 글자를 바꾸고, 기준은 언제나 [display] 로. */
    fun syncTo(display: String) {
        if (display == baseline) return
        if (text.text.toString() == baseline) text.setTextAndPlaceCursorAtEnd(display)
        baseline = display
    }

    /**
     * 칸 글자를 확정한다.
     *
     * 글자가 기준과 같으면(무편집) `null`. 숫자가 아니면 칸을 기준으로 되돌리고 `null`. 숫자면
     * [ParagraphFormat.normalizeLineSpacing] 로 범위 · 0.01 단위로 접은 값을 돌려주며, 칸과 기준을 그 표시로 둔다 — 확정한
     * 글자가 새 무편집 기준이라 이어지는 blur · 앵커 확정은 다시 확정하지 않고, 그 뒤 바깥 표시가 무엇이든 따라간다.
     *
     * @return 정규화한 줄 간격, 확정할 값이 없으면 `null`
     */
    fun commit(): Float? {
        val current = text.text.toString()
        if (current == baseline) return null
        val parsed = parseLineSpacingOrNull(current)
        if (parsed == null) {
            text.setTextAndPlaceCursorAtEnd(baseline)
            return null
        }
        val normalized = ParagraphFormat.normalizeLineSpacing(parsed)
        val shown = formatLineSpacing(normalized)
        text.setTextAndPlaceCursorAtEnd(shown)
        baseline = shown
        return normalized
    }
}

/**
 * [display] 를 바깥 표시로 쓰는 [LineSpacingEditState] 를 기억하고, 표시와 무편집 기준이 다른 컴포지션마다 칸을 맞춘다.
 *
 * 무편집 기준을 **컴포지션 본문에서** 읽는다 — 값을 돌려주는 컴포저블이라 이 읽기는 호출자의 재시작 스코프에 기록되고,
 * 기준 쓰기(확정 · 동기화)가 호출자를 다시 컴포지션한다. 읽기를 `SideEffect` 안으로만 옮기면 재구성이 예약되지 않아
 * 바깥 표시가 같은 값으로 끝난 확정 뒤 칸이 입력 글자로 남는다.
 *
 * @param display 바깥 표시(서식 표시 상태의 줄 간격 문자열, 혼합이면 빈 문자열)
 * @return 칸 편집 상태
 */
@Composable
internal fun rememberLineSpacingEditState(display: String): LineSpacingEditState {
    val state = remember { LineSpacingEditState(display) }
    val baselineSeen = state.baseline
    SideEffect { if (display != baselineSeen) state.syncTo(display) }
    return state
}

/**
 * 편집형 칸의 "편집 중 값 확정" 처리를 같은 탭의 앵커에 건네는 자리 — 칸이 자기 확정 처리를 [commit] 에 건다.
 * 앵커는 focus 를 건드리지 않고 이 처리만 부른다.
 */
private class PendingEditCommit {
    var commit: () -> Unit = {}
}

/** 줄 간격 배수 표시 — 소수 둘째 자리까지, 끝 0 제거(`1`, `1.5`, `1.15`). */
private fun formatLineSpacing(value: Float): String =
    "%.2f".format(java.util.Locale.ROOT, value).trimEnd('0').trimEnd('.')

/** 줄 간격 칸 글자 → 배수. 공백을 무시하고 쉼표 소수점을 허용한다. 숫자가 아니면 `null`. */
private fun parseLineSpacingOrNull(text: String): Float? =
    text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }

/**
 * 서식 토글 버튼 하나 — [checked] 는 툴바에 보이는 켜짐 여부, 누르면 [onCheckedChange] 가 그 반대
 * 값을 받는다. 켜짐이면 primary tint, 꺼짐이면 onSurface tint.
 */
@Composable
private fun FormatToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    description: String,
) {
    IconToggleButton(checked = checked, onCheckedChange = onCheckedChange) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * 폰트 크기 드롭다운 Composable
 *
 * Material 3 ExposedDropdownMenuBox를 사용하여 폰트 크기를 선택합니다.
 * TextFormat.fontSizePreset 의 15개 프리셋을 드롭다운 메뉴로 표시합니다.
 *
 * @param currentSize 현재 글자 크기(포인트). `null` 이면 혼합 — 앵커 문자열이 빈 칸
 * @param onSizeSelected 폰트 크기 선택 콜백
 * @param onOpening 메뉴가 열리기 직전 — 같은 탭의 편집형 필드가 focus 를 쥐고 있으면 확정시키는 처리(editor Spec §18.9)
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FontSizeDropdown(
    currentSize: Pt?,
    onSizeSelected: (Pt) -> Unit,
    onOpening: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (it) onOpening(); expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = currentSize?.let(::formatFontSize) ?: "",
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
            repeat(TextFormat.fontSizePresetCount) { index ->
                val size = TextFormat.fontSizePreset(index)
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
private fun formatFontSize(size: Pt): String {
    val points = size.value
    return if (points == points.toInt().toFloat()) {
        "${points.toInt()} pt"
    } else {
        "${"%.1f".format(points)} pt"
    }
}

/**
 * FontSizeDropdown Preview
 */
@Preview(showBackground = true, widthDp = 200)
@Composable
fun FontSizeDropdownPreview() {
    TypenTheme {
        FontSizeDropdown(
            currentSize = Pt(12f),
            onSizeSelected = {},
            onOpening = {}
        )
    }
}

/**
 * FontSizeDropdown Preview (큰 크기)
 */
@Preview(showBackground = true, widthDp = 200)
@Composable
fun FontSizeDropdownLargePreview() {
    TypenTheme {
        FontSizeDropdown(
            currentSize = Pt(48f),
            onSizeSelected = {},
            onOpening = {}
        )
    }
}
