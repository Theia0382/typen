package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import android.util.Log
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * DRAW 탭 컨텐츠 (손글씨 도구)
 *
 * 책임:
 * - 손글씨 입력 모드 (Finger as Pen) Switch — fingerAsPenEnabled 토글
 * - 펜 타입 선택 (PEN, PRESSURE_PEN, HIGHLIGHTER, ERASER)
 * - 색상 선택 (일반 펜 5색 / 형광펜 6색, 지우개 제외)
 * - 두께 조절 (Slider, 1pt ~ 20pt, 지우개 제외 - 고정 굵기)
 * - Stylus-only 모드 토글 (UI만, 기능 미구현)
 *
 * ## UI 섹션:
 * - Section 0: 손글씨 입력 모드 (fingerAsPenEnabled) Switch
 * - Section 1: 펜 타입 선택 (4개 버튼)
 * - Section 2: 색상 선택 (지우개 선택 시 숨김)
 * - Section 3: 두께 조절 (지우개 선택 시 숨김)
 * - Section 4: Stylus-only 모드 토글 (UI만, 기능 미구현)
 *
 * ## Recomposition 최적화:
 * - ToolbarPanel에서 currentInputMode 직접 수신 (타입 안전성)
 * - currentPenConfig 직접 수신 (불필요한 상태 전파 방지)
 *
 * ## Section 0 Switch 시맨틱
 *
 * Section 0 Switch 는 [fingerAsPenEnabled] state 에 결선되어 Touch 입력의 손글씨 처리 여부를
 * 제어한다. 입력 종류별 처리는 다음과 같다:
 *
 * | 입력 | 처리 |
 * |------|------|
 * | Stylus / Eraser | InputMode / fingerAsPenEnabled 무관 — EditorInputLayer(stroke 경로) 항상 처리 |
 * | Touch + Switch ON | fingerAsPenEnabled = true → EditorInputLayer(stroke 경로) 처리 (Finger as Pen) |
 * | Touch + Switch OFF + InputMode.TextInput | fingerAsPenEnabled = false → EditorInputLayer(tap 경로) 위임 |
 *
 * [InputMode] 자체는 이 Switch 의 영향을 받지 않는다. [InsertTab] / 기타 영역의
 * [currentInputMode] 활용 path 도 영향이 없다.
 *
 * @param currentInputMode 현재 입력 모드 (TextInput/ShapeDrawing) — Section 0 Switch UI 에는
 *   미반영 (Switch 는 [fingerAsPenEnabled] 와 결선). [InsertTab] 등 타 영역에서의 활용을 위해
 *   시그니처 보존.
 * @param currentPenConfig 현재 펜 설정 (PenType, 색상, 두께 표시용)
 * @param fingerAsPenEnabled Section 0 Switch 의 toggle state 표시용 —
 *   `true` 시 Switch checked. [com.starpiece.docunote.presentation.compose.editor.EditorScreen]
 *   의 rememberSaveable state 가 SSoT.
 * @param onPenConfigChanged 펜 설정 변경 콜백
 * @param onFingerAsPenEnabledChanged Section 0 Switch 의 toggle 시 호출. 호출자
 *   ([com.starpiece.docunote.presentation.compose.editor.EditorScreen]) 가 rememberSaveable
 *   state 갱신을 책임진다.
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawTab(
    currentInputMode: InputMode,
    currentPenConfig: PenConfig,
    fingerAsPenEnabled: Boolean,
    onPenConfigChanged: (PenConfig) -> Unit,
    onFingerAsPenEnabledChanged: (Boolean) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    recentColors: List<Int> = emptyList(),
    onRecentColorUsed: (Int) -> Unit = {},
    documentColorSnapshotProvider: (() -> DocumentColorSnapshot?)? = null,
    modifier: Modifier = Modifier
) {
    // currentInputMode 시그니처 보존: Section 0 Switch UI 의 value binding 이
    // fingerAsPenEnabled 와 결선되어 이 인자는 이 Composable 안에서 직접 사용되지 않는다.
    // ToolbarPanel cascading 정합 + InsertTab / 기타 영역의 활용 path 정합을 위해 보존.
    @Suppress("UNUSED_EXPRESSION")
    currentInputMode
    Column(
        modifier = modifier
            .padding(ToolbarDimens.PanelContentPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ===== Section 0: 입력 모드 전환 =====
        Text(
            text = "입력 모드",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = fingerAsPenEnabled,
                    role = Role.Switch,
                    onValueChange = { enabled ->
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "DrawTab",
                                "fingerAsPenEnabled toggled: " +
                                    "old=$fingerAsPenEnabled → new=$enabled"
                            )
                        }
                        onFingerAsPenEnabledChanged(enabled)
                    }
                )
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "손글씨 입력 모드",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "활성화 시 화면 터치로 손글씨 입력",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = fingerAsPenEnabled,
                onCheckedChange = null  // Row의 toggleable이 제어
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // ===== Section 1: 펜 타입 선택 =====
        Text(
            text = "펜 타입",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            // PEN 버튼 — 라벨 없이 아이콘 전용. 선택 상태와 무관하게 항상 같은 도구 아이콘을
            // 표시한다 — [PenTypeSegmentedIcon] 참고.
            val penSelected = currentPenConfig.penType == PenType.PEN
            SegmentedButton(
                selected = penSelected,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.PEN))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 4),
                icon = { PenTypeSegmentedIcon(Icons.Default.Create, "일반 펜") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )

            // PRESSURE_PEN 버튼
            val pressurePenSelected = currentPenConfig.penType == PenType.PRESSURE_PEN
            SegmentedButton(
                selected = pressurePenSelected,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.PRESSURE_PEN))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 4),
                icon = { PenTypeSegmentedIcon(Icons.Default.Brush, "압력 펜") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )

            // HIGHLIGHTER 버튼
            val highlighterSelected = currentPenConfig.penType == PenType.HIGHLIGHTER
            SegmentedButton(
                selected = highlighterSelected,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.HIGHLIGHTER))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 4),
                icon = { PenTypeSegmentedIcon(InkHighlighterIcon, "형광펜") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )

            // ERASER 버튼
            val eraserSelected = currentPenConfig.penType == PenType.ERASER
            SegmentedButton(
                selected = eraserSelected,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.ERASER))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 3, count = 4),
                icon = { PenTypeSegmentedIcon(InkEraserIcon, "지우개") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )
        }

        // ===== Section 2: 색상 선택 (지우개 제외) =====
        if (currentPenConfig.penType != PenType.ERASER) {
            Text(
                text = "색상",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 조건부 팔레트 선택 + 커스텀 알파 — 호출부 잔류 게이트
            val colorPalette = when (currentPenConfig.penType) {
                PenType.HIGHLIGHTER -> HighlighterColors.ALL
                else -> PenColors.ALL  // PEN, PRESSURE_PEN
            }
            val customAlpha = if (currentPenConfig.penType == PenType.HIGHLIGHTER) 0x80 else 0xFF

            ColorPaletteSelector(
                palette = colorPalette,
                currentColor = currentPenConfig.color,
                onColorSelected = { color ->
                    onPenConfigChanged(currentPenConfig.withColor(color))
                },
                surfaceTag = "penColor",
                customAlpha = customAlpha,
                onFocusClaimChanged = onFocusClaimChanged,
                recentColors = recentColors,
                onRecentColorUsed = onRecentColorUsed,
                documentColorSnapshotProvider = documentColorSnapshotProvider,
            )
        }

        // ===== Section 3: 두께 조절 (지우개 제외) =====
        if (currentPenConfig.penType != PenType.ERASER) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "두께",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = widthLabel(currentPenConfig.baseWidth),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Slider(
                value = currentPenConfig.baseWidth,
                onValueChange = { newWidth ->
                    onPenConfigChanged(currentPenConfig.withWidth(snappedWidth(newWidth)))
                },
                valueRange = 1f..20f,
                steps = 18,  // 1, 2, 3, ..., 19, 20 (19개 중간점)
                modifier = Modifier.fillMaxWidth()
            )
        }

        // ===== Section 4: Stylus-only 모드 (UI만, 기능 미구현) =====
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "스타일러스 펜만 사용",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "터치 입력 무시 (향후 구현 예정)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = false,
                onCheckedChange = { /* 미구현 */ },
                enabled = false  // 현재 기능 미구현
            )
        }
    }
}

/**
 * 펜 타입 Segmented 버튼의 아이콘 슬롯 — 선택 상태와 무관하게 항상 같은 도구 아이콘을
 * 그린다. 선택에 따른 시각 차이(색·굵기)는 `SegmentedButton` 의 `colors`/`selected` 가
 * 이미 담당하므로 활성/비활성 콘텐츠가 애초에 동일하고, 그래서 그 둘을
 * `Crossfade`/`AnimatedVisibility` 로 전환해 주는 헬퍼(`SegmentedButtonDefaults.Icon`)를
 * 거치지 않고 아이콘을 직접 그린다 — 전환할 대상이 없는 전환 헬퍼를 두지 않는다는 선택이지,
 * 아이콘 미렌더를 피하려는 우회가 아니다(미렌더의 실제 원인은 아래 `label` 슬롯 쪽이며,
 * 이 헬퍼 경유 여부와 무관하다 — [PenTypeSegmentedLabelHeightKeepAlive] 참고).
 *
 * 귀결: 이 탭의 펜 타입 세그먼트는 선택돼도 헬퍼의 기본 활성 콘텐츠(`Icons.Filled.Check`)로
 * 교체되지 않는다 — 선택 상태에서도 도구 정체가 유지된다. Check 글리프를 렌더하는
 * 지점은 `icon` 인자를 생략해 material3 기본값을 그대로 소비하는 `InsertTab.kt` 의
 * `SegmentedButton` 들이다.
 *
 * 이 아이콘이 실제로 렌더되려면 형제 `label` 슬롯이 완전히 비어있으면 안 된다 —
 * [PenTypeSegmentedLabelHeightKeepAlive] 의 근본 원인 설명 참고.
 *
 * # 고정폭 래핑 — Robolectric idle 수렴
 *
 * [SegmentedButtonDefaults.IconSize](18dp) 고정폭 [Box] 로 감싼다. 라벨을 비운(icon-only)
 * 조합에서 아이콘 실측 폭이 라이브러리 기대 폭과 어긋나면 `SegmentedButtonContentMeasurePolicy`
 * 가 measure 마다 `animateTo` 로 모는 아이콘·라벨 배치 x 오프셋 `Animatable<Int,
 * AnimationVector1D>` 가 수렴하지 못해 Robolectric 유휴 판정이 `AppNotIdleException` 을
 * 던진다(격리 실험 실측). 고정폭으로 맞추면 이 오프셋이 재계산되지 않아 즉시 수렴한다.
 *
 * # 치수 귀결
 *
 * 이 고정폭 래핑으로 도구 아이콘의 실 렌더 지름은 벡터 intrinsic 24dp 가 아니라 18dp 다.
 * 라벨 삭제 후 아이콘이 유일한 시각 식별자인데, 이 축소가 실사용 식별에 충분함은 실기기
 * 확인으로 확증됐다. 18dp 슬롯을 실제로 채우는지(높이 붕괴 회귀)와 세그먼트 중앙 정렬은
 * `DrawTabScrollStructureTest` 의 비병합 트리 가드가 기계 감시한다.
 */
@Composable
private fun PenTypeSegmentedIcon(icon: ImageVector, contentDescription: String) {
    Box(
        modifier = Modifier
            .offset(x = SegmentedIconVisualCenteringOffset)
            .size(SegmentedButtonDefaults.IconSize)
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

/**
 * `PenTypeSegmentedIcon` 의 좌측 치우침 보정값 — material3 `SegmentedButtonContentMeasurePolicy`
 * 가 아이콘 슬롯에 예약하는 전체 폭은 `max(IconSize, 실측 아이콘 폭) + IconSpacing(8dp,
 * 라이브러리 private 상수) + 라벨 폭` 이고, 아이콘 placeable 은 항상 그 예약 폭의 좌측 끝(x=0)에
 * 배치된다. 라벨 폭이 0(icon-only, [PenTypeSegmentedLabelHeightKeepAlive] 참고)이면 예약 폭은
 * `IconSize + IconSpacing` 인데 아이콘은 그 좌측 `IconSize` 만 차지하므로, 이 예약 폭 전체가
 * 세그먼트 안에서 중앙 정렬되는 순간 아이콘의 시각 중심이 `IconSpacing / 2`(4dp) 만큼 좌로
 * 밀린다. 이 값(4dp = 8dp / 2)을 우측으로 되돌려 시각 중심을 세그먼트 중앙에 맞춘다.
 *
 * `Modifier.offset` 은 배치만 이동시키고 이 Box 가 부모(측정 정책)에 보고하는 측정 폭은
 * 그대로 [SegmentedButtonDefaults.IconSize] 이므로, [PenTypeSegmentedIcon] 의 고정폭 수렴
 * 불변식(Robolectric idle 수렴 근거)은 이 보정과 무관하게 유지된다.
 */
private val SegmentedIconVisualCenteringOffset = 4.dp

/**
 * 펜 타입 Segmented 버튼의 `label` 슬롯 — 텍스트 없이 [SegmentedButtonDefaults.IconSize]
 * 높이만 예약하는 폭 0 [Spacer] 를 배치한다.
 *
 * # 아이콘이 완전히 빈 채로 렌더되는 결함의 근본 원인
 *
 * material3 `SegmentedButtonContent` 는 아이콘·라벨 두 슬롯을 자체
 * `MultiContentMeasurePolicy`(`SegmentedButtonContentMeasurePolicy`)로 배치하는데, 이
 * 정책이 계산하는 layout 높이는 **라벨 placeable 로만** 결정된다
 * (`contentPlaceables.fastMaxBy { it.height }?.height ?: 0`) — 아이콘 placeable 은 높이
 * 계산에 전혀 관여하지 않는다. 이 Layout 자체가 `Modifier.height(IntrinsicSize.Min)` 로
 * 감싸여 있고, 이 measure policy 는 intrinsic 을 오버라이드하지 않아 기본 fallback(같은
 * measure 함수를 다시 호출)으로 min intrinsic height 를 구한다 — 라벨이 빈 콘텐츠
 * (`label = {}`)면 그 값은 항상 0 이다. 이 0 이 `Modifier.height(IntrinsicSize.Min)` 을
 * 통해 실제 measure 패스의 들어오는 높이 제약 자체를 0 으로 고정시키고, 아이콘·라벨
 * 두 슬롯이 같은 `constraints` 인자로 measure 되므로 이 0 높이 제약이 아이콘 쪽
 * `Box(IconSize)` 에도 그대로 적용돼 높이 0 으로 강제 축소된다. 아이콘 슬롯 쪽을 어떻게
 * 배선하든(`SegmentedButtonDefaults.Icon` 경유 여부와 무관) 라벨을 완전히 비운
 * icon-only 구성 자체가 원인이다.
 *
 * 라벨에 폭 0·높이 [SegmentedButtonDefaults.IconSize] 의 [Spacer] 를 두면 라벨
 * placeable 이 더 이상 비지 않아 layout 높이가 아이콘 높이만큼 확보되고, 아이콘의
 * measure 제약도 정상 높이를 받는다. 폭이 0 이라 버튼 전체 폭에는 영향이 없다.
 */
@Composable
private fun PenTypeSegmentedLabelHeightKeepAlive() {
    Spacer(modifier = Modifier.height(SegmentedButtonDefaults.IconSize))
}

// ===== Previews =====

/**
 * Preview 1: PEN 모드 (검정, 2pt)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabPenPreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.default(),  // PEN 타입
            fingerAsPenEnabled = true,
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 2: PRESSURE_PEN 모드 (빨강, 5pt) - TextInput 모드
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabPressurePenPreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.pressurePen(color = PenColors.RED).withWidth(5f),
            fingerAsPenEnabled = false,
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 3: HIGHLIGHTER 모드 (노랑, 10pt)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabHighlighterPreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.highlighter(HighlighterColors.YELLOW),
            fingerAsPenEnabled = true,
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 4: HIGHLIGHTER 모드 (초록, 12pt) - Dark Theme
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.highlighter(HighlighterColors.GREEN).withWidth(12f),
            fingerAsPenEnabled = true,
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 5: PEN 모드 (파랑, 3pt)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabBluePreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.default().withColor(PenColors.BLUE).withWidth(3f),
            fingerAsPenEnabled = true,
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 6: ERASER 모드
 *
 * 지우개 선택 시 색상 팔레트와 두께 조절이 숨겨집니다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabEraserPreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.eraser(),
            fingerAsPenEnabled = true,
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 7: ERASER 모드 - Dark Theme
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabEraserDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.eraser(),
            fingerAsPenEnabled = true,
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {},
            onFocusClaimChanged = {}
        )
    }
}
