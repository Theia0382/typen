package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.model.Orientation
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import java.util.Locale
import kotlin.math.abs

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
 * 명시 의도 채널이다. `null` 은 "명시 의도 미주입 → [PageSettings.margins] 로부터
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
 *   `null` 은 명시 의도 미주입 — [PageSettings.margins] 로부터의 파생 판정만 쓴다.
 * @param onMarginPresetSelected 여백 드롭다운에서 프리셋을 선택했을 때 상향되는 이벤트.
 *   [MarginPreset.CUSTOM] 선택을 포함해 모든 선택에서 발화하며, 값 변경(
 *   [onPageSettingsChanged])과 독립적으로 상태만 알린다.
 * @param onFocusClaimChanged 사용자 정의 여백 mm 필드의 편집형 양보(claim) 신호. 필드가
 *   focus 를 획득/상실(또는 dispose)할 때마다 발화하며, 호출부(EditorScreen)까지 4홉으로
 *   상향돼 IME 기본 focus 소유자의 조건부 재획득 판정(`shouldReclaimImeFocus`)을 구동한다.
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayoutTab(
    currentPageSettings: PageSettings,
    onPageSettingsChanged: (PageSettings) -> Unit,
    selectedMarginPreset: MarginPreset? = null,
    onMarginPresetSelected: (MarginPreset) -> Unit = {},
    onFocusClaimChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(ToolbarDimens.PanelContentPadding)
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
                    // D3 공통 헬퍼 — 편집 면 clamp(ⓐ, MarginInputFields 내부)를 거친 값이라도
                    // copy 직전 여기서 다시 4면 전체를 clampMarginsToPageSize 로 통과시킨다
                    // (잔여 그물, 이미 clamp 된 값에는 항등). 이 관문이 PageSettings.copy 로
                    // margins 를 바꾸는 3지점 중 (i) 의 최종 방어선이다.
                    onPageSettingsChanged(
                        currentPageSettings.copy(
                            margins = clampMarginsToPageSize(
                                margins = PageMargins(
                                    left = leftEmu,
                                    top = topEmu,
                                    right = rightEmu,
                                    bottom = bottomEmu
                                ),
                                pageSize = currentPageSettings.pageSize
                            )
                        )
                    )
                },
                onFocusClaimChanged = onFocusClaimChanged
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
 * CUSTOM 을 잘못 전달해도 값이 무변동으로 흡수되는 방어선이다 — **이 early-return 은 제거
 * 불가다**: [PageSizePreset.CUSTOM] 의 `widthEMU`/`heightEMU` 는 0 더미값이라, 분기를 지우면
 * `PageSize(0, 0)` 로 copy 하면서 [PageSettings] init 이 I-P2(여백 합 < 치수, strict less)를
 * 위반해 즉시 throw 한다(clamp 를 거쳐도 4면이 0 이 되어 `0 < 0` 이 거짓이므로 마찬가지다).
 *
 * D3 — 새 치수가 현재 `margins` 보다 작아 I-P2 를 위반할 수 있으므로, `margins` 를
 * [clampMarginsToPageSize] 로 새 치수 대비 일괄 coerce 한 뒤 단일 `copy` 로 반영한다(새
 * `pageSize` 확정 → margins coerce → copy 1회 — 중간에 I-P2 위반 상태의 [PageSettings] 를
 * 만들지 않는다).
 *
 * `internal` 인 이유는 같은 모듈의 단위 테스트(`LayoutTabMarginClampTest` — T5)가 **본 함수를
 * 직접 호출해** 함수 내부의 clamp 경유를 단언하기 때문이다. 그 직접 호출 오라클이 보는 범위는
 * 함수 내부까지다 — UI **호출부**(용지 드롭다운 항목 클릭 → 본 확장 함수 호출)의 결선은
 * `LayoutTabPresetDropdownTest` 의 **G5-a** 만 검출한다(호출부를 인라인 `copy` 로 되돌리는
 * 변이에서 G5-a 만 RED 로 실증됐다). 두 가드는 검출 대상이 다르므로 어느 한쪽을 중복으로
 * 보고 제거하면 결선 회귀가 무가드로 남는다.
 */
internal fun PageSettings.applyPagePreset(preset: PageSizePreset): PageSettings {
    if (preset == PageSizePreset.CUSTOM) return this
    val newPageSize = PageSize(
        widthEmu = preset.widthEMU.toLong(),
        heightEmu = preset.heightEMU.toLong()
    )
    return copy(
        pageSize = newPageSize,
        margins = clampMarginsToPageSize(margins, newPageSize)
    )
}

/**
 * [PageSettings] 에 [MarginPreset] 적용 — 새 [PageMargins] 로 copy.
 *
 * [MarginPreset.CUSTOM] 은 값 공간에 대응점이 없어 항등 반환한다(현재 margins 보존, UI 가
 * 직접 입력 받음). [LayoutTab] 의 여백 드롭다운 콜백은 CUSTOM 선택을 명시 상태 갱신으로만
 * 처리하고 본 함수를 호출하지 않으므로, 정상 경로에서 이 분기는 도달하지 않는다 — 호출부의
 * 오결선을 값 무변동으로 흡수하는 방어선이다.
 *
 * D3 — 프리셋 4면이 현재 `pageSize` 대비 I-P2 를 위반할 수 있으므로(예: 비프리셋 협소
 * 용지에 NORMAL 프리셋 적용), 조립한 4면을 [clampMarginsToPageSize] 로 현재 치수 대비
 * coerce 한 뒤 단일 `copy` 로 반영한다.
 *
 * `internal` 의 이유와 가드 분담은 [applyPagePreset] 와 동형이다 — 함수 내부의 clamp 경유는
 * `LayoutTabMarginClampTest`(T5)의 직접 호출이, UI **호출부**(여백 드롭다운 항목 클릭 → 본
 * 확장 함수 호출)의 결선은 `LayoutTabPresetDropdownTest` 의 **G5-b** 가 검출한다.
 */
internal fun PageSettings.applyMarginPreset(preset: MarginPreset): PageSettings {
    if (preset == MarginPreset.CUSTOM) return this
    val newMargins = PageMargins(
        left = preset.leftEMU.toLong(),
        top = preset.topEMU.toLong(),
        right = preset.rightEMU.toLong(),
        bottom = preset.bottomEMU.toLong()
    )
    return copy(margins = clampMarginsToPageSize(newMargins, pageSize))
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
            // P2/P7: 용지 열거는 CUSTOM 숨김 (선택형 입력 UI 부재 — 죽은 항목). 단 파생 CUSTOM
            // 문서의 앵커는 displayName("사용자 정의") 표시를 유지한다(위 OutlinedTextField
            // value, 무변경) — 실 크기를 어떤 프리셋으로도 오표시하지 않는 정보 정직 우선.
            // 여백 드롭다운([MarginPresetDropdown])은 CUSTOM 을 열거 유지 — 두 드롭다운의
            // 의도적 비대칭(용지 CUSTOM 은 입력 UI 부재, 여백 CUSTOM 은 mm 필드로 입력 가능).
            PageSizePreset.entries.filter { it != PageSizePreset.CUSTOM }.forEach { preset ->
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

/**
 * 여백 사용자 정의 입력 필드 4종 (상단/하단/좌측/우측).
 *
 * # commit 계산의 읽기 원천 — 로컬 committed snapshot + 상류 변화 keying
 *
 * 4면 commit 은 각각 독립 발화하며(동시 commit 재설계 아님), dispatch 결과가 상위
 * ([currentPageSettings]) 로 되돌아오기까지는 비동기 왕복(dispatch → ViewModel →
 * StateFlow → recomposition)이 있다. 그 창 안에서 두 번째 필드가 commit 되면, 상위
 * `margins` 를 직접 캡처하는 계산은 첫 번째 필드의 변경을 아직 보지 못해(stale) 그
 * 변경을 잃는다. 본문의 `committedMargins` 는 이 창 안에서도 직전 commit 결과를 다음 commit
 * 의 읽기 원천으로 넘겨주는 로컬 스냅샷이다.
 *
 * 매 recomposition 마다 무조건 상위 값으로 되쓰면(무조건 `SideEffect`) 4면 텍스트 상태
 * 변경(형제 필드 타이핑)만으로도 스냅샷이 stale 상위로 되돌아가 같은 결함이 재발한다 —
 * 그래서 `lastUpstream` 과 대조해 상위가 **실제로 바뀐 순간에만** 재동기화한다("상류 변화
 * keying"). 외부 유입(상류 clamp 보정·Undo 등)은 이 재동기화로 스냅샷에 반영된다.
 *
 * # 재표시 불변식 — 필드는 언제나 commit 확정값을 표시한다
 *
 * 4면 각각의 `onCommit` 은 clamp 를 거친 확정 EMU 값을 산출한 직후, 해당 면의 텍스트 state
 * (`topText`/`bottomText`/`leftText`/`rightText`)를 그 확정값의 `formatMm` 표시 문자열로 되쓴다.
 * 파싱 불가(빈 칸 등)로 값이 fallback(원값 무변동)에 머물든, 상한 초과 입력이 clamp 로
 * 포화되든, commit 후 필드는 항상 실제 커밋된 값을 보여준다 — 입력 도중의 임시 텍스트가
 * commit 이후까지 살아남는 경우는 없다.
 *
 * @param onMarginsChanged 4면 mm 커밋 값을 EMU 로 상향하는 콜백. 전달값은 이미 편집 면
 *   clamp([clampSingleMarginEmu], ⓐ)를 거친 값이며, 호출부(copy 직전)의 공통 헬퍼
 *   ([clampMarginsToPageSize])가 최종 관문이다 — 본 콜백은 두 단계 사이의 중간 계약이다.
 * @param onFocusClaimChanged 4면 필드 공유 — 어느 필드든 focus 획득/상실(또는 dispose)마다
 *   발화하는 편집형 양보(claim) 신호. [LayoutTab] 로 그대로 상향한다.
 */
@Composable
private fun MarginInputFields(
    currentPageSettings: PageSettings,
    onMarginsChanged: (leftEmu: Long, topEmu: Long, rightEmu: Long, bottomEmu: Long) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit
) {
    val margins = currentPageSettings.margins
    val pageSize = currentPageSettings.pageSize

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

    val committedMargins = remember { mutableStateOf(margins) }
    var lastUpstream by remember { mutableStateOf(margins) }
    SideEffect {
        if (margins != lastUpstream) {
            lastUpstream = margins
            committedMargins.value = margins
        }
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
                    // ⓐ 편집 면(상단)만 clamp — 반대 면(하단)은 건드리지 않는다(min-intervention).
                    val base = committedMargins.value
                    val emu = clampSingleMarginEmu(
                        valueEmu = resolveCommittedEmu(parseMmToEmu(topText, base.top), base.top),
                        oppositeEmu = base.bottom,
                        pageDimensionEmu = pageSize.heightEmu
                    )
                    committedMargins.value = base.copy(top = emu)
                    topText = formatMm(emuToMm(emu))
                    onMarginsChanged(base.left, emu, base.right, base.bottom)
                },
                onFocusClaimChanged = onFocusClaimChanged,
                modifier = Modifier.weight(1f)
            )
            MarginTextField(
                label = "하단",
                value = bottomText,
                onValueChange = { bottomText = it },
                onCommit = {
                    val base = committedMargins.value
                    val emu = clampSingleMarginEmu(
                        valueEmu = resolveCommittedEmu(parseMmToEmu(bottomText, base.bottom), base.bottom),
                        oppositeEmu = base.top,
                        pageDimensionEmu = pageSize.heightEmu
                    )
                    committedMargins.value = base.copy(bottom = emu)
                    bottomText = formatMm(emuToMm(emu))
                    onMarginsChanged(base.left, base.top, base.right, emu)
                },
                onFocusClaimChanged = onFocusClaimChanged,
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
                    val base = committedMargins.value
                    val emu = clampSingleMarginEmu(
                        valueEmu = resolveCommittedEmu(parseMmToEmu(leftText, base.left), base.left),
                        oppositeEmu = base.right,
                        pageDimensionEmu = pageSize.widthEmu
                    )
                    committedMargins.value = base.copy(left = emu)
                    leftText = formatMm(emuToMm(emu))
                    onMarginsChanged(emu, base.top, base.right, base.bottom)
                },
                onFocusClaimChanged = onFocusClaimChanged,
                modifier = Modifier.weight(1f)
            )
            MarginTextField(
                label = "우측",
                value = rightText,
                onValueChange = { rightText = it },
                onCommit = {
                    val base = committedMargins.value
                    val emu = clampSingleMarginEmu(
                        valueEmu = resolveCommittedEmu(parseMmToEmu(rightText, base.right), base.right),
                        oppositeEmu = base.left,
                        pageDimensionEmu = pageSize.widthEmu
                    )
                    committedMargins.value = base.copy(right = emu)
                    rightText = formatMm(emuToMm(emu))
                    onMarginsChanged(base.left, base.top, emu, base.bottom)
                },
                onFocusClaimChanged = onFocusClaimChanged,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * 여백 mm 편집 필드 — 편집형 양보(claim) 신호의 생산자.
 *
 * focus 획득/상실마다 [onFocusClaimChanged] 를 발화해(획득=true/상실=false, 실제 전이에서만
 * — `claiming` 대조로 중복 발화 방지) IME 기본 focus 소유자의 조건부 재획득을 억제·해제한다.
 * `DisposableEffect` 는 focus 를 쥔 채 필드가 컴포지션에서 이탈(LAYOUT 탭 이탈 등)해도
 * claim 이 stale 로 남지 않도록 release 를 보증한다.
 *
 * Enter(HW)·소프트 "완료"(`ImeAction.Done`)는 [LocalFocusManager] 의 `clearFocus()` 로
 * **편집 종료 신호만** 발화한다 — commit 트리거는 `onFocusChanged` 의 blur 단독이며(단일
 * 진실 공급원), Enter/Done 은 그 blur 를 유발할 뿐 commit 을 직접 호출하지 않는다. 키보드
 * 가시 거동은 `hide()` 를 병기하지 않고 IME 기본 소유자 회수(claim 해제 → 문서 편집용
 * IME 세션 전환)에 위임한다. **이 형태는 mm 필드의 blur 단독 commit 이라는 단일 진실
 * 공급원에 종속된 결선이므로, `onDone` 에서 commit 을 직접 호출하는 다른 필드의 결선을 이
 * 컴포저블의 선례로 삼지 않는다.**
 */
@Composable
private fun MarginTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onCommit: () -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var claiming by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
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
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier.onFocusChanged { focusState ->
            if (focusState.isFocused != claiming) {
                claiming = focusState.isFocused
                onFocusClaimChanged(focusState.isFocused)
            }
            if (!focusState.isFocused) {
                onCommit()
            }
        }
    )
    DisposableEffect(Unit) {
        onDispose { if (claiming) onFocusClaimChanged(false) }
    }
}

// ===== 유틸리티 — EMU ↔ mm 변환 + D3 clamp (PageSettings.copy 방어) =====

/**
 * [CoordinateSystem.EMU_PER_MM] 위임 — Long 산술 편의 폭 승격. 사설 재정의 아님 (SSoT 준수).
 */
private val EMU_PER_MM_LONG: Long = CoordinateSystem.EMU_PER_MM.toLong()
private const val MIN_MARGIN_EMU: Long = 0L

/**
 * mm 필드 입력 상한 (100mm). [EMU_PER_MM_LONG] 이 컴파일 타임 상수가 아니게 되어(P4 위임)
 * 본 선언도 `const` 를 유지할 수 없다 — 초기화식이 비-const 표현이면 `const val` 요건이 깨진다.
 */
private val MAX_MARGIN_EMU: Long = 100L * EMU_PER_MM_LONG  // 100mm

private fun emuToMm(emu: Long): Float = emu.toFloat() / EMU_PER_MM_LONG.toFloat()

private fun mmToEmu(mm: Float): Long = (mm * EMU_PER_MM_LONG.toFloat()).toLong()

/**
 * mm 값을 필드 표시 문자열로 포맷한다 — 소수점 표기는 [Locale.ROOT] 로 고정한다(P21).
 *
 * 기본 로케일을 따르면 소수 구분자가 로케일별로 갈려(예: GERMANY `"12,7"`) 재파싱이
 * 실패하고 필드가 fallback 값으로 되돌아간다. 정수 mm(`mm == mm.toInt().toFloat()`)는 로케일
 * 분기(`%.1f`)에 도달하지 않고 정수 표기로 빠지므로 로케일 무관이다 — 로케일 고정의 관측
 * 대상은 소수부가 있는 값뿐이며, 회귀 가드도 그 값(12.7mm)의 렌더 노드로 관측한다.
 */
private fun formatMm(mm: Float): String {
    return if (mm == mm.toInt().toFloat()) {
        "${mm.toInt()}"
    } else {
        "%.1f".format(Locale.ROOT, mm)
    }
}

private fun parseMmToEmu(text: String, fallbackEmu: Long): Long {
    val mm = text.toFloatOrNull() ?: return fallbackEmu
    if (mm < 0f) return fallbackEmu
    val emu = mmToEmu(mm)
    return emu.coerceIn(MIN_MARGIN_EMU, MAX_MARGIN_EMU)
}

/**
 * mm ↔ EMU 표시 포맷 왕복에서 생기는 ±1 EMU 드리프트를 흡수 — 절사 경계값(예: cap 적용 후
 * `2,663,999 EMU`)이 `formatMm` → 재파싱을 거치면 반올림으로 1 EMU 달라질 수 있다(예:
 * `73.99997mm` → `"74.0"` → `2,664,000`). 그 드리프트가 "값이 실제로 달라졌다" 로 오판되면
 * 무조작 focus 이탈만으로도 허위 dispatch 가 발생한다.
 *
 * `0.1mm = 3,600 EMU` 이므로 `±1 EMU` tolerance 는 최소 유효 편집(0.1mm)의 1/3600 — 실 편집을
 * 삼킬 수 없다.
 *
 * @param parsedEmu 표시 텍스트를 재파싱해 얻은 EMU 값
 * @param currentEmu commit 직전 기준값 (드리프트 판정의 원점)
 * @return `|parsedEmu - currentEmu| <= 1` 이면 [currentEmu](항등 보존), 아니면 [parsedEmu]
 */
internal fun resolveCommittedEmu(parsedEmu: Long, currentEmu: Long): Long =
    if (abs(parsedEmu - currentEmu) <= 1L) currentEmu else parsedEmu

/**
 * (i) 단일 면 편집용 보조 clamp — I-P2(합 < 치수, strict less) 를 편집 면의 상한으로 환산.
 *
 * 반환 = `valueEmu.coerceIn(0, min(MAX_MARGIN_EMU, pageDimensionEmu - oppositeEmu - 1))`.
 * 정상 경로에서 상한은 항상 비음수다 — 호출 시점의 [PageSettings] 는 이미 I-P2 를 만족하므로
 * `oppositeEmu < pageDimensionEmu` 이고, 따라서 `pageDimensionEmu - oppositeEmu - 1 >= 0`
 * 이 성립한다. 다만 본 함수는 `internal` 이라 모듈 안 어디서든 계약 밖 인자로 호출될 수 있고
 * [PageMargins]/[PageSize] 는 init 검증이 없으므로, 상한을 하한 미만으로 떨어뜨리지 않도록
 * `coerceAtLeast(MIN_MARGIN_EMU)` 로 total 화한다 — 방어층 자신이
 * `coerceIn(empty range)` 로 크래시하는 경로를 남기지 않는다(계약 밖 입력은 0 으로 수렴).
 *
 * 방어의 최종 책임자는 [clampMarginsToPageSize] 다 — 본 함수는 "편집한 면만 조정된다" 는
 * UX 상의 놀람 최소화 목적으로 그 상류(mm commit 지점)에만 얹힌다.
 *
 * @param valueEmu 편집 중인 면의 커밋 후보값 (EMU)
 * @param oppositeEmu 같은 축 반대 면의 현재값 (EMU)
 * @param pageDimensionEmu 같은 축의 Portrait 정준 치수 (EMU — 폭이면 [PageSize.widthEmu],
 *   높이면 [PageSize.heightEmu])
 */
internal fun clampSingleMarginEmu(valueEmu: Long, oppositeEmu: Long, pageDimensionEmu: Long): Long {
    val upperBound = minOf(MAX_MARGIN_EMU, pageDimensionEmu - oppositeEmu - 1)
        .coerceAtLeast(MIN_MARGIN_EMU)
    return valueEmu.coerceIn(MIN_MARGIN_EMU, upperBound)
}

/**
 * 공통 헬퍼 — 4면 일괄 clamp. [PageSettings.copy] 로 `margins` 를 바꾸는 모든 지점이 본
 * 함수를 마지막 관문으로 경유한다 (D3 — I-P2 크래시 방어).
 *
 * 축별로 합이 치수 이상일 때만 그 축 양면을 `(치수 - 1) / 2` 로 cap 한다. 비위반 축은
 * 항등(min-intervention) — 위반이 없는 조합에 대해 기존 유효 입력을 절사하지 않는다. cap
 * 후 합은 `2 * floor((치수 - 1) / 2) <= 치수 - 1 < 치수` 이므로(Long 나눗셈은 floor 라
 * `치수 - 1` 이 홀수면 합이 `치수 - 2` 가 된다 — 등식이 아니라 부등식이다) I-P2 충족이
 * 산식만으로 증명된다. 이미 clamp 된 값에 대해서는 항등이므로, 상류에
 * [clampSingleMarginEmu] 같은 다른 방어가 있어도 무해하다.
 *
 * clamp 는 Portrait 정준 치수([PageSize.widthEmu] / [PageSize.heightEmu]) 대비다 — I-P2
 * 자체가 orientation 을 모른다.
 */
internal fun clampMarginsToPageSize(margins: PageMargins, pageSize: PageSize): PageMargins {
    val (clampedLeft, clampedRight) = if (margins.left + margins.right >= pageSize.widthEmu) {
        val cap = (pageSize.widthEmu - 1) / 2
        cap to cap
    } else {
        margins.left to margins.right
    }
    val (clampedTop, clampedBottom) = if (margins.top + margins.bottom >= pageSize.heightEmu) {
        val cap = (pageSize.heightEmu - 1) / 2
        cap to cap
    } else {
        margins.top to margins.bottom
    }
    return PageMargins(left = clampedLeft, top = clampedTop, right = clampedRight, bottom = clampedBottom)
}

// ===== Previews =====

@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun LayoutTabDefaultPreview() {
    DocunoteTheme {
        LayoutTab(
            currentPageSettings = PageSettings(),
            onPageSettingsChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 240, heightDp = 600)
@Composable
fun LayoutTabDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        LayoutTab(
            currentPageSettings = PageSettings(),
            onPageSettingsChanged = {},
            onFocusClaimChanged = {}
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
