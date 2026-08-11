package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/** 선택 이중 링 — 표면색 간극 (색 원과 primary 외곽 링 사이). */
private val SelectionGapRingWidth = 2.dp

/** 선택 이중 링 — primary 외곽 링 두께. */
private val SelectionPrimaryRingWidth = 2.5.dp

/** 반투명 스와치 체커보드 타일 한 변 길이. */
private val CheckerboardTileSize = 6.dp

/**
 * ARGB Int → 8자리 대문자 hex 색 태그 (`colorButton-`/`colorSwatchVisual-`/`paletteColor-`
 * 접두의 공통 접미). 예: 검정 → `FF000000`.
 */
internal fun Int.toColorHexTag(): String =
    toUInt().toString(16).uppercase().padStart(8, '0')

/**
 * 색상 스와치 버튼 — 48dp 터치 슬롯 소유 ([ToolbarDimens.SwatchTouchSlot]).
 *
 * 호출자는 size 를 지정하지 않는다 — 슬롯 치수는 이 컴포넌트의 계약이다. 시각 원 지름은
 * [visualDiameter] (기본 [ToolbarDimens.SwatchVisualDiameter] = 36dp).
 *
 * **노드 구조**: 48dp 슬롯 노드 하나에 `selectable`·testTag·contentDescription 이 전부
 * 공존한다. 내부 36dp 시각 원은 별도 testTag(`colorSwatchVisual-{hex}`)를 갖는 비-selectable
 * 자식 노드다 — 시각 지름 전용 앱 테스트 가드의 lookup 앵커이며, `colorButton-` 접두 필터·
 * `Role.RadioButton` 계수 어느 쪽에도 걸리지 않는다.
 *
 * **시각 규칙**:
 * - 비선택: 시각 원 + 1dp outline (합성 후 luminance ≥ 0.8 이면 `onSurfaceVariant`, 그 외
 *   `outline`).
 * - 선택: 시각 원을 감싸는 이중 링 — [표면색 간극 2dp] ← [primary 외곽 2.5dp] (외경
 *   `visualDiameter + 9dp`, 기본 45dp ≤ 48dp 슬롯) + 중앙 체크 [ToolbarDimens.SwatchCheckIcon]
 *   (20dp).
 * - `alpha < 0xFF` 인 색은 시각 원 안에 6dp 타일 체커보드를 깐 뒤 색을 합성한다.
 *
 * @param color ARGB 색상 값 (Int 형식)
 * @param selected 선택 상태
 * @param onClick 클릭 콜백
 * @param modifier 위치·정렬 보조용 — size 전달 금지 (슬롯 치수는 이 컴포넌트의 계약)
 * @param visualDiameter 시각 원 지름
 * @param testTagPrefix 슬롯 노드 testTag 접두 — 인라인 프리셋은 기본값 `colorButton-`,
 *   팝업 그리드는 `paletteColor-` (동시 표시 시 hex 중복 태그 회피)
 */
@Composable
internal fun ColorButton(
    color: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visualDiameter: Dp = ToolbarDimens.SwatchVisualDiameter,
    testTagPrefix: String = "colorButton-",
) {
    val colorTag = color.toColorHexTag()

    Box(
        modifier = modifier
            .size(ToolbarDimens.SwatchTouchSlot)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag("$testTagPrefix$colorTag")
            .semantics { contentDescription = ColorNames.describe(color) },
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            val gapRingDiameter = visualDiameter + SelectionGapRingWidth * 2
            val outerRingDiameter = gapRingDiameter + SelectionPrimaryRingWidth * 2
            Box(
                Modifier
                    .size(outerRingDiameter)
                    .border(SelectionPrimaryRingWidth, MaterialTheme.colorScheme.primary, CircleShape)
            )
            Box(
                Modifier
                    .size(gapRingDiameter)
                    .border(SelectionGapRingWidth, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
        SwatchVisual(
            color = color,
            diameter = visualDiameter,
            drawOutline = !selected,
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = swatchCheckTint(color),
                modifier = Modifier.size(ToolbarDimens.SwatchCheckIcon)
            )
        }
    }
}

/**
 * 스와치 시각 원 primitive — [ColorButton] 의 선택 슬롯과 [ColorPaletteSelector] 트리거의
 * 현재색 원이 공유한다. `colorSwatchVisual-{hex}` testTag 를 자체 소유한다 (비-selectable).
 *
 * @param drawOutline 저대비 식별용 1dp outline 렌더 여부 — [ColorButton] 은 비선택 상태에서만
 *   `true` (선택 상태는 이중 링이 식별을 대신한다), 트리거는 selected 개념이 없어 항상 `true`.
 */
@Composable
internal fun SwatchVisual(
    color: Int,
    diameter: Dp,
    drawOutline: Boolean,
    modifier: Modifier = Modifier,
) {
    val composeColor = Color(color)
    val hasAlpha = ((color ushr 24) and 0xFF) < 0xFF
    val compositedOverWhite = composeColor.compositeOver(Color.White)
    val outlineColor = if (drawOutline) {
        if (compositedOverWhite.luminance() >= 0.8f) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.outline
        }
    } else {
        Color.Transparent
    }

    Box(
        modifier = modifier
            .size(diameter)
            .clip(CircleShape)
            .then(if (hasAlpha) Modifier.drawBehind { drawCheckerboardTiles() } else Modifier)
            .background(composeColor)
            .border(width = 1.dp, color = outlineColor, shape = CircleShape)
            .testTag("colorSwatchVisual-${color.toColorHexTag()}")
    )
}

/** White(밝은-배경 worst case, 테마 무관 결정론) 합성 기준 체크 아이콘 tint 판정 (P14-a). */
private fun swatchCheckTint(color: Int): Color =
    if (Color(color).compositeOver(Color.White).luminance() > 0.5f) Color.Black else Color.White

/** 6dp 타일 2색(White / 0xFFCCCCCC) 체커보드 — 반투명 스와치의 실배경 모사 (P14-c). */
private fun DrawScope.drawCheckerboardTiles() {
    val tile = CheckerboardTileSize.toPx()
    val light = Color.White
    val dark = Color(0xFFCCCCCC)
    var row = 0
    var y = 0f
    while (y < size.height) {
        var col = 0
        var x = 0f
        while (x < size.width) {
            drawRect(
                color = if ((row + col) % 2 == 0) light else dark,
                topLeft = Offset(x, y),
                size = Size(tile, tile)
            )
            x += tile
            col++
        }
        y += tile
        row++
    }
}

// ===== Previews =====

/**
 * Preview 1: 검정 색상 버튼 (선택됨) — 이중 링 + 체크
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonBlackSelectedPreview() {
    DocunoteTheme {
        ColorButton(
            color = PenColors.BLACK,
            selected = true,
            onClick = {}
        )
    }
}

/**
 * Preview 2: 검정 색상 버튼 (선택 안 됨) — 1dp outline
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonBlackUnselectedPreview() {
    DocunoteTheme {
        ColorButton(
            color = PenColors.BLACK,
            selected = false,
            onClick = {}
        )
    }
}

/**
 * Preview 3: 빨강 색상 버튼 (선택됨)
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonRedSelectedPreview() {
    DocunoteTheme {
        ColorButton(
            color = PenColors.RED,
            selected = true,
            onClick = {}
        )
    }
}

/**
 * Preview 4: 노랑 형광펜 색상 (선택됨) — 반투명(alpha=0x80) 체커보드 확인
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonYellowHighlighterPreview() {
    DocunoteTheme {
        ColorButton(
            color = 0x80FFFF00.toInt(),  // 반투명 노랑
            selected = true,
            onClick = {}
        )
    }
}

/**
 * Preview 5: Dark Theme (파랑 색상)
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        ColorButton(
            color = PenColors.BLUE,
            selected = true,
            onClick = {}
        )
    }
}
