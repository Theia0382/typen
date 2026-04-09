package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.model.PageOrientation
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * LAYOUT 탭 컨텐츠 (용지 크기/여백/방향 설정)
 *
 * DOCUNOTE-117: 용지 크기/여백 변경 UI 구현
 *
 * ## UI 섹션:
 * - Section 1: 용지 크기 (ExposedDropdownMenuBox, PageSizePreset)
 * - Section 2: 페이지 방향 (SingleChoiceSegmentedButtonRow, Portrait/Landscape)
 * - Section 3: 여백 프리셋 (ExposedDropdownMenuBox, MarginPreset)
 * - Section 4: 개별 여백 입력 (CUSTOM 선택 시, OutlinedTextField 4개, mm 단위)
 *
 * ## 패턴:
 * - InsertTab 패턴 참고: Column + verticalScroll, spacedBy(16.dp)
 * - HomeTab 패턴 참고: ExposedDropdownMenuBox + OutlinedTextField
 * - State Hoisting: 모든 상태는 외부 주입, 변경은 콜백으로 전달
 *
 * ## Recomposition 최적화:
 * - currentPageSettings 전체를 수신 (용지/여백/방향은 상호 의존적이므로 분리 불필요)
 * - 개별 여백 입력 시 로컬 TextField 상태만 변경, 포커스 해제 시에만 콜백 호출
 *
 * @param currentPageSettings 현재 페이지 설정
 * @param onPageSettingsChanged 페이지 설정 변경 콜백
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayoutTab(
    currentPageSettings: PageSettings,
    onPageSettingsChanged: (PageSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ===== Section 1: 용지 크기 =====
        Text(
            text = "용지 크기",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        PageSizeDropdown(
            currentPreset = currentPageSettings.preset,
            onPresetSelected = { preset ->
                onPageSettingsChanged(currentPageSettings.withPreset(preset))
            },
            modifier = Modifier.fillMaxWidth()
        )

        // ===== 구분선 =====
        HorizontalDivider()

        // ===== Section 2: 페이지 방향 =====
        Text(
            text = "방향",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            SegmentedButton(
                selected = currentPageSettings.orientation == PageOrientation.PORTRAIT,
                onClick = {
                    onPageSettingsChanged(
                        currentPageSettings.withOrientation(PageOrientation.PORTRAIT)
                    )
                },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) {
                Text("세로")
            }
            SegmentedButton(
                selected = currentPageSettings.orientation == PageOrientation.LANDSCAPE,
                onClick = {
                    onPageSettingsChanged(
                        currentPageSettings.withOrientation(PageOrientation.LANDSCAPE)
                    )
                },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) {
                Text("가로")
            }
        }

        // ===== 구분선 =====
        HorizontalDivider()

        // ===== Section 3: 여백 프리셋 =====
        Text(
            text = "여백",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        MarginPresetDropdown(
            currentPreset = currentPageSettings.marginPreset,
            onPresetSelected = { preset ->
                onPageSettingsChanged(currentPageSettings.withMarginPreset(preset))
            },
            modifier = Modifier.fillMaxWidth()
        )

        // ===== Section 4: 사용자 정의 여백 (CUSTOM 선택 시) =====
        if (currentPageSettings.marginPreset == MarginPreset.CUSTOM) {
            MarginInputFields(
                currentPageSettings = currentPageSettings,
                onMarginsChanged = { top, bottom, left, right ->
                    onPageSettingsChanged(
                        currentPageSettings.withMargins(
                            top = top,
                            bottom = bottom,
                            left = left,
                            right = right
                        )
                    )
                }
            )
        }
    }
}

// ===== 하위 Composable =====

/**
 * 용지 크기 드롭다운
 *
 * HomeTab의 FontSizeDropdown 패턴을 참고하여 구현합니다.
 * ExposedDropdownMenuBox + OutlinedTextField (readOnly) + ExposedDropdownMenu 조합.
 *
 * @param currentPreset 현재 선택된 용지 크기 프리셋
 * @param onPresetSelected 프리셋 선택 콜백
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageSizeDropdown(
    currentPreset: PageSizePreset,
    onPresetSelected: (PageSizePreset) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = currentPreset.displayName,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            PageSizePreset.entries.forEach { preset ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = preset.displayName,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    onClick = {
                        onPresetSelected(preset)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

/**
 * 여백 프리셋 드롭다운
 *
 * PageSizeDropdown과 동일한 패턴.
 * 프리셋별 mm 단위 설명을 서브텍스트로 표시합니다.
 *
 * @param currentPreset 현재 선택된 여백 프리셋
 * @param onPresetSelected 프리셋 선택 콜백
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarginPresetDropdown(
    currentPreset: MarginPreset,
    onPresetSelected: (MarginPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = currentPreset.displayName,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            MarginPreset.entries.forEach { preset ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = preset.displayName,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (preset != MarginPreset.CUSTOM && preset.descriptionMM.isNotEmpty()) {
                                Text(
                                    text = preset.descriptionMM,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    onClick = {
                        onPresetSelected(preset)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

/**
 * 사용자 정의 여백 입력 필드
 *
 * 상/하/좌/우 4개의 OutlinedTextField를 2x2 그리드로 배치합니다.
 * mm 단위로 표시하며, 내부적으로 EMU 변환을 수행합니다.
 *
 * 입력값 검증:
 * - 최소값: 0mm
 * - 최대값: 100mm (PageSettings.MAX_MARGIN_EMU / EMU_PER_MM)
 * - 비정상 입력(빈 문자열, 숫자가 아닌 값) 시 기존값 유지
 *
 * 성능 최적화:
 * - 각 TextField는 로컬 상태로 입력을 추적
 * - 포커스 해제 시(onFocusChanged)에만 콜백 호출하여 불필요한 레이아웃 재계산 방지
 *
 * @param currentPageSettings 현재 페이지 설정 (여백 값 읽기용)
 * @param onMarginsChanged 여백 변경 콜백 (상, 하, 좌, 우 EMU 값)
 */
@Composable
private fun MarginInputFields(
    currentPageSettings: PageSettings,
    onMarginsChanged: (top: Int, bottom: Int, left: Int, right: Int) -> Unit
) {
    // 로컬 상태: mm 단위 문자열
    // remember(key)로 외부 값 변경 시 로컬 상태 동기화
    var topText by remember(currentPageSettings.marginTop) {
        mutableStateOf(formatMm(PageSettings.emuToMm(currentPageSettings.marginTop)))
    }
    var bottomText by remember(currentPageSettings.marginBottom) {
        mutableStateOf(formatMm(PageSettings.emuToMm(currentPageSettings.marginBottom)))
    }
    var leftText by remember(currentPageSettings.marginLeft) {
        mutableStateOf(formatMm(PageSettings.emuToMm(currentPageSettings.marginLeft)))
    }
    var rightText by remember(currentPageSettings.marginRight) {
        mutableStateOf(formatMm(PageSettings.emuToMm(currentPageSettings.marginRight)))
    }

    // 2x2 그리드: 상/하, 좌/우
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MarginTextField(
                label = "상단",
                value = topText,
                onValueChange = { topText = it },
                onCommit = {
                    val emu = parseMmToEmu(topText, currentPageSettings.marginTop)
                    onMarginsChanged(
                        emu,
                        currentPageSettings.marginBottom,
                        currentPageSettings.marginLeft,
                        currentPageSettings.marginRight
                    )
                },
                modifier = Modifier.weight(1f)
            )
            MarginTextField(
                label = "하단",
                value = bottomText,
                onValueChange = { bottomText = it },
                onCommit = {
                    val emu = parseMmToEmu(bottomText, currentPageSettings.marginBottom)
                    onMarginsChanged(
                        currentPageSettings.marginTop,
                        emu,
                        currentPageSettings.marginLeft,
                        currentPageSettings.marginRight
                    )
                },
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MarginTextField(
                label = "좌측",
                value = leftText,
                onValueChange = { leftText = it },
                onCommit = {
                    val emu = parseMmToEmu(leftText, currentPageSettings.marginLeft)
                    onMarginsChanged(
                        currentPageSettings.marginTop,
                        currentPageSettings.marginBottom,
                        emu,
                        currentPageSettings.marginRight
                    )
                },
                modifier = Modifier.weight(1f)
            )
            MarginTextField(
                label = "우측",
                value = rightText,
                onValueChange = { rightText = it },
                onCommit = {
                    val emu = parseMmToEmu(rightText, currentPageSettings.marginRight)
                    onMarginsChanged(
                        currentPageSettings.marginTop,
                        currentPageSettings.marginBottom,
                        currentPageSettings.marginLeft,
                        emu
                    )
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * 단일 여백 입력 필드
 *
 * OutlinedTextField + suffix "mm" 조합.
 * 포커스 해제 시 onCommit 콜백을 호출합니다.
 * 숫자와 소수점만 입력 허용합니다.
 *
 * @param label 필드 라벨 (상단/하단/좌측/우측)
 * @param value 현재 입력 값 (mm 문자열)
 * @param onValueChange 텍스트 변경 콜백 (로컬 상태 업데이트)
 * @param onCommit 포커스 해제 시 실행할 콜백 (레이아웃 재계산 트리거)
 * @param modifier Modifier
 */
@Composable
private fun MarginTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = { newValue ->
            // 숫자와 소수점만 허용
            if (newValue.isEmpty() || newValue.matches(Regex("^\\d*\\.?\\d*$"))) {
                onValueChange(newValue)
            }
        },
        label = { Text(label) },
        suffix = { Text("mm") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.onFocusChanged { focusState ->
            if (!focusState.isFocused) {
                onCommit()
            }
        }
    )
}

// ===== 유틸리티 함수 =====

/**
 * mm 값을 표시 문자열로 변환
 *
 * 정수인 경우 소수점 없이, 소수인 경우 소수점 첫째 자리까지 표시합니다.
 *
 * @param mm mm 값
 * @return 포맷된 문자열 (예: "25", "12.7")
 */
private fun formatMm(mm: Float): String {
    return if (mm == mm.toInt().toFloat()) {
        "${mm.toInt()}"
    } else {
        "%.1f".format(mm)
    }
}

/**
 * mm 문자열을 EMU로 변환 (입력값 검증 포함)
 *
 * 파싱 실패(빈 문자열, 숫자가 아닌 값) 시 fallbackEmu를 반환합니다.
 * 유효한 값은 MIN_MARGIN_EMU ~ MAX_MARGIN_EMU 범위로 클램핑됩니다.
 *
 * @param text mm 문자열
 * @param fallbackEmu 파싱 실패 시 사용할 기본 EMU 값
 * @return EMU 값 (MIN_MARGIN_EMU ~ MAX_MARGIN_EMU 범위로 클램핑)
 */
private fun parseMmToEmu(text: String, fallbackEmu: Int): Int {
    val mm = text.toFloatOrNull() ?: return fallbackEmu
    if (mm < 0f) return fallbackEmu
    val emu = PageSettings.mmToEmu(mm)
    return emu.coerceIn(PageSettings.MIN_MARGIN_EMU, PageSettings.MAX_MARGIN_EMU)
}

// ===== Previews =====

/**
 * Preview 1: 기본 상태 (A4, Portrait, 보통 여백)
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun LayoutTabDefaultPreview() {
    DocunoteTheme {
        LayoutTab(
            currentPageSettings = PageSettings(),
            onPageSettingsChanged = {}
        )
    }
}

/**
 * Preview 2: Letter, Landscape, 좁게 여백
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun LayoutTabLetterLandscapePreview() {
    DocunoteTheme {
        LayoutTab(
            currentPageSettings = PageSettings()
                .withPreset(PageSizePreset.LETTER)
                .withOrientation(PageOrientation.LANDSCAPE)
                .withMarginPreset(MarginPreset.NARROW),
            onPageSettingsChanged = {}
        )
    }
}

/**
 * Preview 3: 사용자 정의 여백 표시 (CUSTOM 여백으로 개별 입력 필드 노출)
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 700)
@Composable
fun LayoutTabCustomMarginPreview() {
    DocunoteTheme {
        LayoutTab(
            currentPageSettings = PageSettings()
                .withMargins(
                    top = 720_000,    // 20mm
                    bottom = 720_000, // 20mm
                    left = 540_000,   // 15mm
                    right = 540_000   // 15mm
                ),
            onPageSettingsChanged = {}
        )
    }
}

/**
 * Preview 4: Dark Theme
 */
@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun LayoutTabDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        LayoutTab(
            currentPageSettings = PageSettings(),
            onPageSettingsChanged = {}
        )
    }
}
