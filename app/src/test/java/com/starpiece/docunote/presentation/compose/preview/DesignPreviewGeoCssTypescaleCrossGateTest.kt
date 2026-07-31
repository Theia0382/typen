package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * GEO(결정론 JS 기하 엔진 데이터 리터럴)와 CSS(커밋본 `-line-height` 변수 emit)가 같은
 * typescale 값을 정확히 같은 곱 순서로 실어 나르는지를 emit-emit 등호로 봉인한다 — 재유도가
 * 아니라 두 커밋 산출물 지점을 서로 대조할 뿐이므로, 어느 쪽 모델이 바뀌어도 정의가 흔들리지
 * 않는다(GEO=CSS 인 한 항상 GREEN).
 *
 * **우주 비대칭**: 커밋 CSS 는 `--md-sys-typescale-<role>-line-height` 를 15역할 emit 하지만
 * `GEO.typescale`([DesignPreviewGeometryEngineGenerator.typescaleLiteral])은
 * [DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP] 8역할만 갖는다(그 표에 없는 역할로
 * chrome 목업 행 높이를 계산하지 않기 때문). 따라서 이 게이트가 실제로 봉인하는 표면은
 * CSS 값 변경 표면 15역할×9fs×5ds=675셀 중 GEO 보유 8역할×9fs×5ds=360셀(약 53%)뿐이고,
 * 나머지 7역할×45조합=315셀은 대응 GEO emit 이 없어 이 게이트 밖에 남는다 — 그 잔여의 실
 * 소비처 확인은 별도 축(브라우저 재열람·목업 KDoc 등)이 담당한다.
 *
 * **곱 순서 SSoT** — 문자열 등호가 부동소수 최종 자리에서 흔들리지 않으려면 두 emit 경로와
 * 이 게이트의 재현식이 같은 곱 순서를 가져야 한다. 세 경로 모두 "dp 공간(160dpi 기준)에서
 * typescale 값을 먼저 얻고, 밀도 배율은 마지막에 1회만 곱한다": CSS fs 오버라이드 블록은
 * `naturalDp(role, fs) × profile.scalePxPerDp`, GEO emit 은 `naturalDp(role, fs)` 그대로,
 * 이 게이트는 파싱한 GEO dp 값에 `profile.scalePxPerDp` 를 곱해 재현한다 — 세 경로가 같은
 * `Double` 계산 순서를 지나므로 반올림 표기(`formatPx`, 소수 2자리)에서 ULP 이탈이 생기지
 * 않는다.
 *
 * **F-3 모델 하에서의 사전 면제** — 현재 GEO 값은 실기기 계측 곡선(`DeviceMeasuredTypescale`)
 * 에서, CSS 값은 [DesignPreviewProfile.spToPx] 공식 변환에서 파생된다. 두 원천은 sp=16(census
 * 앵커 자체)이거나 폰트 스케일이 선형 구간(비선형 활성화 밖)일 때만 항등이 보장되고, 그 밖
 * (sp≠16 인 역할 × 비선형 활성 fs)에서는 서로 다른 값을 낸다. 이 이원화는 이 게이트가 최초
 * 신설되는 시점의 알려진 상태([isKnownFrozenMismatch])로 명시 등재해 그 조합만 면제하고,
 * 그 밖의 어떤 불일치도 면제하지 않는다 — 이원화 해소 이후에는 면제 표가 공집합이 되어야
 * 하고, 그 소거는 이 게이트를 신설한 직후 확정 계획이다.
 */
class DesignPreviewGeoCssTypescaleCrossGateTest {

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }
    private val engineBlock: String by lazy { GeometryEngineBlockExtractor.extractEngineBlock(committedHtml) }

    // ===== 우주 비대칭 공시 =====

    @Test
    fun `우주 비대칭 공시 — CSS 는 line-height 를 15역할 emit 하고 GEO 는 8역할만 보유해 이 게이트는 675셀 중 360셀만 봉인한다`() {
        val cssRoles = ROLE_IN_LINE_HEIGHT_DECL_REGEX.findAll(committedHtml).map { it.groupValues[1] }.toSet()
        assertWithMessage("CSS -line-height emit 역할 집합이 15종이 아니다: $cssRoles").that(cssRoles).hasSize(15)

        val geoRoles = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.keys
        assertWithMessage("GEO.typescale 값 원천 ROLE_LINE_HEIGHT_SP 가 8역할이 아니다").that(geoRoles).hasSize(8)
        assertWithMessage("GEO 8역할이 CSS 15역할의 부분집합이 아니다 — 게이트 대상 역할이 CSS 밖에 있다")
            .that(cssRoles).containsAtLeastElementsIn(geoRoles)

        val rawOccurrences = ROLE_LINE_HEIGHT_TOKEN_REGEX.findAll(committedHtml).count()
        assertWithMessage(
            "--md-sys-typescale-*-line-height 원시 문자열 출현 총수가 1115 와 다르다 " +
                "(선언 690=:root 15+fs 오버라이드 45블록×15 + var() 소비 425 구성) — CSS 배선이 바뀌면 이 pin 도 재유도할 것"
        ).that(rawOccurrences).isEqualTo(1115)

        val totalSurface = cssRoles.size * DesignPreviewProfile.FONT_SCALES.size * DesignPreviewProfile.DISPLAY_PROFILES.size
        val sealedSurface = geoRoles.size * DesignPreviewProfile.FONT_SCALES.size * DesignPreviewProfile.DISPLAY_PROFILES.size
        assertWithMessage("CSS 값 변경 전체 표면이 675 셀이 아니다").that(totalSurface).isEqualTo(675)
        assertWithMessage("이 게이트가 실제 봉인하는 표면이 360 셀이 아니다").that(sealedSurface).isEqualTo(360)
    }

    // ===== 핵심 교차 대조 — GEO 8역할 × fs 9 × ds 5 = 360셀 =====

    @Test
    fun `GEO typescale 360셀 전건이 formatPx 곱 순서 SSoT 로 CSS fs 오버라이드 블록과 일치한다(F-3 이원화 사전 면제 등재)`() {
        val geoTypescale = parseGeoTypescale(engineBlock)
        assertWithMessage("GEO.typescale 파싱 역할 집합이 ROLE_LINE_HEIGHT_SP 8역할과 다르다")
            .that(geoTypescale.keys).isEqualTo(DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.keys)

        val cssBlocks = parseFontScaleBlocks(committedHtml)
        assertWithMessage("CSS fs 오버라이드 블록이 45개(fs 9 × ds 5)가 아니다").that(cssBlocks).hasSize(45)

        val result = crossGateResult(geoTypescale, cssBlocks)

        assertWithMessage(
            "면제 밖 GEO↔CSS 불일치 ${result.mismatches.size}건:\n${result.mismatches.take(10).joinToString("\n")}"
        ).that(result.mismatches).isEmpty()
        assertWithMessage("검사 셀 수가 정확 총량 pin(360=8역할×9fs×5ds) 과 다르다")
            .that(result.checkedCells).isEqualTo(360)
        assertWithMessage(
            "F-3 이원화 사전 면제 셀 수가 예측(150=sp≠16 인 5역할×비선형 fs 6토큰×5ds) 과 다르다 " +
                "— Stage 56(F-3 철회)이 이 면제를 소거하고 GREEN 전이를 관측한다"
        ).that(result.exemptCells).isEqualTo(150)
    }

    @Test
    fun `자기검증 RED — 면제 대상 밖 셀을 위조하면 crossGateResult 가 실제로 불일치를 잡는다`() {
        val geo = mapOf("body-medium" to List(9) { 20.0 }) // sp=16 항등 역할이 아니라 sp=20 역할 값 20.0 고정(선형 fs=1.0 앵커에서 항등)
        val fsToken = DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken()
        val ds = DesignPreviewProfile.BASE.densityDpi
        val goodCss = mapOf(FsBlockKey(fsToken, ds) to mapOf("body-medium" to (20.0 * DesignPreviewProfile.BASE.scalePxPerDp).formatPx()))
        val sanity = crossGateResult(geo, goodCss)
        assertWithMessage("사전조건 — 정상 값은 불일치가 없어야 한다").that(sanity.mismatches).isEmpty()

        val corruptedCss = mapOf(FsBlockKey(fsToken, ds) to mapOf("body-medium" to "999.99px"))
        val corrupted = crossGateResult(geo, corruptedCss)
        assertWithMessage("위조된 CSS 값에도 crossGateResult 가 불일치를 검출하지 못했다(자기검증 실패)")
            .that(corrupted.mismatches).isNotEmpty()
    }

    @Test
    fun `자기검증 RED — 면제 술어 밖 조합으로 위조하면 사전 면제로 흡수되지 않는다`() {
        // sp=16 항등 역할(label-medium)은 KNOWN_FROZEN_MISMATCH 대상이 아니다 — 이 역할에서
        // 불일치가 나면 면제로 흡수되지 않고 그대로 실패해야 한다.
        assertWithMessage("사전조건 — label-medium 은 sp=16 항등 역할(비면제 대상)이어야 한다")
            .that(DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue("label-medium")).isEqualTo(16.0)

        val fsToken = 200 // 비선형 활성 fs 토큰(면제 술어의 다른 축)
        val ds = DesignPreviewProfile.BASE.densityDpi
        val geo = mapOf("label-medium" to List(9) { 16.0 })
        val corruptedCss = mapOf(FsBlockKey(fsToken, ds) to mapOf("label-medium" to "999.99px"))

        val result = crossGateResult(geo, corruptedCss, fsIndexOverride = DesignPreviewProfile.FONT_SCALES.indexOf(2.0))
        assertWithMessage("label-medium 불일치가 면제로 흡수돼 검출되지 않았다(자기검증 실패)")
            .that(result.mismatches).isNotEmpty()
        assertWithMessage("label-medium 은 면제 대상이 아니므로 exemptCells 가 0이어야 한다")
            .that(result.exemptCells).isEqualTo(0)
    }

    // ===== `:root` 기본점 등호 pin — 8역할 =====

    @Test
    fun `root 기본점 line-height 8역할이 fs=100 ds=280 CSS 오버라이드 블록과 문자열 등호다`() {
        val rootValues = parseRootLineHeights(committedHtml)
        val cssBlocks = parseFontScaleBlocks(committedHtml)
        val baseKey = FsBlockKey(
            fsToken = DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken(),
            densityDpi = DesignPreviewProfile.BASE.densityDpi
        )
        val baseBlock = requireNotNull(cssBlocks[baseKey]) { ":root 대조 기준 fs=100/ds=280 블록을 찾지 못했다" }

        var checked = 0
        for (role in DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.keys) {
            val rootValue = requireNotNull(rootValues[role]) { ":root 블록에 역할 $role line-height 선언이 없다" }
            val baseValue = requireNotNull(baseBlock[role]) { "fs=100/ds=280 블록에 역할 $role line-height 선언이 없다" }
            assertWithMessage(":root[$role] 이 fs=100/ds=280 블록과 다르다 — 기본점 emit 이원화")
                .that(rootValue).isEqualTo(baseValue)
            checked++
        }
        assertWithMessage(":root 등호 pin 검사 수가 8건이 아니다").that(checked).isEqualTo(8)
    }

    @Test
    fun `자기검증 RED — root 값을 위조하면 root 대조가 실제로 잡는다`() {
        val forgedRoot = ":root {\n  --md-sys-typescale-body-medium-line-height: 999.99px;\n}\n"
        val forgedBase = "body.viewer-fs-100 .viewer-chrome .stage--ds-280 " +
            "{ --md-sys-typescale-body-medium-line-height: 28.00px; }"
        val forged = forgedRoot + forgedBase

        val rootValues = parseRootLineHeights(forged)
        val cssBlocks = parseFontScaleBlocks(forged)
        val baseBlock = requireNotNull(cssBlocks[FsBlockKey(100, 280)])
        assertWithMessage(":root 위조 값이 fs=100/ds=280 블록 값과 우연히 같으면 자기검증이 무의미하다")
            .that(rootValues.getValue("body-medium")).isNotEqualTo(baseBlock.getValue("body-medium"))
    }

    private companion object {

        /** `--md-sys-typescale-<role>-line-height` 선언(값 대입 지점)에서 role 명을 뽑는 정규식. */
        val ROLE_IN_LINE_HEIGHT_DECL_REGEX = Regex("""--md-sys-typescale-([a-z-]+)-line-height:""")

        /** `--md-sys-typescale-<role>-line-height` 원시 토큰(선언·`var()` 소비 전수) 정규식. */
        val ROLE_LINE_HEIGHT_TOKEN_REGEX = Regex("""--md-sys-typescale-[a-z-]+-line-height""")

        /**
         * `GEO.typescale` 리터럴 블록(`typescale: { "role":[v0,...,v8], ... },`)을 잘라 role별
         * 배열을 [Double.toString] 라운드트립 그대로 파싱한다 — 배열 원소는 `,` 로만 구분되고
         * 중괄호를 포함하지 않으므로, 블록 종료는 다음 줄의 `  },` 로 확정한다.
         */
        fun parseGeoTypescale(engineBlock: String): Map<String, List<Double>> {
            val blockStart = engineBlock.indexOf("typescale: {")
            check(blockStart >= 0) { "GEO.typescale 리터럴 블록 시작을 찾지 못했다" }
            val blockEnd = engineBlock.indexOf("\n  },", blockStart)
            check(blockEnd >= 0) { "GEO.typescale 리터럴 블록 종료를 찾지 못했다" }
            val body = engineBlock.substring(blockStart, blockEnd)

            val entries = Regex(""""([a-z-]+)":\[([^\]]*)]""").findAll(body)
                .associate { m -> m.groupValues[1] to m.groupValues[2].split(",").map { it.trim().toDouble() } }
            check(entries.isNotEmpty()) { "GEO.typescale 역할별 배열을 하나도 파싱하지 못했다" }
            return entries
        }

        /** `:root { ... }` 블록 안의 `-line-height` 선언을 (role → "N.NNpx") 로 파싱한다. */
        fun parseRootLineHeights(html: String): Map<String, String> {
            val start = html.indexOf(":root {")
            check(start >= 0) { ":root 블록 시작을 찾지 못했다" }
            val end = html.indexOf("\n}", start)
            check(end >= 0) { ":root 블록 종료를 찾지 못했다" }
            val body = html.substring(start, end)
            return Regex("""--md-sys-typescale-([a-z-]+)-line-height:\s*([0-9.]+px);""")
                .findAll(body)
                .associate { it.groupValues[1] to it.groupValues[2] }
        }

        /**
         * `body.viewer-fs-{F} .viewer-chrome .stage--ds-{D} { ... }` 블록 전수를 (fs,ds) →
         * (role → "N.NNpx") 로 파싱한다 — 블록 본문은 단순 변수 선언만 담아 중괄호 중첩이
         * 없으므로 `[^}]*` 로 안전하다([DesignPreviewFontScaleBlockGateTest] 의 fsBlockRegex 와
         * 동형 셀렉터 패턴).
         */
        fun parseFontScaleBlocks(html: String): Map<FsBlockKey, Map<String, String>> {
            val blockRegex = Regex("""(?m)^body\.viewer-fs-(\d+) \.viewer-chrome \.stage--ds-(\d+) \{([^}]*)}""")
            val varRegex = Regex("""--md-sys-typescale-([a-z-]+)-line-height:\s*([0-9.]+px);""")
            return blockRegex.findAll(html).associate { m ->
                val fsToken = m.groupValues[1].toInt()
                val densityDpi = m.groupValues[2].toInt()
                val vars = varRegex.findAll(m.groupValues[3]).associate { it.groupValues[1] to it.groupValues[2] }
                FsBlockKey(fsToken, densityDpi) to vars
            }
        }

        /**
         * F-3 모델 하에서 이 게이트 신설 시점에 알려진 유일한 불일치 원인 — sp≠16 인 역할(값
         * 원천 곡선이 sp=16 앵커에서만 공식 변환과 항등)과 비선형 활성 fs(선형 구간에서는 두
         * 원천이 `sp × fs` 로 자연 일치)의 교집합. 손목록이 아니라 실제 값 원천에서 구조적으로
         * 유도한다 — sp 값은 [DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP] 자체에서,
         * 비선형 여부는 CSS 가 실제로 호출하는 [FontScaleConverterFactory] 판정에서 얻는다.
         * F-3 가 철회되면(GEO 도 CSS 와 같은 공식 변환을 쓰게 되면) 이 집합의 교집합은 공집합이
         * 되어야 하고, 그 소거가 다음 Stage 의 산출물이다.
         */
        val NON_ANCHOR_SP_ROLES: Set<String> =
            DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.filterValues { it != 16.0 }.keys

        val NONLINEAR_FS_TOKENS: Set<Int> =
            DesignPreviewProfile.FONT_SCALES
                .filter { FontScaleConverterFactory.isNonLinearFontScalingActive(it.toFloat()) }
                .map { it.toFontScaleToken() }
                .toSet()

        fun isKnownFrozenMismatch(role: String, fsToken: Int): Boolean =
            role in NON_ANCHOR_SP_ROLES && fsToken in NONLINEAR_FS_TOKENS

        data class CrossGateResult(val checkedCells: Int, val exemptCells: Int, val mismatches: List<String>)

        /**
         * [geoTypescale]([role → dp 배열, [DesignPreviewProfile.FONT_SCALES] 순서])과
         * [cssBlocks]([FsBlockKey] → role → CSS 값 문자열)을 대조하는 판정 본체 — 실검사와
         * 자기검증이 공유하는 유일한 지점이다. [fsIndexOverride] 가 있으면 그 인덱스 하나만
         * 검사한다(자기검증에서 특정 fs 조합만 겨냥할 때 사용).
         */
        fun crossGateResult(
            geoTypescale: Map<String, List<Double>>,
            cssBlocks: Map<FsBlockKey, Map<String, String>>,
            fsIndexOverride: Int? = null
        ): CrossGateResult {
            val mismatches = mutableListOf<String>()
            var checkedCells = 0
            var exemptCells = 0

            for ((role, geoValues) in geoTypescale) {
                val fsIndices = fsIndexOverride?.let { listOf(it) } ?: geoValues.indices.toList()
                for (fsIndex in fsIndices) {
                    val geoDp = geoValues.getOrNull(fsIndex) ?: continue
                    val fsToken = DesignPreviewProfile.FONT_SCALES[fsIndex].toFontScaleToken()
                    for ((key, blockVars) in cssBlocks) {
                        if (key.fsToken != fsToken) continue
                        val cssValue = blockVars[role] ?: continue
                        checkedCells++
                        val profileScale = DesignPreviewProfile.DISPLAY_PROFILES
                            .single { it.densityDpi == key.densityDpi }.scalePxPerDp
                        val expected = (geoDp * profileScale).formatPx()
                        if (expected != cssValue) {
                            if (isKnownFrozenMismatch(role, fsToken)) {
                                exemptCells++
                            } else {
                                mismatches += "role=$role fsToken=$fsToken ds=${key.densityDpi} GEO=$expected CSS=$cssValue"
                            }
                        }
                    }
                }
            }
            return CrossGateResult(checkedCells, exemptCells, mismatches)
        }
    }

    private data class FsBlockKey(val fsToken: Int, val densityDpi: Int)
}
