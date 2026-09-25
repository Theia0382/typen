package com.starpiece.docunote.presentation.compose.toolbar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** 트리거 우하단 배지(surface 원형 백킹) 지름. */
private val TriggerBadgeDiameter = 14.dp

/** 트리거 배지 안의 화살표 아이콘 크기. */
private val TriggerArrowIconSize = 12.dp

/**
 * 색상 선택 표면 공통 표면 — stateless. `SelectedElementContextMenu` 선례의 3요소(상태
 * 비보유 / 표시 SSoT 호출부 / 명령 실행 직접 호출 금지·콜백 위임)를 승계한다. 새 컴포넌트는
 * 콜백만 받으므로 명령 실행 경계는 API 형상으로 구조적으로 보증된다.
 *
 * **인라인 행**: 프리셋 3색 + 트리거, 4×[ToolbarDimens.SwatchTouchSlot](48dp) 슬롯을
 * `Arrangement.SpaceEvenly` 로 배치한다. `selectableGroup` 을 컨테이너가 소유해 TalkBack
 * "N개 중 M번째" 안내를 일관되게 한다.
 *
 * **프리셋 선정**: `presetIndices.map { palette[it] }` — 표면별 고정 인덱스(기본 `[0,1,2]`,
 * HOME 만 `[0,4,8]`)이며 팔레트 집합·개수·순서는 건드리지 않는다.
 *
 * **선택 판정**: `swatch == currentColor` 정확 일치. 프리셋 밖 색이 현재값이면 인라인
 * 스와치는 전건 비선택이고 트리거가 그 색을 그대로 표시한다.
 *
 * **동시 표시 두 표면의 인라인 프리셋은 서로소여야 한다** (계약). 슬롯 노드 태그가
 * `colorButton-{hex}` 로 색에서 파생되므로, 같은 화면에 뜬 두 표면의 선두 3색이 겹치면 동일
 * 태그가 2개가 되어 노드 lookup 이 파손된다. 현행 유일성은 구조가 지탱한다 — 탭 4종은
 * `ToolbarPanel.kt` 의 `when(selectedTabIndex)` 상호배타이고, INSERT 안에서 동시에 뜨는
 * 선 색상·채우기 색상은 `ShapeColors.LINE_PALETTE`/`FILL_PALETTE` 의 선두 3색이 서로소이며,
 * 이미지 테두리 색상은 도형 그룹과 상호배타 분기다. 팔레트 집합을 손볼 때 이 조건을 깨지
 * 않아야 한다.
 *
 * **트리거**: 4번째 슬롯 — 48dp 슬롯 + 36dp 현재색 원(스와치와 동일 시각 규칙) + 우하단
 * `ArrowDropDown` 배지. `clickable(role = Button)` 이며 `Role.RadioButton` 이 아니다 (목업
 * `Role.RadioButton` 계수 오염 방지). 내부 `expanded` 상태는 팝업 가시성 전용 임시 UI 상태로,
 * 도메인·커밋 상태가 아니므로 이 컴포넌트의 "상태 비보유" 규약에 저촉되지 않는다. 팔레트
 * 재선택을 열린 커스텀 피커 절에 알리는 재선택 통로([PaletteReselectionRelay])도 이
 * 컴포넌트가 지역 `remember` 로 쥐지만, 색이나 대기값 같은 값을 보관하지 않고 리스너 참조
 * 1개만 가지는 통로일 뿐이라 같은 "상태 비보유" 규약에 저촉되지 않는다.
 *
 * **팝업**: 트리거를 감싸는 `Box` 안에 [ColorPalettePopup] 을 앵커한다 (`LibraryItemCard.kt`
 * 의 `Box { IconButton + DropdownMenu }` 형상과 동형). 팝업은 스와치 그리드·최근 사용 색 행
 * (최근 색이 있을 때만)·"사용자 지정…" 항목을 갖는 non-focusable 창이다 — 커스텀 피커
 * (HSV·HEX)는 팝업 밖 인라인 절([CustomColorPickerSection])에 있다. 최근 행에 보일 목록은
 * [recentColors] 를 [visibleRecentSwatches] 로 이 표면의 alpha 합성·자기 팔레트 중복 제외를
 * 거쳐 만들고, 최근 행 탭은 그 합성색을 [onColorSelected] 로 커밋한 뒤 RGB 를
 * [onRecentColorUsed] 로 넘긴다(목록 맨 앞으로 이동). 인라인 프리셋·팝업 그리드·최근 행 세
 * 탭은 모두 커밋 전에 열린 커스텀 피커 절에 재선택을 동기로 알리는 한 통로([selectFromPalette]
 * 지역 함수 → [PaletteReselectionRelay])를 지난다 — 절이 방금 확정한 값을 아직 보여주고 있고
 * 고른 값이 다르면, 절이 그 값의 기록 대기를 스스로 폐기한다.
 *
 * **인라인 절 열기/닫기**: "사용자 지정…" 탭은 팝업을 닫고(`expanded = false`) 절을 펼친다
 * (`customPickerVisible = true`, 기본 접힘). 사용자가 절을 닫는 수단은 절 헤더의 접기 버튼
 * 뿐이고, 이 컴포넌트의 호출 지점이 컴포지션을 떠나면(탭 전환·표면 조건 해제·편집 화면 이탈)
 * 절도 함께 사라진다 — 둘 다 절 닫힘이며, 절이 열려 있던 동안의 마지막 커밋값(팔레트
 * 재선택으로 대기에서 폐기되지 않은 값)이 [onRecentColorUsed] 로 기록되는 시점이다. 절은 이
 * 컴포넌트가 hoist 하는 지역 상태([customPickerVisible])이며 호출부로 상향하지 않는다.
 *
 * **Back 복원**: 팝업이 non-focusable 이라 시스템 Back 을 창으로 받지 못하므로,
 * `BackHandler(enabled = expanded)` 로 팝업 열림 동안 Back 을 소비해 닫는다 — 편집 화면의
 * 다른 `BackHandler` 보다 나중에 컴포지션되어 `OnBackPressedDispatcher` 의 LIFO 로 우선
 * 소비된다. 인라인 절은 화면 콘텐츠 트리 안이라 Back 대상이 아니다(헤더 버튼으로 닫는다).
 *
 * **조건부 노출 게이트는 호출부 잔류** — ERASER 숨김·`FillType.SOLID` 게이트·border
 * non-null 등은 전부 호출부 콜백·분기가 소유하며 이 컴포넌트는 관여하지 않는다.
 *
 * @param palette 전체 프리셋 팔레트 (표면별 주입)
 * @param currentColor 현재 색 (표면별 소스 파생)
 * @param onColorSelected 단일 커밋 콜백 — 커밋 4계열은 호출부 소유
 * @param surfaceTag 트리거 testTag 식별자 — `"textColor"`|`"penColor"`|`"lineColor"`|
 *   `"fillColor"`|`"imageBorderColor"`
 * @param modifier [Modifier]
 * @param presetIndices 인라인 노출 3색의 palette 인덱스
 * @param customAlpha 커스텀 피커 산출색 합성 alpha — [CustomColorPickerSection] 으로 관통
 * @param onFocusClaimChanged 인라인 HEX 필드의 편집형 양보(claim) 신호 — 호출부(탭 컴포저블)
 *   가 편집 화면까지 그대로 관통한다. 기본값(`{}`)은 이 컴포넌트를 단독 호스팅하는 계약
 *   테스트가 배선 없이도 동작하게 한다.
 * @param recentColors 앱 전역 최근 사용 색 목록 (RGB, 최신 우선) — 이 표면에 보일 목록은
 *   [visibleRecentSwatches] 로 표면 알파 합성·자기 팔레트 중복 제외를 거친다. 기본값
 *   (`emptyList()`)은 단독 호스팅 계약 테스트가 배선 없이도 동작하게 한다
 * @param onRecentColorUsed 최근 행 탭 또는 커스텀 피커 절 닫힘 시 기록할 RGB 콜백. 기본값
 *   (`{}`)은 단독 호스팅 계약 테스트가 배선 없이도 동작하게 한다
 */
@Composable
internal fun ColorPaletteSelector(
    palette: List<Int>,
    currentColor: Int,
    onColorSelected: (Int) -> Unit,
    surfaceTag: String,
    modifier: Modifier = Modifier,
    presetIndices: List<Int> = listOf(0, 1, 2),
    customAlpha: Int = 0xFF,
    onFocusClaimChanged: (Boolean) -> Unit = {},
    recentColors: List<Int> = emptyList(),
    onRecentColorUsed: (Int) -> Unit = {},
) {
    // 팝업 open 상태 — 임시 UI 상태 (도메인 무접촉, LibraryItemCard.kt:229-242 동형).
    var expanded by remember { mutableStateOf(false) }
    // 인라인 커스텀 피커 절 가시 여부 — 기본 접힘.
    var customPickerVisible by remember { mutableStateOf(false) }
    // 이 표면에 보일 최근 사용 색 — 원본 목록·이 표면 팔레트·alpha 가 바뀔 때만 재계산한다.
    val recentSwatches = remember(recentColors, palette, customAlpha) {
        visibleRecentSwatches(recentColors, palette, customAlpha)
    }
    // 팔레트 재선택을 열린 커스텀 피커 절에 알리는 통로 — 이 표면 하나가 소유하고 다른
    // 셀렉터와 공유하지 않는다.
    val reselectionRelay = remember { PaletteReselectionRelay() }

    // 인라인 프리셋·팝업 그리드·최근 행이 공유하는 팔레트 재선택 깔때기 — 커밋보다 먼저
    // 재선택을 통지한다(절이 아직 확정값을 보여 주고 있을 때만 그 값의 기록 대기를 폐기한다).
    fun selectFromPalette(argb: Int) {
        reselectionRelay.notifyReselected(argb)
        onColorSelected(argb)
    }

    BackHandler(enabled = expanded) { expanded = false }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            presetIndices.forEach { index ->
                val swatchColor = palette[index]
                ColorButton(
                    color = swatchColor,
                    selected = swatchColor == currentColor,
                    onClick = { selectFromPalette(swatchColor) },
                )
            }
            Box {
                PaletteTrigger(
                    currentColor = currentColor,
                    surfaceTag = surfaceTag,
                    onClick = { expanded = !expanded },
                )
                ColorPalettePopup(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    palette = palette,
                    currentColor = currentColor,
                    onColorSelected = ::selectFromPalette,
                    onCustomPickerRequested = {
                        expanded = false
                        customPickerVisible = true
                    },
                    recentSwatches = recentSwatches,
                    surfaceTag = surfaceTag,
                    onRecentSwatchSelected = { argb ->
                        selectFromPalette(argb)
                        onRecentColorUsed(argb and 0x00FFFFFF)
                    },
                )
            }
        }
        if (customPickerVisible) {
            CustomColorPickerSection(
                currentColor = currentColor,
                customAlpha = customAlpha,
                onColorSelected = onColorSelected,
                onFocusClaimChanged = onFocusClaimChanged,
                onRecentColorRecorded = onRecentColorUsed,
                reselectionRelay = reselectionRelay,
                onCollapse = { customPickerVisible = false },
            )
        }
    }
}

/**
 * 인라인 행의 4번째 슬롯 — 현재 색 표시 + 팝업 여닫이 트리거.
 *
 * `colorButton-` 접두·`Role.RadioButton` 어느 쪽도 아니다(M6/M7 무오염) — 트리거는 "선택
 * 가능한 프리셋"이 아니라 "더 보기" 진입점이라는 의미론 차이를 태그·role 로 반영한다.
 */
@Composable
private fun PaletteTrigger(
    currentColor: Int,
    surfaceTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(ToolbarDimens.SwatchTouchSlot)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("paletteTrigger-$surfaceTag")
            .semantics { contentDescription = "전체 색상 팔레트 열기" },
        contentAlignment = Alignment.Center
    ) {
        SwatchVisual(
            color = currentColor,
            diameter = ToolbarDimens.SwatchVisualDiameter,
            drawOutline = true,
            // 트리거 시각 원은 표면 단위 의미 태그다 — 현재색이 프리셋 안이면 인라인 스와치의
            // 시각 원과 색이 겹치므로, 색-파생 태그를 쓰면 중복으로 lookup 이 파손된다.
            tag = "paletteTriggerVisual-$surfaceTag",
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(TriggerBadgeDiameter)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = null,
                modifier = Modifier.size(TriggerArrowIconSize)
            )
        }
    }
}
