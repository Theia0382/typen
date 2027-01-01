package com.starpiece.typen.formula.adapter.typst.testing

import com.starpiece.typen.formula.adapter.typst.FormulaFontSource
import com.starpiece.typen.typography.adapter.android.FontResolver
import java.io.File

/**
 * 앱 자산의 수식 World 폰트를 파일에서 읽는다 — 실제 수식 엔진을 쓰는 순수 JVM 테스트가 함께 쓴다.
 *
 * 경로는 앱과 같은 [FontResolver] 상수이고, 자산 폴더는 빌드 설정이 시스템 속성 `typen.fontDir` 로 넘긴다.
 */
object HostFormulaFonts : FormulaFontSource {
    private val assets = File(System.getProperty("typen.fontDir")!!).parentFile
    override val mathFontBytes = File(assets, FontResolver.ASSET_FORMULA_MATH).readBytes()
    override val textFontBytes = File(assets, FontResolver.ASSET_NOTO_SANS_CJK_REGULAR).readBytes()
    override val fontDigest = FormulaFontSource.digestOf(mathFontBytes, textFontBytes)
}
