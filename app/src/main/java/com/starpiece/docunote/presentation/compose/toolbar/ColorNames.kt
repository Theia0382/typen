package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.graphics.toArgb
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenColors

/**
 * ARGB Int → 한국어 색 이름. 팔레트 5집합([PenColors.ALL] · [HighlighterColors.ALL] ·
 * [TextColors.palette] flatten · [ShapeColors.LINE_PALETTE] · [ShapeColors.FILL_PALETTE]) 전
 * 색을 커버한다 ([ColorNamesTest] 의 전수 테스트가 drift 를 가드한다).
 *
 * 값이 다른 동명색(예: [PenColors.BLUE] 0xFF0066CC vs [TextColors.Blue] 0xFF1976D2)은 서로
 * 다른 키로 등재되지만 같은 한국어 이름으로 수렴한다 — 이원 값은 D10=A 로 존속하므로 이름
 * 층에서만 흡수한다.
 */
internal object ColorNames {

    private val FillPaletteNames = listOf("흰색", "연한 파랑", "연한 빨강", "연한 초록", "연한 주황")

    private val names: Map<Int, String> = buildMap {
        put(PenColors.BLACK, "검정")
        put(PenColors.BLUE, "파랑")
        put(PenColors.RED, "빨강")
        put(PenColors.GREEN, "초록")
        put(PenColors.PURPLE, "보라")

        put(HighlighterColors.YELLOW, "노랑")
        put(HighlighterColors.GREEN, "초록")
        put(HighlighterColors.PINK, "분홍")
        put(HighlighterColors.ORANGE, "주황")
        put(HighlighterColors.BLUE, "파랑")
        put(HighlighterColors.PURPLE, "보라")

        put(TextColors.Black.toArgb(), "검정")
        put(TextColors.DarkGray.toArgb(), "진회색")
        put(TextColors.Gray.toArgb(), "회색")
        put(TextColors.LightGray.toArgb(), "밝은 회색")
        put(TextColors.Red.toArgb(), "빨강")
        put(TextColors.Orange.toArgb(), "주황")
        put(TextColors.Yellow.toArgb(), "노랑")
        put(TextColors.Brown.toArgb(), "갈색")
        put(TextColors.Blue.toArgb(), "파랑")
        put(TextColors.Cyan.toArgb(), "청록")
        put(TextColors.Green.toArgb(), "초록")
        put(TextColors.Purple.toArgb(), "보라")

        put(ShapeColors.BLACK, "검정")
        put(ShapeColors.BLUE, "파랑")
        put(ShapeColors.RED, "빨강")
        put(ShapeColors.GREEN, "초록")
        put(ShapeColors.ORANGE, "주황")

        ShapeColors.FILL_PALETTE.forEachIndexed { index, argb ->
            put(argb, FillPaletteNames[index])
        }
    }

    /** 등재된 한국어 이름, 미등재 색은 `null`. */
    fun of(argb: Int): String? = names[argb]

    /** 등재 색은 [of] 이름, 미등재 색은 `"사용자 지정 색 #RRGGBB"` 폴백 (RGB 6자리, alpha 제외). */
    fun describe(argb: Int): String = of(argb) ?: run {
        val rgb = argb and 0x00FFFFFF
        "사용자 지정 색 #%06X".format(rgb)
    }
}
