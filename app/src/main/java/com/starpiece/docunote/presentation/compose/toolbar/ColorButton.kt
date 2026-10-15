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
 * ARGB Int → 8자리 대문자 hex 색 태그 ([SwatchTagScheme] 각 접두의 공통 접미).
 * 예: 검정 → `FF000000`.
 */
internal fun Int.toColorHexTag(): String =
    toUInt().toString(16).uppercase().padStart(8, '0')

/**
 * 스와치 태그 체계 — 슬롯 노드 접두와 시각 원 노드 접두를 **한 쌍으로** 묶는다.
 *
 * 인라인 프리셋 행과 팝업 그리드는 팝업이 열린 동안 동시 표시되므로 같은 색이 양쪽에 나타난다.
 * 접두가 갈라지지 않으면 `onNodeWithTag(hex)` 가 "Expected exactly 1 node but found 2" 로
 * 파손된다. 슬롯 접두만 갈라 두고 시각 원 접두를 공유하면 그 파손이 시각 원 축에서 그대로
 * 재현되므로, 두 접두를 개별 파라미터가 아니라 이 한 쌍으로 전달해 desync 를 구조로 막는다.
 *
 * [RECENT] 는 위 두 쌍과 달리 표면마다 다른 [ColorButton.tagQualifier] 를 접미에 더 끼워
 * 넣는다 — 최근 사용 색은 앱 전역 목록 하나를 여러 표면(펜·텍스트·선…)이 동시에 보여줄 수
 * 있어, 색만으로 태그를 가르면 두 표면이 같은 색을 최근 행에 띄울 때 태그가 중복된다.
 */
internal enum class SwatchTagScheme(val slotPrefix: String, val visualPrefix: String) {
    /** 인라인 프리셋 행 (표면당 1행). */
    INLINE("colorButton-", "colorSwatchVisual-"),

    /** 팝업 전체 팔레트 그리드 — 인라인과 동시 표시된다. */
    POPUP("paletteColor-", "paletteColorVisual-"),

    /** 팝업 안 최근 사용 색 행 — 표면 한정자([ColorButton.tagQualifier])와 함께 쓴다. */
    RECENT("recentColor-", "recentColorVisual-"),
}

/**
 * 색상 스와치 버튼 — 터치 슬롯 소유 (기본 48dp, [ToolbarDimens.SwatchTouchSlot]).
 *
 * 호출자는 size 를 지정하지 않는다 — 슬롯 치수는 이 컴포넌트의 계약이다. **예외**: [touchSlot]
 * 파라미터로 슬롯 자체를 바꿀 수 있다 — 팔레트 팝업의 최근 사용 색 행이 팝업 폭(216dp 콘텐츠)을
 * 그대로 유지한 채 6개를 한 행에 넣기 위해 36dp 슬롯을 쓰는 것이 유일한 소비처다. 이 예외를
 * 쓰는 호출부는 `modifier` 로 size 를 주지 않는 계약은 그대로 지킨다 — 슬롯 값 자체를 이
 * 파라미터로 바꿀 뿐이다. 시각 원 지름은 [visualDiameter] (기본
 * [ToolbarDimens.SwatchVisualDiameter] = 36dp).
 *
 * **노드 구조**: [touchSlot] 슬롯 노드 하나에 `selectable`·testTag·contentDescription 이 전부
 * 공존한다. 내부 시각 원(지름 [visualDiameter])은 별도 testTag([SwatchTagScheme.visualPrefix] +
 * hex, [tagQualifier] 가 있으면 그 사이에 끼운다)를 갖는 비-selectable 자식 노드다 — 시각 지름
 * 전용 앱 테스트 가드의 lookup 앵커이며, 슬롯 접두 필터·`Role.RadioButton` 계수 어느 쪽에도
 * 걸리지 않는다.
 *
 * **시각 규칙**:
 * - 비선택: 시각 원 + 1dp outline (합성 후 luminance ≥ 0.8 이면 `onSurfaceVariant`, 그 외
 *   `outline`).
 * - 선택: 시각 원을 감싸는 이중 링 — [표면색 간극 2dp] ← [primary 외곽 2.5dp] (외경
 *   `visualDiameter + 9dp`, 기본 45dp ≤ 48dp 슬롯) + 중앙 체크 [ToolbarDimens.SwatchCheckIcon]
 *   (20dp). 외경이 [touchSlot] 보다 크면 링 박스는 슬롯 크기로 잘린다(`size` 는 들어오는
 *   제약을 넘지 않는다) — 최근 사용 색 행(시각 원 28dp · 슬롯 36dp)은 외경 37dp 가 36dp 로
 *   잘려, 간극 링이 primary 링 안쪽 0.5dp 를 덮어 primary 링이 2dp 두께로 보인다. 링은 슬롯
 *   밖으로 번지지 않으므로 간격 0 으로 붙은 이웃 스와치와 겹치지 않는다.
 * - `alpha < 0xFF` 인 색은 시각 원 안에 6dp 타일 체커보드를 깐 뒤 색을 합성한다.
 *
 * @param color ARGB 색상 값 (Int 형식)
 * @param selected 선택 상태
 * @param onClick 클릭 콜백
 * @param modifier 위치·정렬 보조용 — size 전달 금지 (슬롯 치수는 이 컴포넌트의 계약)
 * @param visualDiameter 시각 원 지름
 * @param touchSlot 터치 슬롯 한 변 길이 — 기본 [ToolbarDimens.SwatchTouchSlot](48dp). 최근
 *   사용 색 행만 이 기본값을 넘겨 36dp 를 쓴다
 * @param tagScheme 슬롯·시각 원 testTag 접두 쌍 — 인라인 프리셋은 [SwatchTagScheme.INLINE],
 *   팝업 그리드는 [SwatchTagScheme.POPUP], 팝업 최근 행은 [SwatchTagScheme.RECENT] (동시 표시
 *   시 hex 중복 태그 회피)
 * @param tagQualifier 태그에 hex 앞에 끼워 넣을 한정자(예: 표면 식별자) — `null` 이면 접두 +
 *   hex 그대로([SwatchTagScheme.INLINE]·[SwatchTagScheme.POPUP] 는 항상 `null`).
 *   [SwatchTagScheme.RECENT] 는 표면마다 다른 값을 준다
 */
@Composable
internal fun ColorButton(
    color: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visualDiameter: Dp = ToolbarDimens.SwatchVisualDiameter,
    touchSlot: Dp = ToolbarDimens.SwatchTouchSlot,
    tagScheme: SwatchTagScheme = SwatchTagScheme.INLINE,
    tagQualifier: String? = null,
) {
    val colorTag = color.toColorHexTag()
    val taggedSuffix = if (tagQualifier != null) "$tagQualifier-$colorTag" else colorTag

    Box(
        modifier = modifier
            .size(touchSlot)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag("${tagScheme.slotPrefix}$taggedSuffix")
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
            tag = "${tagScheme.visualPrefix}$taggedSuffix",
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
 * 스와치 시각 원 primitive — [ColorButton] 의 선택 슬롯, [ColorPaletteSelector] 트리거의
 * 현재색 원, 팝업 커스텀 절의 미리보기 칩이 공유한다 (비-selectable).
 *
 * testTag 는 **호출자가 소유한다** — 이 primitive 는 자체 태그를 붙이지 않는다. 같은 색이
 * 인라인·팝업·트리거·미리보기에 동시 노출될 수 있어, 색에서 파생한 단일 태그를 내부에서
 * 하드코딩하면 중복 태그로 lookup 이 파손되기 때문이다 ([SwatchTagScheme] 참조).
 *
 * @param drawOutline 저대비 식별용 1dp outline 렌더 여부 — [ColorButton] 은 비선택 상태에서만
 *   `true` (선택 상태는 이중 링이 식별을 대신한다), 트리거는 selected 개념이 없어 항상 `true`.
 * @param tag 이 시각 원 노드의 testTag. `null` 이면 태그를 붙이지 않는다 (호출자가 [modifier]
 *   로 자기 태그를 이미 얹은 경우 — 1노드 1태그 유지)
 */
@Composable
internal fun SwatchVisual(
    color: Int,
    diameter: Dp,
    drawOutline: Boolean,
    modifier: Modifier = Modifier,
    tag: String? = null,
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
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
    )
}

/**
 * "정해진 색 없음" 시각 원 — 색상 팔레트 트리거가 혼합 상태(현재 색이 하나로 정해지지 않음,
 * ADR-0187)에서 [SwatchVisual] 대신 그린다. 표면색 원 + 1dp outline + 좌하→우상 대각선으로
 * "색이 하나가 아님" 을 나타낸다. 크기 · outline 두께는 [SwatchVisual] 과 같아 트리거 슬롯 배치가
 * 바뀌지 않는다.
 *
 * testTag 는 [SwatchVisual] 과 같이 호출자가 소유한다.
 *
 * @param diameter 원 지름.
 * @param tag 이 시각 원 노드의 testTag. `null` 이면 태그를 붙이지 않는다.
 */
@Composable
internal fun MixedSwatchVisual(
    diameter: Dp,
    modifier: Modifier = Modifier,
    tag: String? = null,
) {
    val slashColor = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .size(diameter)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .drawBehind {
                drawLine(
                    color = slashColor,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, 0f),
                    strokeWidth = MixedSlashStrokeWidth.toPx(),
                )
            }
            .border(width = 1.dp, color = MaterialTheme.colorScheme.outline, shape = CircleShape)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
    )
}

/** [MixedSwatchVisual] 대각선 두께. */
private val MixedSlashStrokeWidth = 1.5.dp

/**
 * White(밝은-배경 worst case, 테마 무관 결정론) 합성 기준 체크 아이콘 tint 판정.
 *
 * 반투명 색을 alpha 무시로 판정하면(= `Color(color).luminance()`) 실제 화면에서 밝게 보이는
 * 색이 어둡다고 판정돼 흰 체크가 흰 배경에 얹힌다. 합성 후 판정이 그 alpha-blind 오판을 막는다.
 * `internal` 가시성은 이 순수 판정의 회귀 가드(같은 모듈 test 소스셋)를 위한 것이다.
 */
internal fun swatchCheckTint(color: Int): Color =
    if (Color(color).compositeOver(Color.White).luminance() > 0.5f) Color.Black else Color.White

/** 6dp 타일 2색(White / 0xFFCCCCCC) 체커보드 — 반투명 스와치의 실배경 모사. */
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
