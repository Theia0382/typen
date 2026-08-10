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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.model.Orientation
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * LAYOUT 탭 컨텐츠 (용지 크기 / 여백 / 방향 설정).
 *
 * # PageSettings 정합
 *
 * [PageSettings] 는 helper API 없이 sub-data class
 * ([PageSize] / [PageMargins] / [Orientation]) 만 보유하므로, 본 컴포저블은
 * 이 sub-data class + Presentation Layer enum
 * ([PageOrientation]) 를 직접 변환합니다.
 *
 * # PageOrientation Presentation enum 보존
 *
 * Domain Layer 의 [Orientation] 은 EMU 좌표계 회전 정책을 표현하고, Presentation Layer
 * [PageOrientation] 은 SegmentedButton selection state / SerialName 영역 (대문자 컨벤션)
 * 을 표현합니다. 두 enum 은 [PageOrientation.toDomain] / [PageOrientation.fromDomain]
 * 으로 양방향 변환됩니다.
 *
 * # 여백 프리셋 명시 상태 (의도 채널)
 *
 * [selectedMarginPreset] 은 사용자가 여백 드롭다운에서 마지막으로 고른 프리셋을 나타내는
 * 명시 의도 채널이다. `null` 은 "명시 의도 미주입 → [currentPageSettings.margins] 로부터
 * 파생 판정만 사용" 을 뜻하며, 이 기본값 의미론은 `@Preview` 와 상태 미주입 호출부가
 * 요구하는 동작(파생 판정)과 정확히 일치한다.
 *
 * 본문에서 산출하는 `effectiveMarginPreset` 는 `if (selectedMarginPreset == CUSTOM)
 * CUSTOM else detectMarginPreset(margins)` 로 정의된다. 이는 "명시 == CUSTOM ∨ 파생 ==
 * CUSTOM" 이라는 게이트 조건과 동치다 — `effectiveMarginPreset == CUSTOM` 인 경우는 두
 * 분기(명시 CUSTOM, 또는 명시가 CUSTOM 이 아니라서 파생값을 그대로 쓰는데 그 파생값이
 * CUSTOM 인 경우) 뿐이므로 역방향도 성립한다. 앵커 표시값과 사용자 정의 입력 필드
 * 노출 게이트가 이 단일 값을 공유하므로, 표시와 게이트가 어긋나는 상태(필드는 열렸는데
 * 앵커는 다른 프리셋명을 표시)가 구조적으로 배제된다.
 *
 * @param currentPageSettings 현재 페이지 설정 ([PageSettings])
 * @param onPageSettingsChanged 페이지 설정 변경 콜백
 * @param selectedMarginPreset 사용자가 마지막으로 선택한 여백 프리셋 (명시 의도 채널).
 *   `null` 은 명시 의도 미주입 — [currentPageSettings.margins] 로부터의 파생 판정만 쓴다.
 * @param onMarginPresetSelected 여백 드롭다운에서 프리셋을 선택했을 때 상향되는 이벤트.
 *   [MarginPreset.CUSTOM] 선택을 포함해 모든 선택에서 발화하며, 값 변경(
 *   [onPageSettingsChanged])과 독립적으로 상태만 알린다.
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayoutTab(
    currentPageSettings: PageSettings,
    onPageSettingsChanged: (PageSettings) -> Unit,
    selectedMarginPreset: MarginPreset? = null,
    onMarginPresetSelected: (MarginPreset) -> Unit = {},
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

        val currentPagePreset = detectPageSizePreset(currentPageSettings)
        PageSizeDropdown(
            currentPreset = currentPagePreset,
            onPresetSelected = { preset ->
                onPageSettingsChanged(currentPageSettings.applyPagePreset(preset))
            },
            modifier = Modifier.fillMaxWidth()
        )

        HorizontalDivider()

        // ===== Section 2: 페이지 방향 =====
        Text(
            text = "방향",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val presentationOrientation = PageOrientation.fromDomain(currentPageSettings.orientation)
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            SegmentedButton(
                selected = presentationOrientation == PageOrientation.PORTRAIT,
                onClick = {
                    onPageSettingsChanged(
                        currentPageSettings.copy(orientation = PageOrientation.PORTRAIT.toDomain())
                    )
                },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) {
                Text("세로")
            }
            SegmentedButton(
                selected = presentationOrientation == PageOrientation.LANDSCAPE,
                onClick = {
                    onPageSettingsChanged(
                        currentPageSettings.copy(orientation = PageOrientation.LANDSCAPE.toDomain())
                    )
                },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) {
                Text("가로")
            }
        }

        HorizontalDivider()

        // ===== Section 3: 여백 프리셋 =====
        Text(
            text = "여백",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 파생 판정(값 채널)과 명시 상태(의도 채널) 를 effective 단일 값으로 합성한다.
        // CUSTOM 은 값 공간에 대응점이 없는 유일한 프리셋이라, 의도 채널이 값 채널을
        // 이기는 지점을 CUSTOM 하나로 한정한다 — 그 외 프리셋은 파생값이 그대로 SSoT 다.
        val detectedMarginPreset = detectMarginPreset(currentPageSettings.margins)
        val effectiveMarginPreset =
            if (selectedMarginPreset == MarginPreset.CUSTOM) MarginPreset.CUSTOM
            else detectedMarginPreset
        MarginPresetDropdown(
            currentPreset = effectiveMarginPreset,
            onPresetSelected = { preset ->
                // 상태 갱신(모든 선택 공통)과 값 적용 dispatch 를 분리한다. CUSTOM 은 값
                // 공간에 대응점이 없어 dispatch 경로에 진입하지 않는다 — 상태 갱신만으로
                // effectiveMarginPreset 이 CUSTOM 이 되어 사용자 정의 입력 필드가 열린다.
                onMarginPresetSelected(preset)
                if (preset != MarginPreset.CUSTOM) {
                    onPageSettingsChanged(currentPageSettings.applyMarginPreset(preset))
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        // ===== Section 4: 사용자 정의 여백 (CUSTOM 선택 시) =====
        if (effectiveMarginPreset == MarginPreset.CUSTOM) {
            MarginInputFields(
                currentPageSettings = currentPageSettings,
                onMarginsChanged = { leftEmu, topEmu, rightEmu, bottomEmu ->
                    onPageSettingsChanged(
                        currentPageSettings.copy(
                            margins = PageMargins(
                                left = leftEmu,
                                top = topEmu,
                                right = rightEmu,
                                bottom = bottomEmu
                            )
                        )
                    )
                }
            )
        }
    }
}

// ===== Helper extensions (Presentation Layer 영역) =====

/**
 * [PageSettings] 의 [PageSize] 를 [PageSizePreset] 으로 자동 감지.
 *
 * 일치하지 않으면 [PageSizePreset.CUSTOM] 반환.
 */
private fun detectPageSizePreset(settings: PageSettings): PageSizePreset {
    val width = settings.pageSize.widthEmu.toInt()
    val height = settings.pageSize.heightEmu.toInt()
    return PageSizePreset.fromDimensions(width, height)
}

/**
 * [PageMargins] 를 [MarginPreset] 으로 자동 감지.
 *
 * 일치하지 않으면 [MarginPreset.CUSTOM] 반환.
 *
 * `internal` 가시성 — 이 파일의 파생 판정 표시뿐 아니라, Presentation 화면 결선 계층의
 * 명시 상태 seed 산식도 동일 함수를 경유해야 한다(DRY — EMU 정수를 좁혀 비교하는 산식이
 * 두 곳에 복제되지 않게 한다).
 */
internal fun detectMarginPreset(margins: PageMargins): MarginPreset {
    return MarginPreset.fromMargins(
        left = margins.left.toInt(),
        top = margins.top.toInt(),
        right = margins.right.toInt(),
        bottom = margins.bottom.toInt()
    )
}

/**
 * [PageSettings] 에 [PageSizePreset] 적용 — 새 [PageSize] 로 copy.
 *
 * [PageSizePreset.CUSTOM] 은 값 공간에 대응점이 없어 항등 반환한다(현재 size 보존). 호출부가
 * CUSTOM 을 잘못 전달해도 값이 무변동으로 흡수되는 방어선이다.
 */
private fun PageSettings.applyPagePreset(preset: PageSizePreset): PageSettings {
    if (preset == PageSizePreset.CUSTOM) return this
    return copy(
        pageSize = PageSize(
            widthEmu = preset.widthEMU.toLong(),
            heightEmu = preset.heightEMU.toLong()
        )
    )
}

/**
 * [PageSettings] 에 [MarginPreset] 적용 — 새 [PageMargins] 로 copy.
 *
 * [MarginPreset.CUSTOM] 은 값 공간에 대응점이 없어 항등 반환한다(현재 margins 보존, UI 가
 * 직접 입력 받음). [LayoutTab] 의 여백 드롭다운 콜백은 CUSTOM 선택을 명시 상태 갱신으로만
 * 처리하고 본 함수를 호출하지 않으므로, 정상 경로에서 이 분기는 도달하지 않는다 — 호출부의
 * 오결선을 값 무변동으로 흡수하는 방어선이다.
 */
private fun PageSettings.applyMarginPreset(preset: MarginPreset): PageSettings {
    if (preset == MarginPreset.CUSTOM) return this
    return copy(
        margins = PageMargins(
            left = preset.leftEMU.toLong(),
            top = preset.topEMU.toLong(),
            right = preset.rightEMU.toLong(),
            bottom = preset.bottomEMU.toLong()
        )
    )
}

// ===== 하위 Composable =====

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
                .testTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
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
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    modifier = Modifier.testTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + preset.name)
                )
            }
        }
    }
}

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
                .testTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)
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
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    modifier = Modifier.testTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + preset.name)
                )
            }
        }
    }
}

@Composable
private fun MarginInputFields(
    currentPageSettings: PageSettings,
    onMarginsChanged: (leftEmu: Long, topEmu: Long, rightEmu: Long, bottomEmu: Long) -> Unit
) {
    val margins = currentPageSettings.margins

    var topText by remember(margins.top) {
        mutableStateOf(formatMm(emuToMm(margins.top)))
    }
    var bottomText by remember(margins.bottom) {
        mutableStateOf(formatMm(emuToMm(margins.bottom)))
    }
    var leftText by remember(margins.left) {
        mutableStateOf(formatMm(emuToMm(margins.left)))
    }
    var rightText by remember(margins.right) {
        mutableStateOf(formatMm(emuToMm(margins.right)))
    }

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
                    val emu = parseMmToEmu(topText, margins.top)
                    onMarginsChanged(margins.left, emu, margins.right, margins.bottom)
                },
                modifier = Modifier.weight(1f)
            )
            MarginTextField(
                label = "하단",
                value = bottomText,
                onValueChange = { bottomText = it },
                onCommit = {
                    val emu = parseMmToEmu(bottomText, margins.bottom)
                    onMarginsChanged(margins.left, margins.top, margins.right, emu)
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
                    val emu = parseMmToEmu(leftText, margins.left)
                    onMarginsChanged(emu, margins.top, margins.right, margins.bottom)
                },
                modifier = Modifier.weight(1f)
            )
            MarginTextField(
                label = "우측",
                value = rightText,
                onValueChange = { rightText = it },
                onCommit = {
                    val emu = parseMmToEmu(rightText, margins.right)
                    onMarginsChanged(margins.left, margins.top, emu, margins.bottom)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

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

// ===== 유틸리티 — EMU ↔ mm 변환 (ISO/IEC 29500: 1 mm = 36,000 EMU) =====

private const val EMU_PER_MM_LONG: Long = 36_000L
private const val MIN_MARGIN_EMU: Long = 0L
private const val MAX_MARGIN_EMU: Long = 100L * EMU_PER_MM_LONG  // 100mm

private fun emuToMm(emu: Long): Float = emu.toFloat() / EMU_PER_MM_LONG.toFloat()

private fun mmToEmu(mm: Float): Long = (mm * EMU_PER_MM_LONG.toFloat()).toLong()

private fun formatMm(mm: Float): String {
    return if (mm == mm.toInt().toFloat()) {
        "${mm.toInt()}"
    } else {
        "%.1f".format(mm)
    }
}

private fun parseMmToEmu(text: String, fallbackEmu: Long): Long {
    val mm = text.toFloatOrNull() ?: return fallbackEmu
    if (mm < 0f) return fallbackEmu
    val emu = mmToEmu(mm)
    return emu.coerceIn(MIN_MARGIN_EMU, MAX_MARGIN_EMU)
}

// ===== Previews =====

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

/**
 * [LayoutTab] 내부 드롭다운 노드의 테스트 가시성 태그 — 테스트가 실제 렌더 노드를 식별하기
 * 위한 식별자다. 프로덕션 동작·레이아웃에 영향을 주지 않는다 ([androidx.compose.ui.platform
 * .testTag] 는 semantics 메타데이터만 부여).
 *
 * 두 프리셋("사용자 정의")이 앵커 표시값·드롭다운 항목 라벨에서 동시에 겹치므로(용지·여백
 * 두 드롭다운 + 앵커 EditableText 3중 중복), 텍스트 단독 식별은 노드 오귀속 위험이 있다 —
 * 본 태그가 유일 신뢰 가능한 식별 수단이다.
 */
object LayoutTabTestTags {
    /**
     * 용지 크기 드롭다운 앵커([OutlinedTextField]) — 열거·앵커 표시값(파생 CUSTOM 문서에서도
     * "사용자 정의" 유지) 단언의 유일 식별 지점.
     */
    const val PAGE_SIZE_ANCHOR: String = "layout_tab_page_size_anchor"

    /** 여백 프리셋 드롭다운 앵커 — 앵커 표시값(EditableText) 단언의 유일 식별 지점. */
    const val MARGIN_PRESET_ANCHOR: String = "layout_tab_margin_preset_anchor"

    /**
     * 용지 크기 드롭다운 메뉴 항목 접두 — 실 태그는
     * `"$PAGE_SIZE_ITEM_PREFIX${preset.name}"` (예: `"layout_tab_page_size_item_A4"`).
     * CUSTOM 열거 부재(absence)·양성 컨트롤(A4/A5 존재) 단언에 쓰인다.
     */
    const val PAGE_SIZE_ITEM_PREFIX: String = "layout_tab_page_size_item_"

    /**
     * 여백 프리셋 드롭다운 메뉴 항목 접두 — 실 태그는
     * `"$MARGIN_PRESET_ITEM_PREFIX${preset.name}"` (예: `"layout_tab_margin_preset_item_CUSTOM"`).
     * CUSTOM 항목 클릭 단언에 쓰인다.
     */
    const val MARGIN_PRESET_ITEM_PREFIX: String = "layout_tab_margin_preset_item_"
}
