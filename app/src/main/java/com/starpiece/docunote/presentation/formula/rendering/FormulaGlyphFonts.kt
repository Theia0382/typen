package com.starpiece.docunote.presentation.formula.rendering

import android.content.res.AssetManager
import android.graphics.fonts.Font
import com.starpiece.docunote.domain.formula.FormulaFont
import com.starpiece.docunote.presentation.layout.FontResolver

/**
 * 수식 글리프를 그리는 폰트 — 조판 결과의 [FormulaFont] 를 자산 파일의 [Font] 로 바꾸는 유일한 대응.
 *
 * 수식 엔진에 등록한 폰트와 같은 자산 파일([FontResolver.ASSET_FORMULA_MATH] · [FontResolver.ASSET_NOTO_SANS_CJK_REGULAR])에서
 * 만든다 — 같은 바이트여야 조판 결과의 글리프 ID 가 그 폰트의 글리프를 가리킨다. 폰트는 처음 쓸 때 한 번 만든다.
 */
class FormulaGlyphFonts(private val assets: AssetManager) {
    private val math: Font by lazy { Font.Builder(assets, FontResolver.ASSET_FORMULA_MATH).build() }
    private val text: Font by lazy { Font.Builder(assets, FontResolver.ASSET_NOTO_SANS_CJK_REGULAR).build() }

    /** [font] 를 그리는 [Font]. */
    fun fontOf(font: FormulaFont): Font = when (font) {
        FormulaFont.MATH -> math
        FormulaFont.TEXT -> text
    }
}
