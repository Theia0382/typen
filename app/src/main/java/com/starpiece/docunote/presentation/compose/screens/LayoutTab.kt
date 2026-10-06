package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.CoordinateValidator
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import com.starpiece.docunote.presentation.compose.components.OutlinedStateTextField
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.util.editableFocusClaim
import com.starpiece.docunote.presentation.compose.util.rememberEditableFocusClaimState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * LAYOUT 탭 컨텐츠 (용지 크기·폭·높이 / 방향 / 여백).
 *
 * # PageSettings 정합
 *
 * [PageSettings] 는 helper API 없이 sub-data class([PageSize] / [PageMargins]) 만 보유한다.
 * 방향은 별도 필드가 아니라 [PageSize.isWide] 파생이며, 방향 토글은
 * `currentPageSettings.withPageSize(currentPageSettings.pageSize.transposed())` 를
 * 발행한다 — `pageSize` 를 바꾸는 모든 경로는 이 단일 관문을 지난다.
 *
 * 두 번째 구조 불변이 있다 — 본 컴포저블이 발행하는 모든 [PageSettings] 는 로컬
 * `publish` 함수 하나만을 거친다. 그 함수는 상위 콜백을 직접 호출하기 전에 본문 최소
 * 여백 보장 정규화(editor Spec §26.4)를 적용하므로, 값을 바꾸는 6개 발행 지점 중
 * 어느 것도 정규화를 우회할 수 없다. 이 구조는 [com.starpiece.docunote.domain.document
 * .model.PageExtentResidueSourceGateTest] 가 pin 한다.
 *
 * # 용지 프리셋 명시 상태 (의도 채널, one-shot)
 *
 * [selectedPageSizePreset] 은 사용자가 용지 드롭다운에서 [PageSizePreset.CUSTOM] 을 고른
 * 직후를 나타내는 명시 의도 채널이다. `null` 은 명시 의도 미주입을 뜻하며 이때는
 * [detectPageSizePreset] 파생 판정만으로 CUSTOM 여부가 정해진다.
 *
 * 여백 채널([selectedMarginPreset])과 소유자·수명이 다르다 — **여백은 sticky(EditorScreen
 * 상주 + owner 전환 재-seed, [ADR-0019]·[ADR-0034]가 요구), 용지는 one-shot(ToolbarPanel
 * 상주 + `(ownerPageId, pageSize)` 리셋)** 이다. 이 비대칭은 결함이 아니라, 프리셋
 * 치수와 일치하는 임의 입력은 `fromDimensions` 역추론으로 프리셋 라벨로 복귀해야 한다는 요구의
 * 직접 귀결이다 — 용지 채널이 여백처럼 sticky 면 210×297 을 입력해도 앵커가 "사용자 정의"
 * 에 머물러 그 요구를 위반한다. 값이 커밋되어 `pageSize` 가 바뀌는 순간, 또는 대상 페이지가
 * 전환되는 순간 소멸하며, 그 뒤로는 파생 판정이 전부를 결정한다.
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
 * 앵커는 다른 프리셋명을 표시)가 구조적으로 배제된다. 용지 채널의 `effectivePagePreset` 도
 * 같은 형태의 게이트 조건이다.
 *
 * @param currentPageSettings 현재 페이지 설정 ([PageSettings])
 * @param onPageSettingsChanged 페이지 설정 변경 콜백
 * @param selectedPageSizePreset 사용자가 마지막으로 선택한 용지 프리셋 (명시 의도 채널,
 *   one-shot). `null` 은 명시 의도 미주입 — [PageSettings.pageSize] 로부터의 파생 판정만
 *   쓴다.
 * @param onPageSizePresetSelected 용지 드롭다운에서 프리셋을 선택했을 때 상향되는 이벤트.
 *   [PageSizePreset.CUSTOM] 선택을 포함해 모든 선택에서 발화하며, 값 변경(
 *   [onPageSettingsChanged])과 독립적으로 상태만 알린다.
 * @param selectedMarginPreset 사용자가 마지막으로 선택한 여백 프리셋 (명시 의도 채널).
 *   `null` 은 명시 의도 미주입 — [PageSettings.margins] 로부터의 파생 판정만 쓴다.
 * @param onMarginPresetSelected 여백 드롭다운에서 프리셋을 선택했을 때 상향되는 이벤트.
 *   [MarginPreset.CUSTOM] 선택을 포함해 모든 선택에서 발화하며, 값 변경(
 *   [onPageSettingsChanged])과 독립적으로 상태만 알린다.
 * @param onFocusClaimChanged 사용자 정의 여백 4면·용지 폭·높이 mm 필드의 편집형 양보(claim)
 *   신호. 필드가 focus 를 획득/상실(또는 dispose)할 때마다 발화하며, 호출부(EditorScreen)
 *   까지 4홉으로 상향돼 IME 기본 focus 소유자의 조건부 재획득 판정(`shouldReclaimImeFocus`)
 *   을 구동한다. 이 탭이 자기 앵커 열기 판정용으로 같은 신호를 지역 집계(tee)한다 — 신호
 *   자체는 그대로 상향한다.
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayoutTab(
    currentPageSettings: PageSettings,
    onPageSettingsChanged: (PageSettings) -> Unit,
    selectedPageSizePreset: PageSizePreset? = null,
    onPageSizePresetSelected: (PageSizePreset) -> Unit = {},
    selectedMarginPreset: MarginPreset? = null,
    onMarginPresetSelected: (MarginPreset) -> Unit = {},
    onFocusClaimChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    // 발행 정규화 단일 관문 — 이 함수 하나만 onPageSettingsChanged 를 직접 호출한다.
    // 아래 6 발행 지점은 전부 이 함수를 거친다(editor Spec §26.4).
    fun publish(settings: PageSettings) = onPageSettingsChanged(settings.withContentFloor())

    val focusManager = LocalFocusManager.current
    val ownClaims = rememberEditableFocusClaimState()
    // 이 탭 하위 편집형 필드의 양보 상태를 함께 집계(tee)한다 — 신호를 걸러내거나 바꾸지 않고
    // 그대로 상향하며, 판단(아래 yieldOwnClaim)은 이 탭 자신의 앵커에만 쓴다(editor Spec §18.2).
    val teeFocusClaim: (Boolean) -> Unit = { focused ->
        ownClaims.onClaimChanged(focused)
        onFocusClaimChanged(focused)
    }
    // 용지·여백 앵커가 열리기 직전 — 이 탭의 필드가 focus 를 쥐고 있으면 그 focus 를 해제해
    // blur 단독 commit 규약(editor Spec §26.4)대로 편집 중 값을 확정시킨다(editor Spec §18.9).
    val yieldOwnClaim: () -> Unit = { if (ownClaims.claims > 0) focusManager.clearFocus() }

    Column(
        modifier = modifier
            .padding(ToolbarDimens.PanelContentPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ===== Section 1: 용지 크기 =====
        Text(
            text = "용지 크기 (mm)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 파생 판정(값 채널)과 명시 상태(의도 채널, one-shot)를 effective 단일 값으로
        // 합성한다 — 여백 드롭다운의 [effectiveMarginPreset] 합성과 동형. CUSTOM 은 값 공간에 대응점이 없는 유일한
        // 프리셋이라, 의도 채널이 값 채널을 이기는 지점을 CUSTOM 하나로 한정한다.
        val detectedPagePreset = detectPageSizePreset(currentPageSettings)
        val effectivePagePreset =
            if (selectedPageSizePreset == PageSizePreset.CUSTOM) PageSizePreset.CUSTOM
            else detectedPagePreset
        PageSizeDropdown(
            currentPreset = effectivePagePreset,
            currentPageSettings = currentPageSettings,
            onPresetSelected = { preset ->
                // 상태 갱신(모든 선택 공통)과 값 적용 dispatch 를 분리한다 — 여백 [MarginPresetDropdown] 의 onPresetSelected 와
                // 동형. CUSTOM 은 값 공간에 대응점이 없어 dispatch 경로에 진입하지 않는다.
                onPageSizePresetSelected(preset)
                if (preset != PageSizePreset.CUSTOM) {
                    publish(currentPageSettings.applyPagePreset(preset))
                }
            },
            onOpening = yieldOwnClaim,
            modifier = Modifier.fillMaxWidth()
        )

        // ===== Section 1-b: 용지 폭·높이 (CUSTOM 선택 시) =====
        if (effectivePagePreset == PageSizePreset.CUSTOM) {
            PageSizeInputFields(
                currentPageSettings = currentPageSettings,
                onPageSizeChanged = { newPageSize ->
                    publish(currentPageSettings.withPageSize(newPageSize))
                },
                onFocusClaimChanged = teeFocusClaim
            )
        }

        HorizontalDivider()

        // ===== Section 2: 페이지 방향 =====
        //
        // effectivePagePreset(용지 앵커가 "사용자 정의" 로 표시되는 상태) 게이트로 섹션
        // 전체(후행 구분선 포함)를 감싼다 — 비프리셋 치수(정사각 포함)에서는 방향을 나타낼
        // 카탈로그 프리셋이 없으므로 세그먼트를 그리지 않고, 대신 위 폭·높이 필드가 방향을
        // 직접 표현한다(두 값 맞바꾸기 = 방향 반전). 프리셋 상태에서는 무조건 렌더된다.
        if (effectivePagePreset != PageSizePreset.CUSTOM) {
            Text(
                text = "방향",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 방향의 유일 파생 술어. 정사각(w == h)은 wide 가 아니다(세로 취급).
            val isWide = currentPageSettings.pageSize.isWide
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth()
            ) {
                SegmentedButton(
                    selected = !isWide,
                    onClick = {
                        publish(
                            if (isWide) {
                                currentPageSettings.withPageSize(currentPageSettings.pageSize.transposed())
                            } else {
                                currentPageSettings
                            }
                        )
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag(LayoutTabTestTags.ORIENTATION_TALL)
                ) {
                    Text("세로")
                }
                SegmentedButton(
                    selected = isWide,
                    onClick = {
                        publish(
                            if (!isWide) {
                                currentPageSettings.withPageSize(currentPageSettings.pageSize.transposed())
                            } else {
                                currentPageSettings
                            }
                        )
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag(LayoutTabTestTags.ORIENTATION_WIDE)
                ) {
                    Text("가로")
                }
            }

            HorizontalDivider()
        }

        // ===== Section 3: 여백 프리셋 =====
        Text(
            text = "여백 (mm)",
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
            currentPageSettings = currentPageSettings,
            onPresetSelected = { preset ->
                // 상태 갱신(모든 선택 공통)과 값 적용 dispatch 를 분리한다. CUSTOM 은 값
                // 공간에 대응점이 없어 dispatch 경로에 진입하지 않는다 — 상태 갱신만으로
                // effectiveMarginPreset 이 CUSTOM 이 되어 사용자 정의 입력 필드가 열린다.
                onMarginPresetSelected(preset)
                if (preset != MarginPreset.CUSTOM) {
                    publish(currentPageSettings.applyMarginPreset(preset))
                }
            },
            onOpening = yieldOwnClaim,
            modifier = Modifier.fillMaxWidth()
        )

        // ===== Section 4: 사용자 정의 여백 (CUSTOM 선택 시) =====
        if (effectiveMarginPreset == MarginPreset.CUSTOM) {
            MarginInputFields(
                currentPageSettings = currentPageSettings,
                onMarginsChanged = { leftEmu, topEmu, rightEmu, bottomEmu ->
                    // 공통 헬퍼 — 편집 면 clamp(ⓐ, MarginInputFields 내부)를 거친 값이라도
                    // copy 직전 여기서 다시 4면 전체를 PageMargins.clampedTo 로 통과시킨다
                    // (잔여 그물, 이미 clamp 된 값에는 항등). 이 관문은 PageSettings.copy 로
                    // margins 를 바꾸는 지점의 I-P2 잔여 그물이다 — 본문 20mm 하한 보장은
                    // publish 의 withContentFloor 발행 정규화가 진다.
                    publish(
                        currentPageSettings.copy(
                            margins = PageMargins(
                                left = leftEmu,
                                top = topEmu,
                                right = rightEmu,
                                bottom = bottomEmu
                            ).clampedTo(currentPageSettings.pageSize)
                        )
                    )
                },
                onFocusClaimChanged = teeFocusClaim
            )
        }
    }
}

// ===== Helper extensions (Presentation Layer 영역) =====

/**
 * [PageSettings] 의 [PageSize] 를 [PageSizePreset] 으로 자동 감지.
 *
 * 일치하지 않으면 [PageSizePreset.CUSTOM] 반환. [PageSizePreset.fromDimensions] 의 `Long`
 * 오버로드를 쓴다 — `Int` 로 좁히면 [Int.MAX_VALUE] 를 넘는 손편집 치수(로드 경로에서
 * 도달)가 wrap 되어 카탈로그와 우연히 일치할 때 CUSTOM 이 아닌 다른 프리셋으로 오라벨될
 * 수 있다.
 */
private fun detectPageSizePreset(settings: PageSettings): PageSizePreset {
    return PageSizePreset.fromDimensions(settings.pageSize.widthEmu, settings.pageSize.heightEmu)
}

/**
 * [PageMargins] 를 [MarginPreset] 으로 자동 감지.
 *
 * 일치하지 않으면 [MarginPreset.CUSTOM] 반환. [MarginPreset.fromMargins] 의 `Long`
 * 오버로드를 쓴다 — 좁힘 위험은 [detectPageSizePreset] 과 동형이다.
 *
 * `internal` 가시성 — 이 파일의 파생 판정 표시뿐 아니라, Presentation 화면 결선 계층의
 * 명시 상태 seed 산식도 동일 함수를 경유해야 한다(DRY — EMU 를 비교하는 산식이 두 곳에
 * 복제되지 않게 한다).
 */
internal fun detectMarginPreset(margins: PageMargins): MarginPreset {
    return MarginPreset.fromMargins(
        left = margins.left,
        top = margins.top,
        right = margins.right,
        bottom = margins.bottom
    )
}

/**
 * [PageSettings] 에 [PageSizePreset] 적용 — [PageSettings.withPageSize] 위임.
 *
 * 현재 방향([PageSize.isWide])을 유지한다 — 호스트가 wide 면 프리셋 카탈로그 치수를
 * [PageSize.transposed] 로 전치해 적용하고, 그렇지 않으면 카탈로그 그대로 적용한다.
 *
 * [PageSizePreset.CUSTOM] 은 값 공간에 대응점이 없어 항등 반환한다(현재 size 보존). 호출부가
 * CUSTOM 을 잘못 전달해도 값이 무변동으로 흡수되는 방어선이다 — **이 early-return 은 제거
 * 불가다**: [PageSizePreset.CUSTOM] 의 `widthEMU`/`heightEMU` 는 0 더미값이라, 분기를 지우면
 * `PageSize(0, 0)` 로 [PageSettings.withPageSize] 를 호출하면서 [PageSettings] init 이
 * I-P2(여백 합 < 치수, strict less)를 위반해 즉시 throw 한다(clamp 를 거쳐도 4면이 0 이 되어
 * `0 < 0` 이 거짓이므로 마찬가지다).
 *
 * [PageSettings.withPageSize] 가 새 치수 확정 → `margins` clamp → 단일 생성을 한 번에
 * 수행하므로, 중간에 I-P2 위반 상태의 [PageSettings] 를 만들지 않는다.
 *
 * `internal` 인 이유는 같은 모듈의 단위 테스트(`LayoutTabMarginClampTest`)가 **본 함수를
 * 직접 호출해** 결과를 단언하기 때문이다. 그 직접 호출 오라클이 보는 범위는 함수 자체까지다
 * — UI **호출부**(용지 드롭다운 항목 클릭 → 본 확장 함수 호출)의 결선은
 * `LayoutTabPresetDropdownTest` 의 **G5a**(clamp)·**G5c**(방향 유지) 가 검출한다(호출부를
 * 인라인 `copy` 로 되돌리는 변이에서 G5a 만 RED 로 실증됐다). 이 가드들은 검출 대상이
 * 다르므로 어느 하나를 중복으로 보고 제거하면 해당 결선 회귀가 무가드로 남는다.
 */
internal fun PageSettings.applyPagePreset(preset: PageSizePreset): PageSettings {
    if (preset == PageSizePreset.CUSTOM) return this
    val catalog = PageSize(
        widthEmu = preset.widthEMU.toLong(),
        heightEmu = preset.heightEMU.toLong()
    )
    return withPageSize(if (pageSize.isWide) catalog.transposed() else catalog)
}

/**
 * 용지 드롭다운 항목의 치수 부제 — `"210 x 297 mm"` 형태. 카탈로그 치수
 * ([PageSizePreset.widthMM]/[PageSizePreset.heightMM])의 원천은 하나이며, 필드 값 전용
 * [formatMm](소수 1자리)과는 반올림 정수 표기라는 용도가 다르다. [PageSizePreset.CUSTOM]
 * 은 호출부(드롭다운 항목)가 부제 자체를 그리지 않으므로 여기서 별도 분기하지 않는다.
 */
internal fun PageSizePreset.dimensionLabel(): String =
    "${widthMM.roundToInt()} x ${heightMM.roundToInt()} mm"

/**
 * [PageSettings] 에 [MarginPreset] 적용 — 새 [PageMargins] 로 copy.
 *
 * [MarginPreset.CUSTOM] 은 값 공간에 대응점이 없어 항등 반환한다(현재 margins 보존, UI 가
 * 직접 입력 받음). [LayoutTab] 의 여백 드롭다운 콜백은 CUSTOM 선택을 명시 상태 갱신으로만
 * 처리하고 본 함수를 호출하지 않으므로, 정상 경로에서 이 분기는 도달하지 않는다 — 호출부의
 * 오결선을 값 무변동으로 흡수하는 방어선이다.
 *
 * 프리셋 4면이 현재 `pageSize` 대비 I-P2 를 위반할 수 있으므로(예: 비프리셋 협소
 * 용지에 NORMAL 프리셋 적용), 조립한 4면을 [PageMargins.clampedTo] 로 현재 치수 대비
 * coerce 한 뒤 단일 `copy` 로 반영한다.
 *
 * `internal` 의 이유와 가드 분담은 [applyPagePreset] 와 동형이다 — 함수 내부의 clamp 경유는
 * `LayoutTabMarginClampTest` 의 직접 호출이, UI **호출부**(여백 드롭다운 항목 클릭 → 본
 * 확장 함수 호출)의 결선은 `LayoutTabPresetDropdownTest` 의 **G5b** 가 검출한다.
 */
internal fun PageSettings.applyMarginPreset(preset: MarginPreset): PageSettings {
    if (preset == MarginPreset.CUSTOM) return this
    return copy(margins = preset.toPageMargins().clampedTo(pageSize))
}

/**
 * UI 발행 정규화 — 여백을 현재 치수 대비 본문 `min(20mm, 치수)` 하한으로 접는다(치수가
 * 20mm 미만인 축은 여백이 0 으로 수렴한다). [LayoutTab] 의 모든 [PageSettings] 발행이
 * 이 함수를 지난다(editor Spec §26.4) — 도메인 [PageMargins.clampedTo] 는 그 값을 모르는
 * 파라미터일 뿐이며, 20mm 라는 제품 수치의 소유자는 이 파일이다.
 */
internal fun PageSettings.withContentFloor(): PageSettings =
    copy(margins = margins.clampedTo(pageSize, minContentEmu = MIN_CONTENT_EXTENT_EMU))

/** [MarginPreset] 4면을 [PageMargins] 로 조립 — [applyMarginPreset] 과 예고 술어가 공유한다. */
private fun MarginPreset.toPageMargins(): PageMargins = PageMargins(
    left = leftEMU.toLong(),
    top = topEMU.toLong(),
    right = rightEMU.toLong(),
    bottom = bottomEMU.toLong()
)

/**
 * 용지 프리셋 [preset] 을 지금 적용하면 발행될 여백 — 실제로 현재 여백과 달라질 때만
 * 값을 반환한다. [applyPagePreset]·[withContentFloor] 의 합성이며 새 산식을
 * 도입하지 않는다 — 드롭다운 항목 클릭이 발행하는 값과 정확히 같은 호출이다(editor Spec §26.8).
 *
 * [PageSizePreset.CUSTOM] 은 값 공간에 대응점이 없어 항상 `null`이다.
 */
internal fun PageSettings.pagePresetMarginPreview(preset: PageSizePreset): PageMargins? =
    if (preset == PageSizePreset.CUSTOM) null
    else applyPagePreset(preset).withContentFloor().margins.takeIf { it != margins }

/**
 * 여백 프리셋 [preset] 을 지금 적용하면 발행될 여백 — 카탈로그 4면과 실제로 달라질 때만
 * 값을 반환한다. [applyMarginPreset]·[withContentFloor] 의 합성이며 새 산식을
 * 도입하지 않는다.
 *
 * [MarginPreset.CUSTOM] 은 값 공간에 대응점이 없어 항상 `null`이다.
 */
internal fun PageSettings.marginPresetPreview(preset: MarginPreset): PageMargins? =
    if (preset == MarginPreset.CUSTOM) null
    else applyMarginPreset(preset).withContentFloor().margins.takeIf { it != preset.toPageMargins() }

/**
 * [before] → [after] 로 접힐 때의 사전 고지 문면 — 접힌 축만 말한다(상하 → 좌우 순).
 * 어느 축도 바뀌지 않으면 `null`.
 *
 * 접힌 축의 두 면은 [PageMargins.clampedTo] 가 같은 cap 으로 접으므로 한 면(`top`/`left`)만
 * 읽는다 — 그 대칭이 깨지면 이 문면은 유효하지 않다.
 */
internal fun presetClampNotice(before: PageMargins, after: PageMargins): String? {
    val verticalChanged = before.top != after.top || before.bottom != after.bottom
    val horizontalChanged = before.left != after.left || before.right != after.right
    if (!verticalChanged && !horizontalChanged) return null

    val verticalMm = formatMm(emuToMm(after.top))
    val horizontalMm = formatMm(emuToMm(after.left))
    return when {
        verticalChanged && horizontalChanged && verticalMm == horizontalMm ->
            "이 용지에선 상하·좌우 ${verticalMm}mm"
        verticalChanged && horizontalChanged ->
            "이 용지에선 상하 $verticalMm·좌우 ${horizontalMm}mm"
        verticalChanged -> "이 용지에선 상하 ${verticalMm}mm"
        else -> "이 용지에선 좌우 ${horizontalMm}mm"
    }
}

// ===== 하위 Composable =====

/**
 * 용지 크기 드롭다운 — 앵커는 focus 를 쥐지 않는다(editor Spec §18.9).
 *
 * @param onOpening 메뉴가 **열리는** 갈래에서만, `expanded` 기록 직전에 호출한다 — 닫힘 경로
 *   (밖 tap · 항목 선택 · 시스템 Back)에서는 호출하지 않는다. 호출자는 이 탭의 mm 필드가 focus
 *   를 쥔 동안에만 focus 를 해제하는 람다를 넘긴다(편집 중 값 확정 — editor Spec §18.9).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageSizeDropdown(
    currentPreset: PageSizePreset,
    currentPageSettings: PageSettings,
    onPresetSelected: (PageSizePreset) -> Unit,
    onOpening: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        // 열림 갈래에서만 호출한다 — 시스템 Back 닫힘이 이 같은 람다를 false 로 지나므로
        // (Material 3 골격이 BackHandler(expanded) { onExpandedChange(false) } 를 등록한다) 게이트가
        // 없으면 닫는 행위가 focus 를 해제하는 계약 밖 부수효과가 된다.
        onExpandedChange = { if (it) onOpening(); expanded = it },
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
                // 앵커는 focus 를 쥐지 않는다(editor Spec §18.9 — 편집 표면의 IME 중립).
                // 앵커가 focus 를 얻으면 문서 IME 필드가 focus 를 잃어 소프트 키보드가
                // 내려가고, 그 하강 에지가 IME 세션을 종료시킨다(editor Spec §18.8). 이 탭의
                // mm 필드가 focus 를 쥔 동안 앵커가 열리면 그 focus 를 먼저 해제해 편집 중
                // 값을 확정한다(editor Spec §18.9 · §26.4).
                .focusProperties { canFocus = false }
                .fillMaxWidth()
                .testTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            // 용지 열거는 [PageSizePreset.entries] 6종을 전부 노출한다 — CUSTOM 도 폭·높이
            // mm 필드([PageSizeInputFields])로 값을 입력받으므로 여백 드롭다운
            // ([MarginPresetDropdown])과 값 채널의 형태가 같아졌다. 남는 비대칭은 명시 의도
            // 채널의 수명뿐이다 — 여백은 sticky(EditorScreen 상주), 용지는 one-shot
            // (ToolbarPanel 상주) 이며 그 근거는 [LayoutTab] 클래스 KDoc "# 용지 프리셋 명시
            // 상태" 절에 있다. 두 드롭다운 모두 상태 갱신은 모든 선택에서, 값 dispatch 는
            // 비-CUSTOM 에서만 발생한다.
            PageSizePreset.entries.forEach { preset ->
                // 항목 3번째 줄(고지) — 이 프리셋을 지금 고르면 여백이 예고와 달라질 때만
                // 표출한다. 예고값은 실 클릭이 dispatch 하는 값과 같은 합성이다
                // (editor Spec §26.8) — 별도 산식이 아니다.
                val notice = currentPageSettings.pagePresetMarginPreview(preset)?.let { after ->
                    presetClampNotice(currentPageSettings.margins, after)
                }
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = preset.displayName,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (preset != PageSizePreset.CUSTOM) {
                                Text(
                                    text = preset.dimensionLabel(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (notice != null) {
                                Text(
                                    text = notice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag(
                                        LayoutTabTestTags.PAGE_SIZE_ITEM_NOTICE_PREFIX + preset.name
                                    )
                                )
                            }
                        }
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

/**
 * 여백 프리셋 드롭다운 — 앵커는 focus 를 쥐지 않는다(editor Spec §18.9).
 *
 * @param onOpening 메뉴가 **열리는** 갈래에서만, `expanded` 기록 직전에 호출한다 — 닫힘 경로
 *   (밖 tap · 항목 선택 · 시스템 Back)에서는 호출하지 않는다. [PageSizeDropdown] 과 같은 규약.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarginPresetDropdown(
    currentPreset: MarginPreset,
    currentPageSettings: PageSettings,
    onPresetSelected: (MarginPreset) -> Unit,
    onOpening: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        // 열림 갈래에서만 호출한다 — 시스템 Back 닫힘이 이 같은 람다를 false 로 지나므로
        // (Material 3 골격이 BackHandler(expanded) { onExpandedChange(false) } 를 등록한다) 게이트가
        // 없으면 닫는 행위가 focus 를 해제하는 계약 밖 부수효과가 된다.
        onExpandedChange = { if (it) onOpening(); expanded = it },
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
                // 앵커는 focus 를 쥐지 않는다(editor Spec §18.9 — 편집 표면의 IME 중립).
                // 앵커가 focus 를 얻으면 문서 IME 필드가 focus 를 잃어 소프트 키보드가
                // 내려가고, 그 하강 에지가 IME 세션을 종료시킨다(editor Spec §18.8). 이 탭의
                // mm 필드가 focus 를 쥔 동안 앵커가 열리면 그 focus 를 먼저 해제해 편집 중
                // 값을 확정한다(editor Spec §18.9 · §26.4).
                .focusProperties { canFocus = false }
                .fillMaxWidth()
                .testTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            MarginPreset.entries.forEach { preset ->
                // 항목 3번째 줄(고지) — 이 프리셋을 지금 고르면 실제 적용값이 카탈로그
                // 라벨(descriptionMM)과 달라질 때만 표출한다(예: 협소 용지에서 로드된
                // 문서). 예고값은 실 클릭이 dispatch 하는 값과 같은 합성이다(editor Spec §26.8).
                val notice = currentPageSettings.marginPresetPreview(preset)?.let { after ->
                    presetClampNotice(preset.toPageMargins(), after)
                }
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
                            if (notice != null) {
                                Text(
                                    text = notice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag(
                                        LayoutTabTestTags.MARGIN_PRESET_ITEM_NOTICE_PREFIX + preset.name
                                    )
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
 * 매 recomposition 마다 무조건 상위 값으로 되쓰면(무조건 `SideEffect`) 상위가 아직 바뀌지 않은
 * 재구성만으로도 스냅샷이 stale 상위로 되돌아가 같은 결함이 재발한다 —
 * 그래서 `lastUpstream` 과 대조해 상위가 **실제로 바뀐 순간에만** 재동기화한다("상류 변화
 * keying"). 외부 유입(상류 clamp 보정·Undo 등)은 이 재동기화로 스냅샷에 반영된다.
 *
 * # 재표시 불변식 — 필드는 언제나 commit 확정값을 표시한다
 *
 * 4면 각각의 `onCommit` 은 clamp 를 거친 확정 EMU 값을 산출한 직후, 해당 면의 텍스트 state
 * (`topState`/`bottomState`/`leftState`/`rightState`)를 그 확정값의 `formatMm` 표시 문자열로 되쓴다.
 * 파싱 불가(빈 칸 등)로 값이 fallback(원값 무변동)에 머물든, 상한 초과 입력이 clamp 로
 * 포화되든, commit 후 필드는 항상 실제 커밋된 값을 보여준다 — 입력 도중의 임시 텍스트가
 * commit 이후까지 살아남는 경우는 없다.
 *
 * @param onMarginsChanged 4면 mm 커밋 값을 EMU 로 상향하는 콜백. 전달값은 이미 편집 면
 *   clamp([clampSingleMarginEmu], ⓐ)를 거친 값이며, 호출부(copy 직전)의
 *   [PageMargins.clampedTo] 는 I-P2 잔여 그물이다(본문 20mm 하한 보장은 발행 정규화
 *   `LayoutTab.withContentFloor` 가 진다) — 본 콜백은 두 단계 사이의 중간 계약이다.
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

    val topState = remember(margins.top) {
        TextFieldState(formatMm(emuToMm(margins.top)))
    }
    val bottomState = remember(margins.bottom) {
        TextFieldState(formatMm(emuToMm(margins.bottom)))
    }
    val leftState = remember(margins.left) {
        TextFieldState(formatMm(emuToMm(margins.left)))
    }
    val rightState = remember(margins.right) {
        TextFieldState(formatMm(emuToMm(margins.right)))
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
            MmTextField(
                label = "상단",
                state = topState,
                onCommit = {
                    val topText = topState.text.toString()
                    // ⓐ 편집 면(상단)만 clamp — 반대 면(하단)은 건드리지 않는다(min-intervention).
                    val base = committedMargins.value
                    // 무편집 gate — 용지 mm 필드와 동형. mount 시 무조건 1회
                    // 보고되는 focus 이벤트가 여백 4면에서 조용한 축소를 발행하지 않게 한다.
                    if (topText == formatMm(emuToMm(base.top))) return@MmTextField
                    val emu = clampSingleMarginEmu(
                        valueEmu = resolveCommittedEmu(parseMmToEmu(topText, base.top), base.top),
                        oppositeEmu = base.bottom,
                        pageDimensionEmu = pageSize.heightEmu
                    )
                    committedMargins.value = base.copy(top = emu)
                    topState.setTextAndPlaceCursorAtEnd(formatMm(emuToMm(emu)))
                    onMarginsChanged(base.left, emu, base.right, base.bottom)
                },
                onFocusClaimChanged = onFocusClaimChanged,
                modifier = Modifier.weight(1f)
            )
            MmTextField(
                label = "하단",
                state = bottomState,
                onCommit = {
                    val bottomText = bottomState.text.toString()
                    val base = committedMargins.value
                    if (bottomText == formatMm(emuToMm(base.bottom))) return@MmTextField
                    val emu = clampSingleMarginEmu(
                        valueEmu = resolveCommittedEmu(parseMmToEmu(bottomText, base.bottom), base.bottom),
                        oppositeEmu = base.top,
                        pageDimensionEmu = pageSize.heightEmu
                    )
                    committedMargins.value = base.copy(bottom = emu)
                    bottomState.setTextAndPlaceCursorAtEnd(formatMm(emuToMm(emu)))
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
            MmTextField(
                label = "좌측",
                state = leftState,
                onCommit = {
                    val leftText = leftState.text.toString()
                    val base = committedMargins.value
                    if (leftText == formatMm(emuToMm(base.left))) return@MmTextField
                    val emu = clampSingleMarginEmu(
                        valueEmu = resolveCommittedEmu(parseMmToEmu(leftText, base.left), base.left),
                        oppositeEmu = base.right,
                        pageDimensionEmu = pageSize.widthEmu
                    )
                    committedMargins.value = base.copy(left = emu)
                    leftState.setTextAndPlaceCursorAtEnd(formatMm(emuToMm(emu)))
                    onMarginsChanged(emu, base.top, base.right, base.bottom)
                },
                onFocusClaimChanged = onFocusClaimChanged,
                modifier = Modifier.weight(1f)
            )
            MmTextField(
                label = "우측",
                state = rightState,
                onCommit = {
                    val rightText = rightState.text.toString()
                    val base = committedMargins.value
                    if (rightText == formatMm(emuToMm(base.right))) return@MmTextField
                    val emu = clampSingleMarginEmu(
                        valueEmu = resolveCommittedEmu(parseMmToEmu(rightText, base.right), base.right),
                        oppositeEmu = base.left,
                        pageDimensionEmu = pageSize.widthEmu
                    )
                    committedMargins.value = base.copy(right = emu)
                    rightState.setTextAndPlaceCursorAtEnd(formatMm(emuToMm(emu)))
                    onMarginsChanged(base.left, base.top, emu, base.bottom)
                },
                onFocusClaimChanged = onFocusClaimChanged,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * 용지 크기 사용자 정의 입력 필드 2종(폭·높이) — [MarginInputFields] 동형.
 *
 * # commit 계산 — [MarginInputFields] 와 같은 로컬 committed snapshot + 상류 변화 keying
 *
 * 두 필드는 독립 발화하며, dispatch 결과가 [currentPageSettings] 로 되돌아오기까지 비동기
 * 왕복(dispatch → ViewModel → StateFlow → recomposition) 창이 있다. `committedPageSize` 는
 * 그 창 안에서도 직전 commit 결과를 다음 commit 의 읽기 원천으로 넘겨준다.
 *
 * # 무편집 gate
 *
 * Compose `onFocusChanged` 는 최초 attach 시 FocusState 를 무조건 1회 보고해 필드 수만큼
 * 무변경 commit 이 발화한다. **여백 4면도 같은 gate 를 둔다**(`MarginInputFields`)
 * — 본문 20mm 보장 정규화가 얹힌 뒤로는 여백 축도 "값이 같아 무해" 가 성립하지 않는다
 * (범위 밖 문서에서 조작 0회로 여백이 접힐 수 있다). 따라서 `onCommit` 은 "표시 텍스트가
 * committed 값의 표시 문자열과 같으면 no-op" 으로 시작한다 — commit 트리거는 여전히 blur
 * 단독이며, 이 gate 는 트리거가 아니라 발행 여부를 정한다.
 *
 * @param onPageSizeChanged 폭·높이 mm 커밋 값을 [PageSize] 로 상향하는 콜백. 전달값은 이미
 *   [clampPageDimensionEmu] 범위 clamp 를 거친 값이다 — [LayoutTab] 의
 *   [PageSettings.withPageSize] 단일 관문이 여백 clamp 까지 완성한다.
 * @param onFocusClaimChanged 폭·높이 필드 공유 — 어느 필드든 focus 획득/상실(또는
 *   dispose)마다 발화하는 편집형 양보(claim) 신호. [LayoutTab] 로 그대로 상향한다.
 */
@Composable
private fun PageSizeInputFields(
    currentPageSettings: PageSettings,
    onPageSizeChanged: (PageSize) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit
) {
    val pageSize = currentPageSettings.pageSize

    val widthState = remember(pageSize.widthEmu) {
        TextFieldState(formatMm(emuToMm(pageSize.widthEmu)))
    }
    val heightState = remember(pageSize.heightEmu) {
        TextFieldState(formatMm(emuToMm(pageSize.heightEmu)))
    }

    val committedPageSize = remember { mutableStateOf(pageSize) }
    var lastUpstream by remember { mutableStateOf(pageSize) }
    SideEffect {
        if (pageSize != lastUpstream) {
            lastUpstream = pageSize
            committedPageSize.value = pageSize
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MmTextField(
            label = "폭",
            state = widthState,
            onCommit = {
                val widthText = widthState.text.toString()
                val base = committedPageSize.value
                if (widthText == formatMm(emuToMm(base.widthEmu))) return@MmTextField
                val emu = clampPageDimensionEmu(
                    resolveCommittedEmu(parseMmToEmu(widthText, base.widthEmu), base.widthEmu)
                )
                val next = base.copy(widthEmu = emu)
                committedPageSize.value = next
                widthState.setTextAndPlaceCursorAtEnd(formatMm(emuToMm(emu)))
                onPageSizeChanged(next)
            },
            onFocusClaimChanged = onFocusClaimChanged,
            modifier = Modifier.weight(1f)
        )
        MmTextField(
            label = "높이",
            state = heightState,
            onCommit = {
                val heightText = heightState.text.toString()
                val base = committedPageSize.value
                if (heightText == formatMm(emuToMm(base.heightEmu))) return@MmTextField
                val emu = clampPageDimensionEmu(
                    resolveCommittedEmu(parseMmToEmu(heightText, base.heightEmu), base.heightEmu)
                )
                val next = base.copy(heightEmu = emu)
                committedPageSize.value = next
                heightState.setTextAndPlaceCursorAtEnd(formatMm(emuToMm(emu)))
                onPageSizeChanged(next)
            },
            onFocusClaimChanged = onFocusClaimChanged,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * mm 입력 필드 — 여백 4면·용지 폭·높이 2필드 공용. commit 트리거는 blur 단독(SSoT). 편집형
 * 양보(claim) 신호의 생산자.
 *
 * focus 획득/상실마다 [onFocusClaimChanged] 를 발화해(획득=true/상실=false, 실제 전이에서만
 * — 중복 발화 방지) IME 기본 focus 소유자의 조건부 재획득을 억제·해제한다. 발화 관용구는
 * [com.starpiece.docunote.presentation.compose.util.editableFocusClaim] 1곳이며(claim
 * 토글 + dispose 시 stale claim 해제 — 필드가 컴포지션에서 이탈해도 release 를 보증), 이
 * 필드 단독이 쓴다.
 *
 * Enter(HW)·소프트 "완료"(`ImeAction.Done`)·같은 탭의 용지·여백 드롭다운 열기는
 * [LocalFocusManager] 의 `clearFocus()` 로 **편집 종료 신호만** 발화한다 — commit 트리거는
 * `onFocusChanged` 의 blur 단독이며(단일 진실 공급원), Enter/Done/앵커 열기는 그 blur 를
 * 유발할 뿐 commit 을 직접 호출하지 않는다. 키보드 가시 거동은 `hide()` 를 병기하지 않고
 * IME 기본 소유자 회수(claim 해제 → 문서 편집용 IME 세션 전환)에 위임한다. **이 형태는 mm
 * 필드의 blur 단독 commit 이라는 단일 진실 공급원에 종속된 결선이므로, 완료 액션에서
 * commit 을 직접 호출하는 결선은 이 필드의 선례가 아니다.**
 *
 * 하드웨어 Enter 는 창을 터치 모드에서 끌어내므로 `clearFocus()` 뒤 Android 가 새 focus 를
 * 배정한다. 편집 진입 호스트의 진입 리다이렉트가 그 배정을 IME 기본 소유자로 보내므로(앱 바
 * 버튼이 아니라) 같은 키의 KeyUp 은 편집 화면 안에 머문다 — 이 완료 결선은 그 리다이렉트를
 * 전제로 `clearFocus()` 만 부른다.
 *
 * 단위는 섹션 라벨이 표기한다(`"용지 크기 (mm)"`·`"여백 (mm)"`) — 필드 자체는 단위를
 * 갖지 않는다.
 *
 * # 상태 기반 필드
 *
 * 필드 텍스트는 부모가 면마다 가진 [TextFieldState] 다(업스트림 값이 바뀌면 부모가 상태를 새로
 * 만든다 — 확정 기준값이 같은 재구성에서 갱신되므로 무편집 gate 가 두 값을 늘 같은 세대로 본다).
 * 붙여넣기(하드웨어 Ctrl+V · 텍스트 메뉴) · IME 명령 · 하드웨어 키 · 필드 되돌리기가 모두 이 한
 * 상태를 편집하고 IME 연결이 그 상태를 직접 읽고 쓰므로, 붙여넣기 직후 다음 재구성 전에 도착한
 * IME 편집 명령이 붙여넣기 전 텍스트를 다시 올리는 경로가 없다. 외형은 공용 상태 기반 외곽선
 * 필드([OutlinedStateTextField])가 그린다. 확정 뒤 재표시는 부모의 프로그램 쓰기
 * (`setTextAndPlaceCursorAtEnd`)라 입력 필터를 거치지 않는다.
 *
 * # 입력은 정수 mm, 표시는 저장값 실값
 *
 * 입력 필터([MmInputTransformation] — [MM_INTEGER_INPUT])는 정수 문자열(빈 문자열 포함)만
 * 통과시킨다 — 제한은 사용자 입력 채널에만 걸리고, 표시 경로([formatMm])와 파서([parseMmToEmu])는
 * 손대지 않는다. 비정수 저장값(범위 밖 로드 문서의 실치수 · NARROW 12.7mm 같은 비정수 프리셋값
 * · 본문 하한 접힘값)은 그대로 소수 1자리로 보이고, 무편집 blur 는 commit 의 무편집 gate 가
 * parse 전에 거르므로 소수 표시값이 반올림·재commit 되는 일이 없다(X-6(D)).
 *
 * **소수 표시값을 편집하기 시작할 때의 거동** — 필드가 소수 표시값(`"12.7"`)을 보이는 동안의
 * 편집 결과에 소수점이 남아 있으면([MM_FRACTIONAL_INPUT]) 소수점 앞 정수부만 남긴다(편집 전
 * 텍스트는 [TextFieldBuffer.originalText] 로 읽는다). "편집" 은 텍스트가 바뀐 조작이다 — tap ·
 * 화살표 키 · 길게 누르기 · 전체 선택으로 커서나 선택만 옮기는 조작과, 같은 문자열로 바꾸는 조작은
 * 편집이 아니어서 소수 표시값이 그대로 남는다:
 * 꼬리 한 자 삭제(`"12."`)도, 덧붙임(`"12.75"`)도 첫 편집에서 `"12"` 가 되어 이후는 정수
 * 입력으로 이어진다(덧붙인 자리는 소수부와 함께 버려진다 — 편집 결과가 눈에 바로 보이므로
 * 이어서 정수를 입력하면 된다). 이 절사 규칙은 **소수 표시값에서 벗어나는 첫 편집에만**
 * 적용된다 — 정수 표시값(`"40"`)에 소수점을 넣는 편집(`"4.0"`·`"40."`)은 절사가 아니라
 * 거부돼 필드가 그대로다(절사였다면 `"4.0"` 이 `"4"` 로 값을 바꾼다). 소수점 자체를 지우는
 * 편집(`"12.7"` → `"127"`)은 정수 문자열이라 그대로 통과해 127mm 로 읽힌다 — 어느 정수
 * 필드에서나 같은 문자열 편집의 자연 귀결이며, commit 의 범위 clamp 와 확정값 재표시가
 * 결과를 즉시 드러낸다. 붙여넣기도 같은 필터를 지난다 — 숫자가 아닌 문자열은 통째로 거부되고,
 * 소수 표시값을 보이는 동안 붙인 소수 문자열은 위 첫 편집 절사를 따른다(`"12.7"` 에 `"3.5"` 를
 * 덮어 붙이면 `"3"`). 소프트 키보드 힌트는 [KeyboardType.Number] 로 정수 입력을 알린다.
 *
 * @param label 떠오르는 라벨(면 이름).
 * @param state 부모가 면마다 가진 필드 텍스트 상태 — 확정은 부모의 [onCommit] 이 이 상태의 텍스트를 읽는다.
 * @param onCommit blur 확정 처리.
 * @param onFocusClaimChanged 편집형 양보(claim) 신호.
 */
@Composable
private fun MmTextField(
    label: String,
    state: TextFieldState,
    onCommit: () -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    OutlinedStateTextField(
        state = state,
        label = label,
        modifier = modifier.editableFocusClaim(onFocusClaimChanged, onLoseFocus = onCommit),
        inputTransformation = MmInputTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        onKeyboardAction = KeyboardActionHandler { focusManager.clearFocus() },
    )
}

/**
 * [MmTextField] 입력 필터 — 텍스트가 바뀐 사용자 편집(입력 · 붙여넣기 · IME)의 결과를 판정한다.
 *
 * 상태 기반 필드는 텍스트가 그대로여도 선택이 바뀐 사용자 조작(tap 커서 배치 · 화살표 키 · 전체 선택
 * · focus 상실의 선택 접기)과 결과 텍스트가 같은 편집(같은 문자열로 전체 바꾸기)에도 이 변환을
 * 부른다. 그 조작에서 판정하면 소수 표시값(`"12.7"`)이 아래 2번에 걸려 커서만 옮겨도 정수로
 * 절사되므로, 판정은 텍스트가 바뀐 편집에만 한다.
 *
 * 0. 결과 텍스트가 편집 전 텍스트와 같으면 아무것도 하지 않는다 — 선택 변화는 그대로 반영된다
 * 1. 결과가 정수 문자열(빈 문자열 포함, [MM_INTEGER_INPUT])이면 그대로 둔다
 * 2. 편집 전 텍스트가 소수 표시값이고 결과가 소수점 하나를 품은 숫자열([MM_FRACTIONAL_INPUT])
 *    이면 소수점 앞 정수부만 남긴다 — 소수 표시값에서 벗어나는 첫 편집의 절사
 * 3. 그 밖(정수 표시에 소수점 삽입 · 비수치)은 편집 전체를 거부한다 — 필드 상태 무변경
 */
private object MmInputTransformation : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        val edited = toString()
        if (edited == originalText.toString()) return
        when {
            MM_INTEGER_INPUT.matches(edited) -> Unit
            originalText.contains('.') && MM_FRACTIONAL_INPUT.matches(edited) ->
                replace(0, length, edited.substringBefore('.'))
            else -> revertAllChanges()
        }
    }
}

/** [MmTextField] 입력 필터 — 정수 문자열(빈 문자열 포함)만 통과한다(ASCII 숫자). */
private val MM_INTEGER_INPUT = Regex("^[0-9]*$")

/**
 * [MmTextField] 가 소수 표시값에서 벗어나는 첫 편집을 식별하는 형태 — 소수점 하나를 품은
 * 숫자열. 텍스트가 바뀐 편집의 결과가 이 형태이면 소수점 앞 정수부로 절사된다(필드가 소수
 * 표시값을 보이는 동안에만 적용). 소수 표시값 자체(`"12.7"`)도 이 형태지만, 텍스트가 그대로인
 * 조작은 판정하지 않으므로 절사되지 않는다.
 */
private val MM_FRACTIONAL_INPUT = Regex("^[0-9]*\\.[0-9]*$")

// ===== 유틸리티 — EMU ↔ mm 변환 + clamp (PageSettings.copy 방어) =====

/**
 * [CoordinateSystem.EMU_PER_MM] 위임 — Long 산술 편의 폭 승격. 사설 재정의 아님 (SSoT 준수).
 */
private val EMU_PER_MM_LONG: Long = CoordinateSystem.EMU_PER_MM.toLong()
private const val MIN_MARGIN_EMU: Long = 0L

/**
 * mm 필드 입력 상한 (100mm). [EMU_PER_MM_LONG] 이 컴파일 타임 상수가 아니게 되어
 * 본 선언도 `const` 를 유지할 수 없다 — 초기화식이 비-const 표현이면 `const val` 요건이 깨진다.
 */
private val MAX_MARGIN_EMU: Long = 100L * EMU_PER_MM_LONG  // 100mm

/**
 * 용지 폭·높이 mm 필드 입력 하한 — 제품 실용 범위 100mm(editor Spec §26.4). 가장 넓은 기본
 * 여백 프리셋을 사방에 적용해도 본문 하한([MIN_CONTENT_EXTENT_EMU])이 접힘 없이 남는 최소
 * 치수다 — 이 성질은 `LayoutTabMarginClampTest` 의 부등식 가드가 `MarginPreset` 카탈로그
 * 전수로 봉인한다(카탈로그 수치를 여기 적지 않는다). 기술 봉투([CoordinateSystem.EMU_PER_PT]
 * 이상)도 같은 파일이 봉인한다.
 */
internal val MIN_PAGE_DIMENSION_EMU: Long = 100L * EMU_PER_MM_LONG // 3,600,000

/**
 * 용지 폭·높이 mm 필드 입력 상한 — 제품 실용 범위 1,500mm. 사용자가 지정한 라운드 넘버이며,
 * ISO 216 기준으로 B0 긴 변(1,414mm)을 품고 2A0(1,682mm)은 품지 않는 위치다. 기술 봉투
 * ([CoordinateValidator.MAX_EMU_COORDINATE] 이하)임은 `LayoutTabMarginClampTest` 가 봉인
 * 단언으로 고정한다.
 */
internal val MAX_PAGE_DIMENSION_EMU: Long = 1_500L * EMU_PER_MM_LONG // 54,000,000

/**
 * 여백 접기의 본문 하한 — 가로·세로 각각 20mm(editor Spec §26.4). [PageMargins.clampedTo]
 * 의 minContentEmu 로 주입되는 유일한 제품 수치이며, 이 값의 소유자는 이 파일 하나다.
 */
internal val MIN_CONTENT_EXTENT_EMU: Long = 20L * EMU_PER_MM_LONG // 720,000

private fun emuToMm(emu: Long): Float = emu.toFloat() / EMU_PER_MM_LONG.toFloat()

private fun mmToEmu(mm: Float): Long = (mm * EMU_PER_MM_LONG.toFloat()).toLong()

/**
 * mm 값을 필드 표시 문자열로 포맷한다 — 소수점 표기는 [Locale.ROOT] 로 고정한다.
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

/**
 * mm 표시 텍스트를 EMU 로 파싱하는 순수 파서 — 범위 clamp 를 갖지 않는다.
 *
 * 파싱 불가·음수는 [fallbackEmu] 로 흡수한다. 범위 제한은 호출부가 각자의 하류에서
 * 담당한다 — 여백 축은 [clampSingleMarginEmu] 가, 용지 축은 [clampPageDimensionEmu] 가 진다.
 * `internal` 가시성은 [resolveCommittedEmu]·[clampSingleMarginEmu] 와 같은 이유(모듈
 * 단위 테스트의 직접 호출 오라클)다.
 */
internal fun parseMmToEmu(text: String, fallbackEmu: Long): Long {
    val mm = text.toFloatOrNull() ?: return fallbackEmu
    if (mm < 0f) return fallbackEmu
    return mmToEmu(mm)
}

/**
 * 용지 폭·높이 mm 커밋 값을 [MIN_PAGE_DIMENSION_EMU]·[MAX_PAGE_DIMENSION_EMU] 범위로
 * clamp 한다 — UI 입력 상한이며, 로드 경로(손편집 `.dnote`)는 강제하지 않는다.
 */
internal fun clampPageDimensionEmu(valueEmu: Long): Long =
    valueEmu.coerceIn(MIN_PAGE_DIMENSION_EMU, MAX_PAGE_DIMENSION_EMU)

/**
 * mm ↔ EMU 표시 포맷 왕복에서 생기는 ±1 EMU 드리프트를 흡수 — 절사 경계값(예: cap 적용 후
 * `2,663,999 EMU`)이 `formatMm` → 재파싱을 거치면 반올림으로 1 EMU 달라질 수 있다(예:
 * `73.99997mm` → `"74.0"` → `2,664,000`). 그 드리프트가 "값이 실제로 달라졌다" 로 오판되면
 * 무조작 focus 이탈만으로도 허위 dispatch 가 발생한다.
 *
 * 입력은 정수 mm 뿐이라 최소 유효 편집은 `1mm = 36,000 EMU` 이고, `±1 EMU` tolerance 는 그
 * 1/36,000 — 실 편집을 삼킬 수 없다.
 *
 * @param parsedEmu 표시 텍스트를 재파싱해 얻은 EMU 값
 * @param currentEmu commit 직전 기준값 (드리프트 판정의 원점)
 * @return `|parsedEmu - currentEmu| <= 1` 이면 [currentEmu](항등 보존), 아니면 [parsedEmu]
 */
internal fun resolveCommittedEmu(parsedEmu: Long, currentEmu: Long): Long =
    if (abs(parsedEmu - currentEmu) <= 1L) currentEmu else parsedEmu

/**
 * (i) 단일 면 편집용 보조 clamp — 본문 하한([MIN_CONTENT_EXTENT_EMU], 20mm)을 편집 면의
 * 상한으로 환산한다.
 *
 * 반환 = `valueEmu.coerceIn(0, min(MAX_MARGIN_EMU, pageDimensionEmu - oppositeEmu -
 * MIN_CONTENT_EXTENT_EMU))`. 치수가 본문 하한에 못 미치거나(로드 문서에서만 도달) 반대
 * 면이 이미 상한 후보를 음수로 만드는 계약 밖 입력에서는 `coerceAtLeast(MIN_MARGIN_EMU)`
 * 로 total 화해 0 으로 수렴한다 — 방어층 자신이 `coerceIn(empty range)` 로 크래시하는
 * 경로를 남기지 않는다.
 *
 * 이 clamp 의 목적은 "편집한 면만 조정된다" 는 UX 상의 놀람 최소화(min-intervention)다 —
 * 본문 20mm 하한 보장의 최종 책임자는 발행 정규화(`LayoutTab.withContentFloor`)를 경유하는
 * [PageMargins.clampedTo] 이고, 본 함수는 그 상류(mm commit 지점)에만 얹힌 편집 면 전용
 * 보조선이다.
 *
 * @param valueEmu 편집 중인 면의 커밋 후보값 (EMU)
 * @param oppositeEmu 같은 축 반대 면의 현재값 (EMU)
 * @param pageDimensionEmu 같은 축의 실효 치수 (EMU — 폭이면 [PageSize.widthEmu],
 *   높이면 [PageSize.heightEmu])
 */
internal fun clampSingleMarginEmu(valueEmu: Long, oppositeEmu: Long, pageDimensionEmu: Long): Long {
    val upperBound = minOf(MAX_MARGIN_EMU, pageDimensionEmu - oppositeEmu - MIN_CONTENT_EXTENT_EMU)
        .coerceAtLeast(MIN_MARGIN_EMU)
    return valueEmu.coerceIn(MIN_MARGIN_EMU, upperBound)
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
     * CUSTOM 포함 6종 전건 존재(양성 컨트롤) 단언에 쓰인다.
     */
    const val PAGE_SIZE_ITEM_PREFIX: String = "layout_tab_page_size_item_"

    /**
     * 여백 프리셋 드롭다운 메뉴 항목 접두 — 실 태그는
     * `"$MARGIN_PRESET_ITEM_PREFIX${preset.name}"` (예: `"layout_tab_margin_preset_item_CUSTOM"`).
     * CUSTOM 항목 클릭 단언에 쓰인다.
     */
    const val MARGIN_PRESET_ITEM_PREFIX: String = "layout_tab_margin_preset_item_"

    /**
     * 용지 크기 드롭다운 항목의 적용값 사전 고지 줄 접두 — 실 태그는
     * `"$PAGE_SIZE_ITEM_NOTICE_PREFIX${preset.name}"`. 이 프리셋을 지금 고르면 여백이
     * 예고와 달라질 때만 렌더되므로(조건부), 부재 단언에도 쓰인다. 고지 문면이 프리셋
     * 간 동일할 수 있어(예: 두 프리셋 모두 "상하·좌우 30mm") 텍스트 단독 식별은 불안정하다
     * — 본 태그가 유일 식별 수단이다.
     */
    const val PAGE_SIZE_ITEM_NOTICE_PREFIX: String = "layout_tab_page_size_item_notice_"

    /**
     * 여백 프리셋 드롭다운 항목의 적용값 사전 고지 줄 접두 — 실 태그는
     * `"$MARGIN_PRESET_ITEM_NOTICE_PREFIX${preset.name}"`. [PAGE_SIZE_ITEM_NOTICE_PREFIX]
     * 와 동형이며 식별 근거도 같다.
     */
    const val MARGIN_PRESET_ITEM_NOTICE_PREFIX: String = "layout_tab_margin_preset_item_notice_"

    /**
     * 방향 세그먼트 "세로" — 파생 CUSTOM(비프리셋 치수) 상태에서는 렌더되지 않는다(부재
     * 오라클의 식별 지점).
     */
    const val ORIENTATION_TALL: String = "layout_tab_orientation_tall"

    /**
     * 방향 세그먼트 "가로" — 파생 CUSTOM(비프리셋 치수) 상태에서는 렌더되지 않는다(부재
     * 오라클의 식별 지점).
     */
    const val ORIENTATION_WIDE: String = "layout_tab_orientation_wide"
}
