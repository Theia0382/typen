package com.starpiece.typen.presentation.compose.toolbar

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.element.LassoKind
import com.starpiece.typen.core.ui.theme.TypenTheme
import com.starpiece.typen.domain.handwriting.model.EraserSize
import com.starpiece.typen.document.model.domain.stroke.HighlighterColors
import com.starpiece.typen.domain.handwriting.model.PenColors
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.Pt
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.compose.util.SystemPointerCancelLatch
import com.starpiece.typen.presentation.compose.util.rememberSystemPointerCancelLatch
import com.starpiece.typen.presentation.input.InputMode

/**
 * DRAW 탭 컨텐츠 (손글씨 도구)
 *
 * 책임:
 * - 손글씨 입력 모드 (Finger as Pen) Switch — fingerAsPenEnabled 토글
 * - 펜 타입 선택 (PEN, PRESSURE_PEN, HIGHLIGHTER, ERASER)
 * - 색상 선택 (일반 펜 5색 / 형광펜 6색, 지우개 제외)
 * - 두께 조절 (Slider, 1pt ~ 20pt) — 지우개는 같은 슬라이더로 크기를 조절하고 라벨은 지우개 원의 지름
 *   ([EraserSize.diameterPt] — 크기 15 → "60pt", 4pt 간격 4~80pt)
 * - 지우개 필압 반영 스위치 (지우개 선택 시만 — [PenConfig.eraserPressureEnabled])
 * - Stylus-only 모드 토글 (UI만, 기능 미구현)
 *
 * ## UI 섹션:
 * - Section 0: 손글씨 입력 모드 (fingerAsPenEnabled) Switch
 * - Section 1: 펜 타입 선택 (4개 버튼 — 이미 고른 도구를 다시 누르면 현재 설정 그대로, 두께 · 크기 유지)
 * - Section 2: 색상 선택 (지우개 선택 시 숨김)
 * - Section 3: 두께(펜 3종) / 크기(지우개) 조절 + 지우개 필압 반영 스위치
 * - Section 4: Stylus-only 모드 토글 (UI만, 기능 미구현)
 *
 * ## Section 3 슬라이더 반영 시점
 *
 * 끄는 동안에는 thumb 와 숫자 라벨만 손가락을 실시간으로 따라가고(로컬 값), 손을 뗄 때 [onPenConfigChanged] 를 한 번
 * 부른다. 시스템이 터치를 끊어 끝난 끌기(HOME · 손바닥 거부 등)는 반영하지 않고 슬라이더와 라벨이 끌기 전 값으로
 * 돌아간다 — Slider 는 취소에서도 끝 콜백을 부르므로 바깥 [SystemPointerCancelLatch] 가 취소를 가른다. 펜 설정 변경은
 * 이미지 배치 모드를 끝내므로(편집 화면 결선) 배치 모드 중 슬라이더를 끌면 손을 뗄 때 배치 모드가 끝나고, 시스템
 * 취소로 끝난 끌기는 배치 모드를 끝내지 않는다. 키보드 · 접근성 조작(포인터 없는 끝)은 그대로 반영된다.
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
 * | Eraser (스타일러스 지우개 끝 · 접촉 시작에 측면 버튼을 누른 스타일러스) | InputMode · 현재 도구 무관 — EditorInputLayer(stroke 경로)의 지우개 path, 지우개 도구의 크기 · 필압 반영 (이미지 배치 모드에서는 배치) |
 * | Stylus | fingerAsPenEnabled 무관 — 도형 도구 무장 중이면 도형 경로, 올가미 모드면 올가미 경로, 아니면 EditorInputLayer(stroke 경로) |
 * | Touch + 올가미 모드 | fingerAsPenEnabled 무관 — 현재 선택 위면 그 조작 · 메뉴, 그 밖은 올가미 경로 |
 * | Touch + Switch ON | fingerAsPenEnabled = true → EditorInputLayer(stroke 경로) 처리 (Finger as Pen). 단 slop 이내 150 ms 이하 tap · 기기 long-press 시간 정지는 그리던 것을 거두고 tap 경로의 tap · long-press 로, 텍스트 선택 핸들 · 선택된 element 위 down 은 바로 tap 경로로 간다(EditorInputLayer 의 손가락 펜 판정) |
 * | Touch + Switch OFF + InputMode.TextInput | fingerAsPenEnabled = false → EditorInputLayer(tap 경로) 위임 |
 *
 * [InputMode] 자체는 이 Switch 의 영향을 받지 않는다. [InsertTab] / 기타 영역의
 * [currentInputMode] 활용 path 도 영향이 없다.
 *
 * @param currentInputMode 현재 입력 모드 — 올가미 모드면 올가미 버튼이 선택 표시되고 펜 버튼은 꺼지며, 색 · 두께 섹션 대신
 *   올가미 종류 필터 섹션이 보인다.
 * @param currentPenConfig 현재 펜 설정 (PenType, 색상, 두께 표시용)
 * @param fingerAsPenEnabled Section 0 Switch 의 toggle state 표시용 —
 *   `true` 시 Switch checked. 편집 화면 도구 상태
 *   ([com.starpiece.typen.presentation.compose.screens.editor.EditorToolState])가 SSoT.
 * @param onPenConfigChanged 펜 설정 변경 콜백
 * @param onFingerAsPenEnabledChanged Section 0 Switch 의 toggle 시 호출. 호출자(편집 화면 — 명령 허브
 *   [com.starpiece.typen.presentation.compose.screens.editor.EditorCommandHub.onFingerAsPenEnabledChanged])가
 *   도구 상태 갱신을 책임진다.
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
 * @param lassoKinds 올가미 종류 필터의 켜진 칸.
 * @param onLassoToolSelected 올가미 버튼 — 올가미 모드로 들어간다(편집 화면 — 명령 허브).
 * @param onLassoKindToggled 필터 칸 하나를 켜고 끈다(마지막 하나는 끄지 않는다 — 명령 허브).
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
    documentColorSnapshotProvider: (suspend () -> DocumentColorSnapshot?)? = null,
    lassoKinds: Set<LassoKind> = LassoKind.entries.toSet(),
    onLassoToolSelected: () -> Unit = {},
    onLassoKindToggled: (LassoKind) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val lassoActive = currentInputMode is InputMode.Lasso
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
                            AndroidLogger.debug(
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

        // 도구 버튼 — 이미 고른 도구를 다시 누르면 현재 설정을 그대로 올린다(두께 · 지우개 크기가 기본값으로 돌아가지
        //   않는다). 콜백은 그대로 올라가므로 펜 설정 변경에 걸린 효과(이미지 배치 모드 종료 등)는 다시 누르기에도 일어난다.
        //   다른 도구를 누르면 그 도구로 전환하고, 그 도구의 기억된 색 · 두께는 편집 화면의 도구별 기억이 채운다.
        fun selectTool(type: PenType) {
            onPenConfigChanged(
                if (currentPenConfig.penType == type) currentPenConfig else currentPenConfig.withPenType(type)
            )
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            // PEN 버튼 — 라벨 없이 아이콘 전용. 선택 상태와 무관하게 항상 같은 도구 아이콘을
            // 표시한다 — [PenTypeSegmentedIcon] 참고.
            val penSelected = !lassoActive && currentPenConfig.penType == PenType.PEN
            SegmentedButton(
                selected = penSelected,
                onClick = { selectTool(PenType.PEN) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 5),
                icon = { PenTypeSegmentedIcon(Icons.Default.Create, "일반 펜") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )

            // PRESSURE_PEN 버튼
            val pressurePenSelected = !lassoActive && currentPenConfig.penType == PenType.PRESSURE_PEN
            SegmentedButton(
                selected = pressurePenSelected,
                onClick = { selectTool(PenType.PRESSURE_PEN) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 5),
                icon = { PenTypeSegmentedIcon(Icons.Default.Brush, "압력 펜") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )

            // HIGHLIGHTER 버튼
            val highlighterSelected = !lassoActive && currentPenConfig.penType == PenType.HIGHLIGHTER
            SegmentedButton(
                selected = highlighterSelected,
                onClick = { selectTool(PenType.HIGHLIGHTER) },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 5),
                icon = { PenTypeSegmentedIcon(InkHighlighterIcon, "형광펜") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )

            // ERASER 버튼
            val eraserSelected = !lassoActive && currentPenConfig.penType == PenType.ERASER
            SegmentedButton(
                selected = eraserSelected,
                onClick = { selectTool(PenType.ERASER) },
                shape = SegmentedButtonDefaults.itemShape(index = 3, count = 5),
                icon = { PenTypeSegmentedIcon(InkEraserIcon, "지우개") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )

            // 올가미 버튼 — 펜 종류가 아니라 입력 모드(올가미)다. 다른 도구를 고를 때까지 유지된다.
            SegmentedButton(
                selected = lassoActive,
                onClick = onLassoToolSelected,
                shape = SegmentedButtonDefaults.itemShape(index = 4, count = 5),
                icon = { PenTypeSegmentedIcon(LassoSelectIcon, "올가미") },
                label = { PenTypeSegmentedLabelHeightKeepAlive() }
            )
        }

        if (lassoActive) {
            // ===== 올가미 종류 필터 — 켠 종류만 올가미가 고른다(마지막 하나는 끌 수 없다) =====
            LassoKindFilterSection(lassoKinds = lassoKinds, onLassoKindToggled = onLassoKindToggled)
        } else {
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

            // ===== Section 3: 두께(펜 3종) / 크기(지우개) 조절 =====
            // 끄는 동안 thumb · 라벨만 로컬 값으로 따라가고 손을 뗄 때 한 번 반영한다. 시스템 터치 취소로 끝난 끌기는
            //   반영하지 않고 끌기 전 값으로 돌아간다 — Slider 는 취소에서도 onValueChangeFinished 를 부르므로 바깥 래치가
            //   취소를 먼저 관찰한다. 도구나 저장값이 바뀌면(remember key) 진행 중 로컬 값을 버린다.
            val isEraser = currentPenConfig.penType == PenType.ERASER
            var draggingWidth by remember(currentPenConfig.penType, currentPenConfig.baseWidth) {
                mutableStateOf<Pt?>(null)
            }
            val displayedWidth = draggingWidth ?: currentPenConfig.baseWidth
            val widthCancelLatch = rememberSystemPointerCancelLatch()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isEraser) "크기" else "두께",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    // 지우개는 지우개 원의 지름(크기 값의 4배 — 산식은 EraserSize), 펜은 두께 값 그대로.
                    text = widthLabel(
                        if (isEraser) EraserSize.diameterPt(snappedWidth(displayedWidth)) else displayedWidth
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Slider(
                value = displayedWidth.value,
                onValueChange = { newWidth -> draggingWidth = Pt(newWidth) },  // 로컬만 — 반영 0
                onValueChangeFinished = {
                    if (!widthCancelLatch.takeCancelled()) {
                        draggingWidth?.let { width ->
                            onPenConfigChanged(currentPenConfig.withWidth(snappedWidth(width)))  // 반영 1회
                        }
                    }
                    draggingWidth = null  // 시스템 취소면 반영 없이 끌기 전 값으로
                },
                valueRange = 1f..20f,
                steps = 18,  // 1, 2, 3, ..., 19, 20 (18개 중간점)
                modifier = widthCancelLatch.modifier.fillMaxWidth()
            )

            // 지우개 필압 반영 — 켜면 지우개 반경이 그 순간의 필압으로 정해진다(가볍게 대면 작게).
            if (isEraser) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = currentPenConfig.eraserPressureEnabled,
                            role = Role.Switch,
                            onValueChange = { enabled ->
                                onPenConfigChanged(currentPenConfig.copy(eraserPressureEnabled = enabled))
                            }
                        )
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "필압 반영",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "누르는 힘에 따라 지우개 크기가 달라짐",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = currentPenConfig.eraserPressureEnabled,
                        onCheckedChange = null  // Row의 toggleable이 제어
                    )
                }
            }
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
 * 올가미 종류 필터 — 손글씨 · 도형 · 이미지 칸. 켜진 칸만 올가미가 고르고, 켜진 칸이 하나뿐이면 그 칸을 눌러도 꺼지지 않는다(판정은
 * 명령 허브의 토글 함수).
 *
 * @param lassoKinds 켜진 칸.
 * @param onLassoKindToggled 칸을 눌렀다.
 */
@Composable
private fun LassoKindFilterSection(lassoKinds: Set<LassoKind>, onLassoKindToggled: (LassoKind) -> Unit) {
    Text(
        text = "올가미로 고를 종류",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LassoKind.entries.forEach { kind ->
            FilterChip(
                selected = kind in lassoKinds,
                onClick = { onLassoKindToggled(kind) },
                label = { Text(lassoKindLabel(kind)) }
            )
        }
    }
}

/** 올가미 종류 칸의 표시 이름. */
private fun lassoKindLabel(kind: LassoKind): String = when (kind) {
    LassoKind.HANDWRITING -> "손글씨"
    LassoKind.SHAPE -> "도형"
    LassoKind.IMAGE -> "이미지"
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
    TypenTheme {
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
    TypenTheme {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.pressurePen(color = PenColors.RED).withWidth(Pt(5f)),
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
    TypenTheme {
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
    TypenTheme(darkTheme = true) {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.highlighter(HighlighterColors.GREEN).withWidth(Pt(12f)),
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
    TypenTheme {
        DrawTab(
            currentInputMode = InputMode.TextInput,
            currentPenConfig = PenConfig.default().withColor(PenColors.BLUE).withWidth(Pt(3f)),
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
 * 지우개 선택 시 색상 팔레트가 숨겨지고, Section 3 이 크기 슬라이더(라벨 "크기 60pt" — 원의 지름)와 필압 반영
 * 스위치(꺼짐)를 보입니다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabEraserPreview() {
    TypenTheme {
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
    TypenTheme(darkTheme = true) {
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
