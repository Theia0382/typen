package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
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
 * Phase 2 Stage 2: UI Shell 마이그레이션
 * Phase 3 Stage 8: DrawTab UI 완성 (펜 타입, 색상, 두께, Stylus-only)
 * DOCUNOTE-87 Stage 7: 입력 모드 전환 스위치 추가
 * DOCUNOTE-51 Stage 3: 지우개 버튼 추가
 * DOCUNOTE-158 Iteration 6 Stage 4: Section 0 Switch — fingerAsPenEnabled 전환
 *   (D_ITER6-3 = A + D_ITER6-8 = A + UDQ_ITER6-7 = A)
 *
 * 책임:
 * - 손글씨 입력 모드 (Finger as Pen) Switch (Iteration 6 Stage 4 — fingerAsPenEnabled 전환)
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
 * # DOCUNOTE-158 Iteration 6 Stage 4 — Section 0 Switch 시맨틱 변경
 *   (D_ITER6-3 = A + D_ITER6-8 = A + UDQ_ITER6-7 = A)
 *
 * 기존 (DOCUNOTE-87 Stage 7) — Section 0 Switch 가 [InputMode] 토글 (TextInput ↔
 * HandwritingInput) 의 alias 였다. Iteration 6 Stage 4 영역에서 본 Switch 는 신규 state
 * [fingerAsPenEnabled] 로 redirect 되었다 — Reworked Investigation 의 Product Semantics 정합:
 *
 * | 입력 | 처리 |
 * |------|------|
 * | Stylus / Eraser | InputMode / fingerAsPenEnabled 무관 — InkInputLayer 항상 처리 |
 * | Touch + Switch ON | fingerAsPenEnabled = true → InkInputLayer 처리 (Finger as Pen) |
 * | Touch + Switch OFF + InputMode.TextInput | fingerAsPenEnabled = false → TapToMoveCursorLayer 위임 |
 *
 * [InputMode] 자체는 본 Switch 변경의 영향 외 — Iteration 5 까지의 InputMode 산출 보존
 * (UDQ_ITER6-7 = A 정합). [InsertTab] / 기타 영역의 [currentInputMode] 활용 path 는 변경 0 —
 * `onInputModeChanged` callback 은 본 Stage 4 영역에서는 Switch 가 더 이상 호출하지 않으나 시그니처
 * 보존 (ToolbarPanel cascading 정합 + 향후 InputMode toggle UI 영역 재신설 가능성).
 *
 * @param currentInputMode 현재 입력 모드 (TextInput/HandwritingInput/ShapeDrawing) — 본 Stage 4
 *   영역에서 Switch UI 변경에 미반영 (Switch 는 [fingerAsPenEnabled] 와 결선). [InsertTab] 등
 *   타 영역에서 활용을 위해 시그니처 보존.
 * @param currentPenConfig 현재 펜 설정 (PenType, 색상, 두께 표시용)
 * @param fingerAsPenEnabled DOCUNOTE-158 Iteration 6 Stage 4 신설 (D_ITER6-3 = A +
 *   D_ITER6-8 = A + UDQ_ITER6-7 = A 정합). Section 0 Switch 의 toggle state 표시용 —
 *   `true` 시 Switch checked. [com.starpiece.docunote.presentation.compose.editor.EditorScreen]
 *   의 rememberSaveable state 가 SSoT.
 * @param onInputModeChanged 입력 모드 변경 콜백 — 본 Stage 4 영역에서 Section 0 Switch 가 더 이상
 *   호출하지 않음 (Switch 는 [onFingerAsPenEnabledChanged] 와 결선). ToolbarPanel cascading
 *   정합을 위해 시그니처 보존.
 * @param onPenConfigChanged 펜 설정 변경 콜백
 * @param onFingerAsPenEnabledChanged DOCUNOTE-158 Iteration 6 Stage 4 신설 (D_ITER6-3 = A +
 *   D_ITER6-8 = A + UDQ_ITER6-7 = A 정합). Section 0 Switch 의 toggle 시 호출. 호출자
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
    // DOCUNOTE-158 Iteration 6 Stage 4 — onInputModeChanged 시그니처 보존 (UDQ_ITER6-7 = A 정합).
    //   본 Stage 4 영역에서 Section 0 Switch 가 더 이상 호출하지 않으나 ToolbarPanel cascading
    //   정합을 위해 시그니처 보존 — UnusedParameter warning 회피.
    @Suppress("UNUSED_EXPRESSION")
    onInputModeChanged
    // DOCUNOTE-158 Iteration 6 Stage 4 — currentInputMode 시그니처 보존. Section 0 Switch UI 의
    //   value binding 이 fingerAsPenEnabled 로 redirect 되어 본 인자는 본 Composable 안에서 직접
    //   사용 0. ToolbarPanel cascading 정합 + InsertTab / 기타 영역의 활용 path 정합을 위해 보존.
    @Suppress("UNUSED_EXPRESSION")
    currentInputMode
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ===== Section 0: 손글씨 입력 모드 (Finger as Pen) Switch =====
        //   DOCUNOTE-87 Stage 7: 입력 모드 전환 스위치 신설 (InputMode toggle).
        //   DOCUNOTE-158 Iteration 6 Stage 4: fingerAsPenEnabled 로 redirect (D_ITER6-3 = A +
        //     D_ITER6-8 = A + UDQ_ITER6-7 = A 정합). InputMode 보존 — Switch 는 별도 state 와 결선.
        Text(
            text = "손글씨 입력 모드",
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
                                "[DOCUNOTE-158 Iter6 Stage4] fingerAsPenEnabled toggled: " +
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
                    text = "손가락으로 손글씨 입력",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "활성화 시 손가락 터치도 손글씨로 처리 (스타일러스는 항상 손글씨)",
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
            // PEN 버튼
            SegmentedButton(
                selected = currentPenConfig.penType == PenType.PEN,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.PEN))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 4),
                icon = {
                    SegmentedButtonDefaults.Icon(active = currentPenConfig.penType == PenType.PEN) {
                        Icon(
                            imageVector = Icons.Default.Create,
                            contentDescription = "일반 펜",
                            modifier = Modifier
                        )
                    }
                }
            ) {
                Text("펜")
            }

            // PRESSURE_PEN 버튼
            SegmentedButton(
                selected = currentPenConfig.penType == PenType.PRESSURE_PEN,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.PRESSURE_PEN))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 4),
                icon = {
                    SegmentedButtonDefaults.Icon(active = currentPenConfig.penType == PenType.PRESSURE_PEN) {
                        Icon(
                            imageVector = Icons.Default.Brush,
                            contentDescription = "압력 펜",
                            modifier = Modifier
                        )
                    }
                }
            ) {
                Text("압력 펜")
            }

            // HIGHLIGHTER 버튼
            SegmentedButton(
                selected = currentPenConfig.penType == PenType.HIGHLIGHTER,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.HIGHLIGHTER))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 4),
                icon = {
                    SegmentedButtonDefaults.Icon(active = currentPenConfig.penType == PenType.HIGHLIGHTER) {
                        Icon(
                            imageVector = Icons.Default.FormatColorFill,
                            contentDescription = "형광펜",
                            modifier = Modifier
                        )
                    }
                }
            ) {
                Text("형광펜")
            }

            // ERASER 버튼
            SegmentedButton(
                selected = currentPenConfig.penType == PenType.ERASER,
                onClick = {
                    onPenConfigChanged(currentPenConfig.withPenType(PenType.ERASER))
                },
                shape = SegmentedButtonDefaults.itemShape(index = 3, count = 4),
                icon = {
                    SegmentedButtonDefaults.Icon(active = currentPenConfig.penType == PenType.ERASER) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "지우개",
                            modifier = Modifier
                        )
                    }
                }
            ) {
                Text("지우개")
            }
        }

        // ===== Section 2: 색상 선택 (지우개 제외) =====
        if (currentPenConfig.penType != PenType.ERASER) {
            Text(
                text = "색상",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 조건부 팔레트 선택
            val colorPalette = when (currentPenConfig.penType) {
                PenType.HIGHLIGHTER -> HighlighterColors.ALL
                else -> PenColors.ALL  // PEN, PRESSURE_PEN
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                colorPalette.forEach { color ->
                    ColorButton(
                        color = color,
                        selected = currentPenConfig.color == color,
                        onClick = {
                            onPenConfigChanged(currentPenConfig.withColor(color))
                        }
                    )
                }
            }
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
                onCheckedChange = { /* TODO: Phase 4+ 구현 */ },
                enabled = false  // 현재 기능 미구현
            )
        }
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
