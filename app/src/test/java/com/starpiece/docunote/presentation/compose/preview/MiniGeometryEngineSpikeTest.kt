package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.math.max
import org.junit.Test
import org.mozilla.javascript.Context
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject

/**
 * 미니 행 모델 파라미터 — 대표 3종(스위치 행 cursor 체인 / 드롭다운 min-height 클램프 /
 * Library 빈 상태 centered block)의 고정 치수(dp)만 담는다. 성장분(텍스트 line-height)은
 * [DesignPreviewProfile.spToPx] 가 fs 에 따라 별도로 산출한다.
 */
private object MiniRowParams {
    // ① switchRow — 내부 제목/설명 사이 수직 패딩, 트랙 최소 터치 슬롯.
    const val SWITCH_VPAD_DP = 8.0
    const val SWITCH_MIN_H_DP = 48.0

    // ② dropdown — `TextFieldDefaults.MinHeight` 토큰, 상하 콘텐츠 패딩.
    const val DROPDOWN_MIN_H_DP = 56.0
    const val DROPDOWN_PADDING_DP = 16.0

    // ③ centeredBlock — 아이콘 크기, 아이콘-제목/제목-부제 간격.
    const val ICON_SIZE_DP = 80.0
    const val ICON_TITLE_GAP_DP = 16.0
    const val TITLE_SUBTITLE_GAP_DP = 8.0
}

/**
 * S2 spike — 대표 행 3종의 미니 행 모델을 두 독립 실행기(JVM Kotlin 참조 기하 / Rhino 로
 * 평가하는 미니 JS 엔진)로 각각 산출해 45조합(fs 9 × ds 5) 전수 double 동등(tolerance 0)을
 * 확인하고, 미니 엔진 텍스트에 ES5 서브셋 allowlist 스캔 프로토타입을 적용한다.
 *
 * 이 시점에는 결정론 기하 엔진이 아직 산출물에 emit 되지 않으므로, 미니 엔진 JS 텍스트는 이
 * 파일의 문자열 상수로만 존재한다. 그 안의 `MINI_GEO.lh` 표는 [DesignPreviewProfile.spToPx]
 * 를 호출해 얻은 dp 값(bodyMedium 20sp / bodySmall 16sp / bodyLarge 24sp / headlineSmall
 * 32sp lineHeight)을 클래스 초기화 시점에 그대로 직렬화한 것이다 — JS 는 그 표를 읽어
 * 클램프·센터링 산술만 수행할 뿐, sp→dp 비선형 변환 자체를 재구현하지 않는다.
 *
 * Kotlin 참조 함수는 같은 표를 다시 계산해 얻는 것이 아니라 [DesignPreviewProfile.spToPx] 를
 * 매 조합마다 독립적으로 재호출한다 — 두 실행기가 동일 산술 연산 순서(가산·곱·`max`)로
 * 같은 원천 double 을 결합했을 때 IEEE754 상 정확히 같은 결과를 내는지가 이 스파이크의 실
 * 확인 대상이다.
 */
class MiniGeometryEngineSpikeTest {

    /** 밀도 160(배율 정확히 1.0)의 가상 프로파일 — sp→dp 순수 변환값만 얻기 위한 도구. */
    private val dpOnlyProfile = DesignPreviewDisplayProfile(160)

    private fun lineHeightDp(sp: Double, fontScale: Double): Double =
        DesignPreviewProfile.spToPx(sp, fontScale, dpOnlyProfile)

    // ===== Kotlin 참조 기하 (fs-파라메트릭, 매 호출마다 spToPx 독립 재산출) =====

    private fun referenceSwitchRowHeightDp(fs: Double): Double {
        val titleH = lineHeightDp(20.0, fs) // bodyMedium lineHeight
        val subtitleH = lineHeightDp(16.0, fs) // bodySmall lineHeight
        return max(MiniRowParams.SWITCH_MIN_H_DP, titleH + subtitleH + 2 * MiniRowParams.SWITCH_VPAD_DP)
    }

    private fun referenceDropdownHeightDp(fs: Double): Double {
        val textH = lineHeightDp(24.0, fs) // bodyLarge lineHeight
        return max(MiniRowParams.DROPDOWN_MIN_H_DP, textH + MiniRowParams.DROPDOWN_PADDING_DP)
    }

    private fun referenceLibraryBlockTopDp(fs: Double, centerYDp: Double): Double {
        val titleH = lineHeightDp(32.0, fs) // headlineSmall lineHeight
        val subtitleH = lineHeightDp(20.0, fs) // bodyMedium lineHeight
        val total = MiniRowParams.ICON_SIZE_DP + MiniRowParams.ICON_TITLE_GAP_DP + titleH +
            MiniRowParams.TITLE_SUBTITLE_GAP_DP + subtitleH
        return centerYDp - total / 2.0
    }

    // ===== 미니 GEO 데이터 + 엔진 JS 텍스트 =====

    /** [values] 를 라운드트립 정확 표기(`Double.toString()`)로 JS 배열 리터럴 텍스트로 만든다. */
    private fun jsDoubleArray(values: List<Double>): String =
        values.joinToString(prefix = "[", postfix = "]") { it.toString() }

    private val fsTokens: List<Int> = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }

    /** role → lineHeight sp — 실 chrome 목업이 쓰는 typescale 토큰과 동일한 sp 값. */
    private val roleLineHeightSp = mapOf(
        "body-medium" to 20.0,
        "body-small" to 16.0,
        "body-large" to 24.0,
        "headline-small" to 32.0
    )

    private val lhTableLiteral: String = roleLineHeightSp.entries.joinToString(",\n    ") { (role, sp) ->
        val values = DesignPreviewProfile.FONT_SCALES.map { fs -> lineHeightDp(sp, fs) }
        "\"$role\": ${jsDoubleArray(values)}"
    }

    /**
     * 미니 엔진 텍스트 — ES5 `function(){}` 작법만 사용한다. `compute(fsToken, s, centerYDp)` 는
     * DOM 무접촉 순수 함수다: `MINI_GEO` 만 입력으로 받아 3종 대표 행의 px 값을 산출한다.
     */
    private val engineScript: String = """
        var MINI_GEO = {
          fsTokens: ${jsIntArray(fsTokens)},
          params: {
            switchVpad: ${MiniRowParams.SWITCH_VPAD_DP},
            switchMinH: ${MiniRowParams.SWITCH_MIN_H_DP},
            dropdownMinH: ${MiniRowParams.DROPDOWN_MIN_H_DP},
            dropdownPadding: ${MiniRowParams.DROPDOWN_PADDING_DP},
            iconSize: ${MiniRowParams.ICON_SIZE_DP},
            iconTitleGap: ${MiniRowParams.ICON_TITLE_GAP_DP},
            titleSubtitleGap: ${MiniRowParams.TITLE_SUBTITLE_GAP_DP}
          },
          lh: {
            $lhTableLiteral
          }
        };

        var DocunoteMiniGeometryEngine = (function () {
          function idx(fsToken) {
            for (var i = 0; i < MINI_GEO.fsTokens.length; i++) {
              if (MINI_GEO.fsTokens[i] === fsToken) { return i; }
            }
            return -1;
          }

          function compute(fsToken, s, centerYDp) {
            var i = idx(fsToken);

            var switchTitleH = MINI_GEO.lh["body-medium"][i];
            var switchSubtitleH = MINI_GEO.lh["body-small"][i];
            var switchRowHeightDp = Math.max(
              MINI_GEO.params.switchMinH,
              switchTitleH + switchSubtitleH + 2 * MINI_GEO.params.switchVpad
            );

            var dropdownTextH = MINI_GEO.lh["body-large"][i];
            var dropdownHeightDp = Math.max(
              MINI_GEO.params.dropdownMinH,
              dropdownTextH + MINI_GEO.params.dropdownPadding
            );

            var blockTitleH = MINI_GEO.lh["headline-small"][i];
            var blockSubtitleH = MINI_GEO.lh["body-medium"][i];
            var blockTotalDp = MINI_GEO.params.iconSize + MINI_GEO.params.iconTitleGap + blockTitleH +
              MINI_GEO.params.titleSubtitleGap + blockSubtitleH;
            var blockTopDp = centerYDp - blockTotalDp / 2;

            return {
              switchRowHeight: switchRowHeightDp * s,
              dropdownHeight: dropdownHeightDp * s,
              libraryBlockTop: blockTopDp * s
            };
          }

          return { compute: compute };
        })();
    """.trimIndent()

    private fun jsIntArray(values: List<Int>): String = values.joinToString(prefix = "[", postfix = "]")

    // ===== S2-G1 — 이식 동등성 =====

    @Test
    fun `S2-G1 미니 엔진 compute 산출이 45조합 전수 Kotlin 참조 기하와 double 동등이다`() {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            val scope = context.initStandardObjects()
            context.evaluateString(scope, engineScript, "mini-engine", 1, null)

            var comparisons = 0
            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val fsToken = fs.toFontScaleToken()
                for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
                    val s = profile.scalePxPerDp
                    val centerYDp = profile.logicalHeightDp / 2.0

                    val callExpr = "DocunoteMiniGeometryEngine.compute($fsToken, $s, $centerYDp);"
                    val resultObj = context.evaluateString(scope, callExpr, "mini-engine-call", 1, null) as Scriptable

                    val jsSwitchRowHeight =
                        (ScriptableObject.getProperty(resultObj, "switchRowHeight") as Number).toDouble()
                    val jsDropdownHeight =
                        (ScriptableObject.getProperty(resultObj, "dropdownHeight") as Number).toDouble()
                    val jsLibraryBlockTop =
                        (ScriptableObject.getProperty(resultObj, "libraryBlockTop") as Number).toDouble()

                    val refSwitchRowHeight = referenceSwitchRowHeightDp(fs) * s
                    val refDropdownHeight = referenceDropdownHeightDp(fs) * s
                    val refLibraryBlockTop = referenceLibraryBlockTopDp(fs, centerYDp) * s

                    val where = "fs=$fs(token=$fsToken) ds=${profile.densityDpi}"
                    assertWithMessage("switchRowHeight 불일치 $where")
                        .that(jsSwitchRowHeight).isEqualTo(refSwitchRowHeight)
                    assertWithMessage("dropdownHeight 불일치 $where")
                        .that(jsDropdownHeight).isEqualTo(refDropdownHeight)
                    assertWithMessage("libraryBlockTop 불일치 $where")
                        .that(jsLibraryBlockTop).isEqualTo(refLibraryBlockTop)

                    comparisons++
                }
            }

            assertWithMessage("45조합(fs 9 x ds 5) 전수를 순회하지 못했다 — 실측 조합 수=$comparisons")
                .that(comparisons).isEqualTo(45)
        } finally {
            Context.exit()
        }
    }

    // ===== S2-G2 — ES5 서브셋 봉인 프로토타입 =====

    @Test
    fun `S2-G2 미니 엔진 텍스트는 allowlist 스캔을 위반 0건으로 통과한다`() {
        val violations = EngineAllowlistScanner.scan(engineScript)
        assertWithMessage("미니 엔진 텍스트에서 allowlist 스캔 위반이 검출됐다: $violations")
            .that(violations).isEmpty()
    }

    @Test
    fun `S2-G2 Math pow 위반 주입 시 allowlist 스캔이 자기검증형 RED 를 실관측한다`() {
        val anchor = "return { compute: compute };"
        val corrupted = engineScript.replaceFirst(anchor, "var contaminated = Math.pow(2, 3); $anchor")

        assertWithMessage("주입 앵커 텍스트를 찾지 못해 위반 주입 자체가 실패했다 — 테스트 픽스처 상태 확인 필요")
            .that(corrupted).isNotEqualTo(engineScript)

        val violations = EngineAllowlistScanner.scan(corrupted)

        assertWithMessage("Math.pow 주입에도 allowlist 스캔이 위반을 검출하지 못했다(자기검증 실패)")
            .that(violations).isNotEmpty()
        assertThat(violations.any { it.contains("Math.pow") }).isTrue()
    }
}

/**
 * ES5 결정 서브셋 allowlist 스캔 프로토타입 — 엔진 블록 텍스트에서 `Math.<member>` 멤버 접근을
 * 전수 추출해 허용 집합과 대조하고(집합 밖 1건이라도 위반), 측정·비결정 API 를 겨냥하는 보조
 * 금지 시퀀스를 이름 그대로 스캔한다. denylist 단독이 아니라 allowlist 가 주된 판정 축이다 —
 * `Math` 네임스페이스는 멤버가 많아 허용된 것만 열거하는 편이 누수를 막고, 그 밖의 항목은
 * 이름이 고정된 소수 API 라 열거형 denylist 로 충분하다.
 *
 * 본 구현(EN-5, 커밋 산출물의 실 엔진 블록 전체를 대상으로 하는 완결 스캔)의 축소판이다.
 */
internal object EngineAllowlistScanner {

    private val ALLOWED_MATH_MEMBERS = setOf("floor", "ceil", "round", "min", "max", "abs")

    private val DENYLISTED_TOKENS = listOf(
        "Date", "toLocale", "getBoundingClientRect", "measureText", "getComputedStyle", "canvas",
        "innerWidth", "innerHeight", "scrollHeight", "scrollWidth", "offsetWidth", "offsetHeight",
        "clientWidth", "clientHeight", "=>", "let ", "const ", "`", "?."
    )

    private val MATH_MEMBER_REGEX = Regex("""Math\.([A-Za-z_$][A-Za-z0-9_$]*)""")

    /** [js] 텍스트를 스캔해 위반 사유 목록을 반환한다 — 빈 목록이면 위반 없음. */
    fun scan(js: String): List<String> {
        val violations = mutableListOf<String>()

        for (match in MATH_MEMBER_REGEX.findAll(js)) {
            val member = match.groupValues[1]
            if (member !in ALLOWED_MATH_MEMBERS) {
                violations += "허용되지 않은 Math 멤버 접근: Math.$member"
            }
        }

        for (token in DENYLISTED_TOKENS) {
            if (js.contains(token)) {
                violations += "금지 시퀀스 검출: $token"
            }
        }

        return violations
    }
}
