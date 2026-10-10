package com.starpiece.docunote.presentation.compose.toolbar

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.presentation.compose.util.withMainResume
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 트리거 우하단 배지(surface 원형 백킹) 지름. */
private val TriggerBadgeDiameter = 14.dp

/** 트리거 배지 안의 화살표 아이콘 크기. */
private val TriggerArrowIconSize = 12.dp

/**
 * 현재 색이 혼합(`currentColor == null`)인데 호출부가 사용자 지정 편집 시작값을 주지 않았을 때의
 * 시작값 — 문서 기본 글자색([TextFormat.DOCUMENT_DEFAULT] 의 색). 혼합을 넘기는 HOME 은 시작값을
 * 늘 함께 넘긴다.
 */
private val MixedCustomStartColorFallback: Int = TextFormat.DOCUMENT_DEFAULT.color

/** 혼합 상태 트리거의 접근성 상태 설명 — 정해진 현재 색이 없음을 알린다(ADR-0187). */
internal const val MIXED_COLOR_STATE_DESCRIPTION: String = "여러 색"

/**
 * 셀렉터가 [PaletteModalWindow] 안에 띄우는 카드 — 스와치 그리드("사용자 지정…" · "스포이드" 항목
 * 포함) · 커스텀 색 편집기 · 스포이드 카드. `null` 은 닫힘(팝업 가시성과 같은 부류의 임시 UI 상태 —
 * 도메인 무접촉).
 */
private enum class PaletteModalMode { GRID, CUSTOM, EYEDROPPER }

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
 * 스와치는 전건 비선택이고 트리거가 그 색을 그대로 표시한다. `currentColor` 가 `null`(혼합)이면
 * 어느 스와치와도 일치하지 않는다 — 아래 "혼합".
 *
 * **혼합(현재 색 없음)**: `currentColor == null` 은 표시할 현재 색이 하나로 정해지지 않은 상태다 —
 * 텍스트 선택 범위의 글자 색이 섞였을 때 HOME 이 넘긴다(ADR-0187). 인라인 · 팝업 · 최근 행 어느
 * 스와치도 선택 표시를 하지 않고, 트리거는 색 원 대신 "정해진 색 없음" 시각([MixedSwatchVisual])을
 * 그리며 접근성 상태 설명 [MIXED_COLOR_STATE_DESCRIPTION] 을 단다. 사용자 지정 편집은 대표값
 * [customStartColor] 에서 시작한다. 펜 · 도형 · 이미지 표면은 언제나 단일 색을 넘기므로 이 상태가
 * 되지 않는다.
 *
 * **동시 표시 두 표면의 인라인 프리셋은 서로소여야 한다** (계약). 슬롯 노드 태그가
 * `colorButton-{hex}` 로 색에서 파생되므로, 같은 화면에 뜬 두 표면의 선두 3색이 겹치면 동일
 * 태그가 2개가 되어 노드 lookup 이 파손된다. 현행 유일성은 구조가 지탱한다 — 탭 4종은
 * `ToolbarPanel.kt` 의 `when(selectedTabIndex)` 상호배타이고, INSERT 안에서 동시에 뜨는
 * 선 색상·채우기 색상은 `ShapeColors.LINE_PALETTE`/`FILL_PALETTE` 의 선두 3색이 서로소이며,
 * 이미지 테두리 색상은 도형 그룹과 상호배타 분기다. 팔레트 집합을 손볼 때 이 조건을 깨지
 * 않아야 한다.
 *
 * **트리거**: 4번째 슬롯 — 48dp 슬롯 + 36dp 현재색 원(스와치와 동일 시각 규칙 — 혼합이면
 * [MixedSwatchVisual]) + 우하단
 * `ArrowDropDown` 배지. `clickable(role = Button)` 이며 `Role.RadioButton` 이 아니다 — 트리거는
 * 색 하나를 고르는 선택지가 아니라 팝업을 여는 버튼이다. 내부 `paletteMode` 는 팝업 가시성 전용 임시 UI
 * 상태로, 도메인·커밋 상태가 아니므로 이 컴포넌트의 "상태 비보유" 규약에 저촉되지 않는다.
 * 닫혀 있을 때만(`paletteMode == null`) 트리거가 [PaletteModalMode.GRID] 로 연다 — 열린
 * 동안 트리거는 [PaletteModalWindow] 의 scrim 아래라 실기기에서 닿지 않고, 토글로 닫는
 * 분기를 두면 `dismissPalette` 를 거치지 않는 닫힘 경로가 하나 더 생긴다("모든 닫힘은 한
 * 깔때기" 를 깨뜨린다).
 *
 * **모달 창**: 트리거를 감싸는 `Box` 안에 [PaletteModalWindow] 하나를 `paletteMode` 가
 * `null` 이 아닐 때만 띄운다 — 창은 focus 를 갖는 전체 창이며 dim·바깥 탭 닫기·`Back`·`Esc`·
 * 일시정지 닫힘·양보(claim) 수명을 그 골격이 전담한다. 카드는 `paletteMode` 값에 따라
 * [ColorPalettePopup](스와치 그리드 + 최근 사용 색 행 + "사용자 지정…" · "스포이드") ·
 * [CustomColorPickerPopup](Hue/SV/HEX 편집기) · [EyedropperCard](창 전체 카드 — 아래 "스포이드")
 * 로 교체되며, 창 자신은 추가·제거되지 않는다(한 창 · 카드 교체 — 양보 수명이 끊기지 않는다).
 * 최근 행에 보일 목록은 [recentColors] 를 [visibleRecentSwatches] 로 이 표면의 alpha 합성·자기
 * 팔레트 중복 제외를 거쳐 만들고, 최근 행 탭은 그 합성색을 [onColorSelected] 로 커밋한 뒤 RGB 를
 * [onRecentColorUsed] 로 바로 넘기고(목록 맨 앞으로 이동) 창을 닫는다.
 *
 * **기록 대기값**: `pendingRecentColor` 는 편집 카드가 열려 있는 동안의 마지막 확정 RGB 를
 * 키 없이 담는 지역 버퍼다("상태 비보유" 규약에 저촉되지 않는다 — 목록 자체는 여전히 호출부
 * 값이고, 이 버퍼는 한 번 열린 편집 카드가 사는 동안만 사는 전달 매개일 뿐이다). `flushPending`
 * 이 그 값을 [onRecentColorUsed] 의 최신 참조로 기록하고 비운다 — `dismissPalette`(모든 닫힘
 * 수단이 거치는 유일한 통로)와 편집 모드 이탈 시 컴포지션이 사라지는 경로(`DisposableEffect`)
 * 양쪽이 이를 호출해, 닫힘 한 번이 기록 최대 한 번으로 수렴한다. 편집 카드의 확정
 * ([CustomColorPickerPopup] 의 `onPickerCommit`)은 `paletteMode == CUSTOM` 일 때만 적용하고
 * 대기값에 반영한다 — `dismissPalette` 가 모드를 먼저 비우므로, 닫힘 요청 뒤 창이 실제로
 * 제거되기 전에 도착하는 확정(닫힘 요청과 같은 틈에 손을 떼어 끝난 드래그 등)은 적용도 기록도 하지 않는다.
 * 시스템 터치 취소로 끝난 드래그는 확정 자체를 내지 않는다(HSV 면 · hue 슬라이더 모두 — 끌기 전 값).
 *
 * **스포이드**: [documentColorSnapshotProvider] 가 있으면 격자 카드에 "스포이드" 항목이 뜬다. 항목을
 * 누르면 provider 를 코루틴에서 한 번 불러 효과 없는 문서 그림을 얻고(provider 는 보이는 페이지의 원본이 오를 때까지
 * 기다린다 — 그동안 격자 카드 그대로, 기다리는 중 다시 누르면 무시한다. 못 얻으면 격자 카드에 머문다 — 원인 로그는
 * provider 쪽이 남긴다. 그림이 왔을 때 격자 카드를 이미 떠났으면(팔레트 닫힘 · 사용자 지정 색 카드) 그림을 쓰지 않고
 * 해제하며, 셀렉터가 사라지면 아무것도 하지 않는다), 같은 창 안에서 카드를 [EyedropperCard] 로 바꾼다 — 표시 방식만
 * [PaletteModalPresentation.FullWindow] 로 바뀌고 `PaletteModalWindow(` 호출 자리는 하나라 창 ·
 * 양보가 이어진다(텍스트 선택이 남는다). 고르면 그 RGB 를 이 표면 알파로 합성해 [onColorSelected] 로
 * 커밋하고 RGB 를 [onRecentColorUsed] 로 바로 기록한 뒤(최근 행 탭과 같은 순서) 격자 카드로 돌아온다.
 * 배너 취소 · `Back` · `Esc` 는 커밋 · 기록 없이 격자 카드로 돌아오고, 일시정지 등 닫힘은 팔레트 전체를
 * 닫는다. 그림은 스포이드 카드가 컴포지션에서 빠지는 순간 한 곳에서 해제한다.
 *
 * **조건부 노출 게이트는 호출부 잔류** — ERASER 숨김·`FillType.SOLID` 게이트·border
 * non-null 등은 전부 호출부 콜백·분기가 소유하며 이 컴포넌트는 관여하지 않는다.
 *
 * @param palette 전체 프리셋 팔레트 (표면별 주입)
 * @param currentColor 현재 색 (표면별 소스 파생). `null` 이면 혼합 — 위 "혼합" 참조
 * @param onColorSelected 단일 커밋 콜백 — 커밋 4계열은 호출부 소유
 * @param surfaceTag 트리거 testTag 식별자 — `"textColor"`|`"penColor"`|`"lineColor"`|
 *   `"fillColor"`|`"imageBorderColor"`
 * @param modifier [Modifier]
 * @param presetIndices 인라인 노출 3색의 palette 인덱스
 * @param customAlpha 커스텀 피커 · 스포이드가 낸 RGB 의 합성 alpha — [CustomColorPickerPopup] 으로 관통하고
 *   스포이드 고르기는 이 값으로 합성해 커밋한다
 * @param customStartColor 사용자 지정 색 편집([CustomColorPickerPopup])의 시작 색. 기본값은 [currentColor]
 *   (혼합이면 검정) — 혼합을 넘기는 호출부는 대표값(선택 범위의 첫 보이는 글자 색)을 넘긴다
 * @param onFocusClaimChanged 색상 팔레트 모달 창이 열린 동안의 컴포지션 수명 양보(claim) 신호 —
 *   호출부(탭 컴포저블)가 편집 화면까지 그대로 관통한다. 기본값(`{}`)은 이 컴포넌트를 단독
 *   호스팅하는 계약 테스트가 배선 없이도 동작하게 한다
 * @param recentColors 앱 전역 최근 사용 색 목록 (RGB, 최신 우선) — 이 표면에 보일 목록은
 *   [visibleRecentSwatches] 로 표면 알파 합성·자기 팔레트 중복 제외를 거친다. 기본값
 *   (`emptyList()`)은 단독 호스팅 계약 테스트가 배선 없이도 동작하게 한다
 * @param onRecentColorUsed 최근 사용 색 기록 콜백(RGB) — 최근 행 탭 · 스포이드 고르기는 그 색을 즉시,
 *   편집 카드는 닫힐 때(닫기·바깥 탭·`Back`·`Esc`·일시정지·이 컴포저블 이탈) 열려 있던 동안의 마지막 확정
 *   값을 한 번 넘긴다(확정이 없었으면 호출하지 않는다). 기본값(`{}`)은 단독 호스팅 계약 테스트가
 *   배선 없이도 동작하게 한다
 * @param documentColorSnapshotProvider 스포이드용 효과 없는 문서 그림 공급자 — 부를 때마다(원본이 오를 때까지 기다린 뒤) 진입 순간의
 *   그림 한 장을 새로 만들고, 만들 수 없으면 null. 기본값(`null`)이면 "스포이드" 항목이 뜨지 않는다
 *   (편집 화면 밖 호스팅 · 단독 계약 테스트)
 */
@Composable
internal fun ColorPaletteSelector(
    palette: List<Int>,
    currentColor: Int?,
    onColorSelected: (Int) -> Unit,
    surfaceTag: String,
    modifier: Modifier = Modifier,
    presetIndices: List<Int> = listOf(0, 1, 2),
    customAlpha: Int = 0xFF,
    customStartColor: Int = currentColor ?: MixedCustomStartColorFallback,
    onFocusClaimChanged: (Boolean) -> Unit = {},
    recentColors: List<Int> = emptyList(),
    onRecentColorUsed: (Int) -> Unit = {},
    documentColorSnapshotProvider: (suspend () -> DocumentColorSnapshot?)? = null,
) {
    // 모달 카드 — null 은 닫힘(임시 UI 상태, 도메인 무접촉 — `LibraryItemCard` 의 더보기 메뉴 열림 상태 `menuExpanded` 와 동형).
    var paletteMode by remember { mutableStateOf<PaletteModalMode?>(null) }
    // 이 표면에 보일 최근 사용 색 — 원본 목록·이 표면 팔레트·alpha 가 바뀔 때만 재계산한다.
    val recentSwatches = remember(recentColors, palette, customAlpha) {
        visibleRecentSwatches(recentColors, palette, customAlpha)
    }
    // 편집 카드가 열려 있는 동안의 마지막 확정 RGB — currentColor 재키잉에 휩쓸리지 않도록 키
    // 없이 remember(자기 커밋 되먹임 내성).
    var pendingRecentColor by remember { mutableStateOf<Int?>(null) }
    // 편집 모드 이탈 안전망(onDispose)이 편집 모드에 들어선 시점의 콜백에 고착되지 않도록 최신 참조로 부른다.
    val currentOnRecentColorUsed by rememberUpdatedState(onRecentColorUsed)
    // 스포이드 카드가 쓰는 효과 없는 문서 그림 — 스포이드 모드 동안만 쥔다. 해제(recycle)는 카드가
    // 컴포지션에서 빠질 때(아래 EYEDROPPER 분기의 DisposableEffect) 한 곳에서 한다.
    var eyedropperSnapshot by remember { mutableStateOf<DocumentColorSnapshot?>(null) }

    fun flushPending() {
        pendingRecentColor?.let(currentOnRecentColorUsed)
        pendingRecentColor = null
    }

    /** 모든 닫힘 수단(X·바깥 탭·`Back`·`Esc`·일시정지)이 거치는 유일한 통로 — 동기 플러시 뒤 모드를 비운다. */
    fun dismissPalette() {
        flushPending()
        eyedropperSnapshot = null
        paletteMode = null
    }

    /** 스포이드 카드에서 격자 카드로 돌아간다 — 고르기 · 배너 취소 · `Back` · `Esc` 공통. */
    fun leaveEyedropper() {
        eyedropperSnapshot = null
        paletteMode = PaletteModalMode.GRID
    }

    /**
     * 격자 카드의 "스포이드" 항목 — 그림을 얻을 때까지 격자 카드에 머물고, 얻지 못하면(provider 가 null) 그대로다. 기다리는
     * 요청이 있으면 다시 누른 것은 무시한다. 기다리는 사이 격자 카드를 떠났으면 받은 그림을 쓰지 않고 해제한다 — 닫은
     * 팔레트가 스포이드 카드로 다시 열리지 않는다.
     */
    val eyedropperScope = rememberCoroutineScope()
    val eyedropperRequest = remember { mutableStateOf<Job?>(null) }
    val requestEyedropper: (() -> Unit)? = documentColorSnapshotProvider?.let { provider ->
        {
            if (eyedropperRequest.value?.isActive != true) {
                eyedropperRequest.value = eyedropperScope.launch {
                    val snapshot = withMainResume { provider() } ?: return@launch
                    if (paletteMode == PaletteModalMode.GRID) {
                        eyedropperSnapshot = snapshot
                        paletteMode = PaletteModalMode.EYEDROPPER
                    } else {
                        snapshot.bitmap.recycle()
                    }
                }
            }
        }
    }

    // 편집 모드를 벗어나는 모든 경로(닫기 포함 — dismissPalette 가 이미 비웠다면 무해한
    // no-op)와 셀렉터째 이탈을 한 사건으로 수렴하는 구조적 안전망.
    DisposableEffect(paletteMode == PaletteModalMode.CUSTOM) {
        onDispose { flushPending() }
    }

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
                    onClick = { onColorSelected(swatchColor) },
                )
            }
            Box {
                PaletteTrigger(
                    currentColor = currentColor,
                    surfaceTag = surfaceTag,
                    onClick = { if (paletteMode == null) paletteMode = PaletteModalMode.GRID },
                )
                if (paletteMode != null) {
                    // 표시 방식은 같은 호출 자리에서 인자로만 가른다 — 자리를 나누면 창과 양보가 다시 만들어진다.
                    PaletteModalWindow(
                        onDismissRequest = ::dismissPalette,
                        onFocusClaimChanged = onFocusClaimChanged,
                        presentation = if (paletteMode == PaletteModalMode.EYEDROPPER) {
                            PaletteModalPresentation.FullWindow(onStepBack = ::leaveEyedropper)
                        } else {
                            PaletteModalPresentation.AnchoredCard
                        },
                    ) {
                        when (paletteMode) {
                            PaletteModalMode.GRID -> ColorPalettePopup(
                                palette = palette,
                                currentColor = currentColor,
                                onColorSelected = { argb ->
                                    onColorSelected(argb)
                                    dismissPalette()
                                },
                                onCustomPickerRequested = {
                                    pendingRecentColor = null
                                    paletteMode = PaletteModalMode.CUSTOM
                                },
                                recentSwatches = recentSwatches,
                                surfaceTag = surfaceTag,
                                onRecentSwatchSelected = { argb ->
                                    onColorSelected(argb)
                                    onRecentColorUsed(argb and 0x00FFFFFF)
                                    dismissPalette()
                                },
                                onEyedropperRequested = requestEyedropper,
                            )
                            PaletteModalMode.CUSTOM -> CustomColorPickerPopup(
                                currentColor = customStartColor,
                                customAlpha = customAlpha,
                                onPickerCommit = { rgb ->
                                    // 닫힘 요청 뒤 창이 실제로 제거되기 전에 도착하는 확정은
                                    // 적용도 기록도 하지 않는다 — dismissPalette 가 모드를
                                    // 먼저 비우므로 이 가드가 그 창을 가른다.
                                    if (paletteMode == PaletteModalMode.CUSTOM) {
                                        pendingRecentColor = rgb
                                        onColorSelected(composeSurfaceColor(customAlpha, rgb))
                                    }
                                },
                                onClose = ::dismissPalette,
                            )
                            PaletteModalMode.EYEDROPPER -> eyedropperSnapshot?.let { snapshot ->
                                // 카드가 컴포지션에서 빠지는 순간(격자 복귀 · 팔레트 닫힘 · 셀렉터 이탈) 그림을
                                // 해제한다 — 빠진 카드는 다시 그리지 않으므로 해제된 Bitmap 을 읽지 않는다.
                                DisposableEffect(snapshot) {
                                    onDispose { snapshot.bitmap.recycle() }
                                }
                                EyedropperCard(
                                    snapshot = snapshot,
                                    onPicked = { rgb ->
                                        onColorSelected(composeSurfaceColor(customAlpha, rgb))
                                        onRecentColorUsed(rgb)
                                        leaveEyedropper()
                                    },
                                    onCancel = ::leaveEyedropper,
                                )
                            }
                            null -> Unit
                        }
                    }
                }
            }
        }
    }
}

/**
 * 인라인 행의 4번째 슬롯 — 현재 색 표시 + 팝업 열기 트리거(열린 동안에는 창에 가려 닫는 수단이 아니다).
 *
 * `colorButton-` 접두·`Role.RadioButton` 어느 쪽도 아니다 — 트리거는 "선택
 * 가능한 프리셋"이 아니라 "더 보기" 진입점이라는 의미론 차이를 태그·role 로 반영한다.
 *
 * [currentColor] 가 `null`(혼합)이면 색 원 대신 [MixedSwatchVisual] 을 그리고 상태 설명
 * [MIXED_COLOR_STATE_DESCRIPTION] 을 단다. 색이 있으면 상태 설명을 달지 않는다.
 */
@Composable
private fun PaletteTrigger(
    currentColor: Int?,
    surfaceTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(ToolbarDimens.SwatchTouchSlot)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("paletteTrigger-$surfaceTag")
            .semantics {
                contentDescription = "전체 색상 팔레트 열기"
                if (currentColor == null) stateDescription = MIXED_COLOR_STATE_DESCRIPTION
            },
        contentAlignment = Alignment.Center
    ) {
        // 트리거 시각 원은 표면 단위 의미 태그다 — 현재색이 프리셋 안이면 인라인 스와치의
        // 시각 원과 색이 겹치므로, 색-파생 태그를 쓰면 중복으로 lookup 이 파손된다.
        if (currentColor == null) {
            MixedSwatchVisual(
                diameter = ToolbarDimens.SwatchVisualDiameter,
                tag = "paletteTriggerVisual-$surfaceTag",
            )
        } else {
            SwatchVisual(
                color = currentColor,
                diameter = ToolbarDimens.SwatchVisualDiameter,
                drawOutline = true,
                tag = "paletteTriggerVisual-$surfaceTag",
            )
        }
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
