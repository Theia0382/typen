package com.starpiece.docunote.presentation.compose.preview

import com.starpiece.docunote.presentation.layout.FontResolver
import java.io.File
import kotlin.math.abs

/**
 * 프리뷰 라인박스 모델이 쓰는 폰트 메트릭 값의 단일 원천(SSoT).
 *
 * 앱 내장 SANS_SERIF 폰트 자산(`FontResolver.ASSET_NOTO_SANS_CJK_REGULAR`/`_BOLD` — 두 자산
 * 참조의 SSoT)을 [SfntMetricsParser] 로 직접 파싱해 라인박스 비율을 파생한다. 손전사 리터럴을
 * 두지 않는다 — 값이 바뀌면(폰트 자산 교체) 파생값도 재파싱으로 자동 추종한다.
 */
object DesignPreviewFontMetrics {

    /** 앱 내장 SANS_SERIF Regular 자산의 파싱 메트릭. */
    val regular: SfntMetricsParser.SfntMetrics by lazy {
        parseAsset(FontResolver.ASSET_NOTO_SANS_CJK_REGULAR)
    }

    /** 앱 내장 SANS_SERIF Bold 자산의 파싱 메트릭. */
    val bold: SfntMetricsParser.SfntMetrics by lazy {
        parseAsset(FontResolver.ASSET_NOTO_SANS_CJK_BOLD)
    }

    /**
     * 자연 라인박스 비율 — `(ascender + |descender|) / unitsPerEm`.
     *
     * Regular 자산 파생이며, [regular]와 [bold] 의 hhea 가 동등하므로(가중치 축 불필요 —
     * [hheaTupleOf] 동등 게이트) 어느 웨이트에서 파생해도 값은 같다.
     */
    val LINE_BOX_RATIO: Double by lazy { lineBoxRatioOf(regular) }

    /**
     * 라인박스 비율 파생식 — 실 판정([LINE_BOX_RATIO])과 위장 자기검증이 공유하는 단일 구현이다.
     * 판정식을 호출부마다 복제하면 실 판정이 약해져도 자기검증이 GREEN 을 유지할 위험이 있다
     * ([hheaTupleOf] 와 동형 배치).
     */
    fun lineBoxRatioOf(metrics: SfntMetricsParser.SfntMetrics): Double =
        (metrics.ascender + abs(metrics.descender)).toDouble() / metrics.unitsPerEm

    /**
     * hhea·upm 동등 비교에 쓰는 필드 튜플 — 실 판정과 위장 자기검증이 공유하는 단일 구현이다.
     * 판정식을 호출부마다 복제하면 실 판정이 약해져도 자기검증이 GREEN 을 유지할 위험이 있다.
     */
    fun hheaTupleOf(metrics: SfntMetricsParser.SfntMetrics): List<Int> =
        listOf(metrics.unitsPerEm, metrics.ascender, metrics.descender, metrics.lineGap)

    private fun parseAsset(assetRelativePath: String): SfntMetricsParser.SfntMetrics {
        val file = File(DesignPreviewFontEmbed.findRepoRoot(), "$MAIN_ASSETS_DIR/$assetRelativePath")
        check(file.isFile) { "앱 내장 폰트 자산을 찾지 못했다: ${file.path}" }
        return SfntMetricsParser.parse(file.readBytes())
    }

    private const val MAIN_ASSETS_DIR = "app/src/main/assets"
}
