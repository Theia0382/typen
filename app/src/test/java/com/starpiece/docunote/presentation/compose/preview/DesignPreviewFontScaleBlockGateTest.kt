package com.starpiece.docunote.presentation.compose.preview

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DarkColorScheme
import com.starpiece.docunote.presentation.compose.theme.DocunoteShapes
import com.starpiece.docunote.presentation.compose.theme.LightColorScheme
import com.starpiece.docunote.presentation.compose.theme.buildDocunoteSansFontFamily
import com.starpiece.docunote.presentation.compose.theme.buildDocunoteTypography
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * (fs,ds) typescale 오버라이드 블록 emit 의 구조적 폐쇄(FS1)와 스팟 값 pin(FS2)을
 * 산출물 전수에서 검증한다.
 *
 * FS2 는 [DesignPreviewProfile.spToPx] 산식이 실제로 참조하는 원천 테이블에서 손계산한
 * 리터럴이라 forward-replica 등급이다 — 값 산식 자체의 정당성은 여기가 아니라
 * [DesignPreviewProfileFontScaleCrossCheckTest] (PX1, 공개 API 실행 대조)가 전담한다. 이
 * 테스트의 역할은 emit 배선 회귀 감지(어느 (f,d) 블록·어느 변수에 어느 값이 실렸는지)로
 * 한정한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DesignPreviewFontScaleBlockGateTest : BaseTest() {

    private val assetManager by lazy {
        ApplicationProvider.getApplicationContext<android.content.Context>().assets
    }

    private val sansFamily by lazy { buildDocunoteSansFontFamily(assetManager) }
    private val typography by lazy { buildDocunoteTypography(sansFamily) }

    private val lightColorTokens by lazy { DesignTokenReflector.reflectColorRoles(LightColorScheme) }
    private val darkColorTokens by lazy { DesignTokenReflector.reflectColorRoles(DarkColorScheme) }
    private val typeStyleTokens by lazy {
        DesignTokenReflector.reflectTypeStyles(typography, sansFamily, DesignPreviewHtmlGenerator.SANS_DISPLAY_NAME)
    }
    private val cornerTokens by lazy { DesignTokenReflector.reflectCornerRoles(DocunoteShapes) }

    private val generatedHtml by lazy {
        DesignPreviewHtmlGenerator.generate(
            lightColors = lightColorTokens,
            darkColors = darkColorTokens,
            typeStyles = typeStyleTokens,
            corners = cornerTokens,
            fontAssets = DesignPreviewFontEmbed.loadSubsetFonts()
        )
    }

    /**
     * (fs,ds) 블록 전체 매치 — 선택자 `body.viewer-fs-{F} .viewer-chrome .stage--ds-{D}`.
     * 셀렉터 형상 정의는 [CssTypescaleLineHeightParser.FS_BLOCK_REGEX] 단일 지점이 쥔다
     * (같은 리터럴을 재타이핑하면 정의가 이원화된다).
     */
    private val fsBlockRegex = CssTypescaleLineHeightParser.FS_BLOCK_REGEX

    // ===== FS1: (fs,ds) 블록 폐쇄 =====

    @Test
    fun `FS1 타입스케일 스타일이 정확히 15개 반사된다`() {
        // 30 선언(15 스타일 x size,line-height) 단언의 전제 — Typography 반사 결과가 15개가
        // 아니게 되면 이 단언이 먼저 RED 로 드러나야 FS1 실패 원인이 명확해진다.
        assertThat(typeStyleTokens.size).isEqualTo(15)
    }

    @Test
    fun `FS1 (fs,ds) typescale 오버라이드 블록이 정확히 45개, 셀렉터 형상과 30개 선언으로 폐쇄된다`() {
        val blocks = fsBlockRegex.findAll(generatedHtml).toList()
        assertThat(blocks).hasSize(45)

        val expectedFsTokens = DesignPreviewProfile.FONT_SCALES.map { Math.round(it * 100).toInt() }.toSet()
        val expectedDsTokens = DesignPreviewProfile.DISPLAY_PROFILES.map { it.densityDpi }.toSet()
        val seenPairs = mutableSetOf<Pair<Int, Int>>()

        for (block in blocks) {
            val fsToken = block.groupValues[1].toInt()
            val dsToken = block.groupValues[2].toInt()
            assertWithMessage("FS1 — 블록 셀렉터의 fs 토큰 $fsToken 이 지원 매트릭스 밖이다")
                .that(expectedFsTokens).contains(fsToken)
            assertWithMessage("FS1 — 블록 셀렉터의 ds 토큰 $dsToken 이 지원 매트릭스 밖이다")
                .that(expectedDsTokens).contains(dsToken)
            seenPairs += fsToken to dsToken

            val declarationCount = Regex("""--md-sys-typescale-[a-z0-9-]+-(?:size|line-height):""")
                .findAll(block.groupValues[3]).count()
            assertWithMessage("FS1 — (fs=$fsToken, ds=$dsToken) 블록의 선언 수가 30 이 아니다")
                .that(declarationCount).isEqualTo(30)
        }

        assertWithMessage("FS1 — (fs,ds) 조합이 45 개 고유 쌍으로 폐쇄되지 않는다(중복 emit 의심)")
            .that(seenPairs).hasSize(45)
    }

    // ===== FS2: 스팟 값 pin =====

    /** S1~S8 손계산 스팟 — [DesignPreviewProfile.spToPx] 원천 테이블 기반(forward-replica 등급). */
    private data class TypescaleSpot(
        val fontScaleToken: Int,
        val densityDpi: Int,
        val varSuffix: String,
        val declKind: String,
        val expectedPx: String
    )

    private val TYPESCALE_SPOTS = listOf(
        TypescaleSpot(100, 280, "title-small", "size", "24.50px"), // S1: 14 x 1.0 x 1.75
        TypescaleSpot(115, 280, "title-small", "size", "28.70px"), // S2: 테이블 14->16.4dp x 1.75
        // S3: 자연 라인박스(1.448 x fontSizeDp) — title-small(14sp) fs=1.15 fontSizeDp 16.4
        // (비선형 스케일) x 1.448 = 23.7472dp x 1.75 = 41.5576px → formatPx 41.56px.
        TypescaleSpot(115, 280, "title-small", "line-height", "41.56px"),
        TypescaleSpot(130, 280, "headline-small", "size", "46.20px"), // S4: 테이블 24->26.4dp x 1.75
        TypescaleSpot(200, 420, "body-large", "size", "73.50px"), // S5: 16sp t=0.5 보간 28dp x 2.625
        TypescaleSpot(80, 240, "label-large", "size", "16.80px"), // S6: 선형 14 x 0.8 x 1.5
        TypescaleSpot(108, 280, "title-small", "size", "26.74px"), // S7: identity<->1.15 lerp 15.28dp x 1.75
        TypescaleSpot(170, 320, "title-small", "size", "47.20px") // S8: 1.5<->1.8 lerp 23.6dp x 2.0
    )

    @Test
    fun `FS2 스팟 손계산 리터럴 8건이 해당 (f,d) 블록에 정확히 emit 된다`() {
        for (spot in TYPESCALE_SPOTS) {
            val blockRegex = Regex(
                """(?m)^body\.viewer-fs-${spot.fontScaleToken} \.viewer-chrome """ +
                    """\.stage--ds-${spot.densityDpi} \{([^}]*)}"""
            )
            val block = blockRegex.find(generatedHtml)?.groupValues?.get(1)
                ?: error(
                    "FS2 — fs=${spot.fontScaleToken} ds=${spot.densityDpi} 블록을 찾지 못했다"
                )
            val declRegex = Regex(
                """--md-sys-typescale-${spot.varSuffix}-${spot.declKind}:\s*([0-9.]+px);"""
            )
            val actual = declRegex.find(block)?.groupValues?.get(1)
                ?: error(
                    "FS2 — --md-sys-typescale-${spot.varSuffix}-${spot.declKind} 선언을 " +
                        "fs=${spot.fontScaleToken} ds=${spot.densityDpi} 블록에서 찾지 못했다"
                )
            assertWithMessage(
                "FS2 — fs=${spot.fontScaleToken} ds=${spot.densityDpi} " +
                    "${spot.varSuffix}-${spot.declKind} 값이 손계산 리터럴과 다르다"
            ).that(actual).isEqualTo(spot.expectedPx)
        }
    }
}
