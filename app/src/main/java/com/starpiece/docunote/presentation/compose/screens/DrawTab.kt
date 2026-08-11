package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatColorFill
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
 * | Stylus / Eraser | InputMode / fingerAsPenEnabled 무관 — InkInputLayer 항상 처리 |
 * | Touch + Switch ON | fingerAsPenEnabled = true → InkInputLayer 처리 (Finger as Pen) |
 * | Touch + Switch OFF + InputMode.TextInput | fingerAsPenEnabled = false → TapToMoveCursorLayer 위임 |
 *
 * [InputMode] 자체는 이 Switch 의 영향을 받지 않는다. [InsertTab] / 기타 영역의
 * [currentInputMode] 활용 path 도 영향이 없다 — `onInputModeChanged` callback 은 Section 0
 * Switch 가 호출하지 않으나, ToolbarPanel cascading 정합 및 향후 InputMode toggle UI 재신설
 * 가능성을 위해 시그니처를 보존한다.
 *
 * @param currentInputMode 현재 입력 모드 (TextInput/HandwritingInput/ShapeDrawing) — Section 0
 *   Switch UI 에는 미반영 (Switch 는 [fingerAsPenEnabled] 와 결선). [InsertTab] 등 타 영역에서의
 *   활용을 위해 시그니처 보존.
 * @param currentPenConfig 현재 펜 설정 (PenType, 색상, 두께 표시용)
 * @param fingerAsPenEnabled Section 0 Switch 의 toggle state 표시용 —
 *   `true` 시 Switch checked. [com.starpiece.docunote.presentation.compose.editor.EditorScreen]
 *   의 rememberSaveable state 가 SSoT.
 * @param onInputModeChanged 입력 모드 변경 콜백 — Section 0 Switch 는 호출하지 않음 (Switch 는
 *   [onFingerAsPenEnabledChanged] 와 결선). ToolbarPanel cascading 정합을 위해 시그니처 보존.
 * @param onPenConfigChanged 펜 설정 변경 콜백
 * @param onFingerAsPenEnabledChanged Section 0 Switch 의 toggle 시 호출. 호출자
 *   ([com.starpiece.docunote.presentation.compose.editor.EditorScreen]) 가 rememberSaveable
 *   state 갱신을 책임진다.
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawTab(
    currentInputMode: InputMode,
    currentPenConfig: PenConfig,
    fingerAsPenEnabled: Boolean,
    onInputModeChanged: (InputMode) -> Unit,
    onPenConfigChanged: (PenConfig) -> Unit,
    onFingerAsPenEnabledChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    // onInputModeChanged 시그니처 보존: Section 0 Switch 는 이 콜백을 호출하지 않으나
    // ToolbarPanel cascading 정합을 위해 보존 — UnusedParameter warning 회피.
    @Suppress("UNUSED_EXPRESSION")
    onInputModeChanged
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
            // PEN 버튼 — 라벨 없이 아이콘 전용 (D4=A). 선택 상태와 무관하게 항상 같은 도구
            // 아이콘을 표시해 도구 정체가 유지된다 — [PenTypeSegmentIcon] 참고.
            SegmentedButton(
                selected = currentPenConfig.penType == PenType.PEN,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.PEN))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 4),
                icon = { PenTypeSegmentIcon(Icons.Default.Create, "일반 펜") },
                label = {}
            )

            // PRESSURE_PEN 버튼
            SegmentedButton(
                selected = currentPenConfig.penType == PenType.PRESSURE_PEN,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.PRESSURE_PEN))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 4),
                icon = { PenTypeSegmentIcon(Icons.Default.Brush, "압력 펜") },
                label = {}
            )

            // HIGHLIGHTER 버튼
            SegmentedButton(
                selected = currentPenConfig.penType == PenType.HIGHLIGHTER,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.HIGHLIGHTER))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 4),
                icon = { PenTypeSegmentIcon(Icons.Default.FormatColorFill, "형광펜") },
                label = {}
            )

            // ERASER 버튼
            SegmentedButton(
                selected = currentPenConfig.penType == PenType.ERASER,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.ERASER))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 3, count = 4),
                icon = { PenTypeSegmentIcon(Icons.Default.Delete, "지우개") },
                label = {}
            )
        }

        // ===== Section 2: 색상 선택 (지우개 제외) =====
        if (currentPenConfig.penType != PenType.ERASER) {
            Text(
                text = "색상",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 조건부 팔레트 선택 + 커스텀 알파 — 호출부 잔류 게이트 (D8=C, §2.3.2)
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
                    text = "${currentPenConfig.baseWidth.toInt()}pt",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Slider(
                value = currentPenConfig.baseWidth,
                onValueChange = { newWidth ->
                    onPenConfigChanged(currentPenConfig.withWidth(newWidth))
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
 * 펜 타입 Segmented 버튼의 아이콘 슬롯 — 선택 여부와 무관하게 항상 같은 도구 아이콘을
 * 고정폭([SegmentedButtonDefaults.IconSize] = 18dp)으로 그린다.
 *
 * # 라이브러리 우회 근거
 *
 * 라벨을 비운(icon-only) 조합에서 `SegmentedButtonDefaults.Icon` 을 쓰면 내부 위치 오프셋
 * 애니메이션이 수렴하지 못해 Robolectric 이 idle 을 영원히 기다린다. 격리 실험에서 확인된
 * 트리거는 **라벨이 빈 상태에서 아이콘 실측 폭이 라이브러리 기대 폭(`IconSize`)과 어긋나는
 * 것**이며, `activeContent` 를 명시했는지 여부와는 독립이다 — `activeContent` 없이 순수
 * `Icon` 을 직결한 조합도 동일하게 재현됐다. 이 헬퍼처럼 아이콘을 `IconSize` 고정폭 `Box` 로
 * 감싸면 오프셋이 즉시 수렴한다.
 *
 * 활성/비활성 콘텐츠가 애초에 동일하므로 `SegmentedButtonDefaults.Icon` 의 crossfade
 * 애니메이션 자체가 불필요하다 — 선택에 따른 시각 차이(색·굵기)는 `SegmentedButton` 의
 * `colors`/`selected` 가 이미 담당한다. 접근성 계약(도구별 contentDescription)은 이 슬롯이
 * 그대로 보유하므로 라벨 삭제로 낭독 신호가 사라지지 않는다.
 *
 * # 치수 귀결
 *
 * 이 고정폭 래핑으로 도구 아이콘의 실 렌더 지름은 벡터 intrinsic 24dp 가 아니라 18dp 다.
 * 라벨 삭제 후 아이콘이 유일한 시각 식별자이므로, 이 축소가 실사용 식별에 충분한지는
 * 실기기 2점(fs 1.0/1.15) 판정 대상이다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PenTypeSegmentIcon(icon: ImageVector, contentDescription: String) {
    Box(modifier = Modifier.size(SegmentedButtonDefaults.IconSize)) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

// ===== Previews =====

/**
 * Preview 1: PEN 모드 (검정, 2pt) - HandwritingInput 모드
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabPenPreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.HandwritingInput,
            currentPenConfig = PenConfig.default(),  // PEN 타입
            fingerAsPenEnabled = true,
            onInputModeChanged = {},
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {}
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
            onInputModeChanged = {},
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {}
        )
    }
}

/**
 * Preview 3: HIGHLIGHTER 모드 (노랑, 10pt) - HandwritingInput 모드
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabHighlighterPreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.HandwritingInput,
            currentPenConfig = PenConfig.highlighter(HighlighterColors.YELLOW),
            fingerAsPenEnabled = true,
            onInputModeChanged = {},
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {}
        )
    }
}

/**
 * Preview 4: HIGHLIGHTER 모드 (초록, 12pt) - Dark Theme - HandwritingInput 모드
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        DrawTab(
            currentInputMode = InputMode.HandwritingInput,
            currentPenConfig = PenConfig.highlighter(HighlighterColors.GREEN).withWidth(12f),
            fingerAsPenEnabled = true,
            onInputModeChanged = {},
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {}
        )
    }
}

/**
 * Preview 5: PEN 모드 (파랑, 3pt) - HandwritingInput 모드
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabBluePreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.HandwritingInput,
            currentPenConfig = PenConfig.default().withColor(PenColors.BLUE).withWidth(3f),
            fingerAsPenEnabled = true,
            onInputModeChanged = {},
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {}
        )
    }
}

/**
 * Preview 6: ERASER 모드 - HandwritingInput 모드
 *
 * 지우개 선택 시 색상 팔레트와 두께 조절이 숨겨집니다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, widthDp = 320, heightDp = 640)
@Composable
fun DrawTabEraserPreview() {
    DocunoteTheme {
        DrawTab(
            currentInputMode = InputMode.HandwritingInput,
            currentPenConfig = PenConfig.eraser(),
            fingerAsPenEnabled = true,
            onInputModeChanged = {},
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {}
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
            currentInputMode = InputMode.HandwritingInput,
            currentPenConfig = PenConfig.eraser(),
            fingerAsPenEnabled = true,
            onInputModeChanged = {},
            onPenConfigChanged = {},
            onFingerAsPenEnabledChanged = {}
        )
    }
}
