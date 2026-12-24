package com.starpiece.typen.presentation.formula

import android.content.res.AssetManager
import com.starpiece.typen.core.document.formula.FormulaDigests
import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.starpiece.typen.presentation.layout.FontResolver

/**
 * 수식 엔진 World 에 등록하는 폰트 바이트 — 수식 폰트와 수식 안 한글 · 문자열 텍스트용 본문 폰트.
 *
 * [fontDigest] 는 두 바이트열을 등록 순서(수식 · 본문)대로 이은 것의 SHA-256 이고, 조판 결과의 무효 판정 키에 실린다 — 저장된
 * 결과의 유효 판정도 같은 값([FormulaFontIdentity])으로 한다.
 */
interface FormulaFontSource : FormulaFontIdentity {
    val mathFontBytes: ByteArray
    val textFontBytes: ByteArray

    companion object {
        /** [FormulaFontSource.fontDigest] 의 정의 — 구현은 이 함수로 계산한다. */
        fun digestOf(mathFontBytes: ByteArray, textFontBytes: ByteArray): String =
            FormulaDigests.sha256Hex(mathFontBytes, textFontBytes)
    }
}

/**
 * 앱 자산의 수식 World 폰트 — 경로는 [FontResolver.ASSET_FORMULA_MATH] · [FontResolver.ASSET_NOTO_SANS_CJK_REGULAR] 뿐이다.
 * 바이트는 처음 쓸 때 한 번 읽는다.
 */
class FormulaFontAssets(private val assets: AssetManager) : FormulaFontSource {
    override val mathFontBytes: ByteArray by lazy { read(FontResolver.ASSET_FORMULA_MATH) }
    override val textFontBytes: ByteArray by lazy { read(FontResolver.ASSET_NOTO_SANS_CJK_REGULAR) }
    override val fontDigest: String by lazy { FormulaFontSource.digestOf(mathFontBytes, textFontBytes) }

    private fun read(path: String): ByteArray = assets.open(path).use { it.readBytes() }
}
