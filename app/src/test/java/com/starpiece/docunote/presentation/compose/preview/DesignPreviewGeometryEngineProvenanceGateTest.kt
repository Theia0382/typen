package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * EN-9(provenance emit, D86=A) — `GEO.provenance` 데이터 리터럴의 구조 축(21행·9자 코드·코드
 * 도메인·Kotlin 표와의 zip)과, 뷰어 provisional badge(fs 토큰별 미확정 원천 행 수 부기) emit
 * 정합을 검증한다.
 *
 * `GEO.provenance` 는 [DesignPreviewGeometryEngineGenerator.provenanceLiteral] KDoc 이 확정
 * 기록한 대로 객체 리터럴 키 emit + Kotlin 브리지(이 스위트) 소비뿐이다 — 엔진 텍스트
 * (`compute`/`apply`)는 이 필드를 `.provenance` 멤버 접근으로 읽지 않으므로
 * `EngineAllowlistScanner.ALLOWED_GENERIC_MEMBERS` 증설 대상이 아니다(kids·ci 파급과
 * 달리 이 필드는 값 층 데이터로만 존재한다).
 */
class DesignPreviewGeometryEngineProvenanceGateTest {

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }

    // ===== GEO.provenance 데이터 리터럴 구조 축 =====

    @Test
    fun `EN-9 GEO_provenance 는 21행 x 9자 코드 문자열이고 코드 도메인이 o,h,e,p 로 폐쇄된다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            val provenance = bridge.provenance
            assertWithMessage("GEO.provenance 행 수가 ROW_COUNT(${ChromeFontScaleLineCounts.ROW_COUNT}) 와 다르다")
                .that(provenance).hasSize(ChromeFontScaleLineCounts.ROW_COUNT)

            for ((rowId, code) in provenance) {
                assertWithMessage("\"$rowId\" provenance 코드 문자열 길이가 fs 토큰 수(9) 와 다르다: \"$code\"")
                    .that(code).hasLength(DesignPreviewProfile.FONT_SCALES.size)
                assertWithMessage("\"$rowId\" provenance 코드에 도메인(o/h/e/p) 밖 문자가 있다: \"$code\"")
                    .that(code.all { it in "ohep" }).isTrue()
            }
        }
    }

    @Test
    fun `EN-9 GEO_provenance 는 Kotlin ChromeFontScaleLineCounts 표와 행별 zip 일치한다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            val provenance = bridge.provenance
            var checked = 0
            for ((rowId, cells) in ChromeFontScaleLineCounts.table) {
                val expectedCode = DesignPreviewProfile.FONT_SCALES.joinToString("") { fs ->
                    cells.getValue(fs.toFontScaleToken()).provenance.toGeoCode().toString()
                }
                assertWithMessage("\"$rowId\" GEO.provenance 코드(${provenance[rowId]}) 가 Kotlin 표 유도값" +
                    "($expectedCode) 과 다르다")
                    .that(provenance[rowId]).isEqualTo(expectedCode)
                checked++
            }
            assertWithMessage("zip 대조 행 수가 ROW_COUNT(${ChromeFontScaleLineCounts.ROW_COUNT}) 와 다르다").that(checked)
                .isEqualTo(ChromeFontScaleLineCounts.ROW_COUNT)
        }
    }

    // ===== toGeoCode SSoT 사상 자기검증형 RED =====

    /**
     * 사상 자체의 독립 오라클 — 위 zip 축은 기대값을 `toGeoCode()` 재호출로 만들므로 사상이
     * 통째로 뒤바뀌어도(예: `o`↔`p`) 전송 정합만 보고 통과한다. 여기서는 손전사 리터럴 표로
     * 6상수 전건을 고정해 사상 자체를 봉인한다 — 사상 대상 4종은 기대 문자를, 사상 대상 밖
     * 2종은 즉시 실패를 요구하고, `entries` 전수 순회로 신규 상수가 어느 쪽에도 분류되지 않은
     * 채 추가되는 경우를 fail-loud 로 잡는다.
     */
    @Test
    fun `EN-9 toGeoCode 사상이 손전사 리터럴 표와 전건 일치하고 6상수를 빠짐없이 덮는다`() {
        val expectedCodes = mapOf(
            GeometryCellProvenance.DEVICE_OBSERVED to 'o',
            GeometryCellProvenance.DEVICE_HARNESS to 'h',
            GeometryCellProvenance.DEVICE_EXTRAPOLATED to 'e',
            GeometryCellProvenance.DEVICE_PROVISIONAL to 'p'
        )
        val expectedThrowing = setOf(GeometryCellProvenance.ANALYTIC, GeometryCellProvenance.ROBOLECTRIC)

        assertWithMessage("사상 표 + throw 목록이 GeometryCellProvenance 전수를 덮지 못한다 — 미분류 상수 존재")
            .that(expectedCodes.keys + expectedThrowing)
            .isEqualTo(GeometryCellProvenance.entries.toSet())

        for ((provenance, expected) in expectedCodes) {
            assertWithMessage("$provenance 의 GEO 코드 문자가 손전사 기대값과 다르다")
                .that(provenance.toGeoCode()).isEqualTo(expected)
        }
        assertWithMessage("사상 문자 4종이 서로 구별되지 않는다 — 원천 구분이 코드 층에서 붕괴")
            .that(expectedCodes.values.toSet()).hasSize(4)
    }

    @Test
    fun `EN-9 ANALYTIC,ROBOLECTRIC 는 GEO 코드 사상 대상이 아니라 즉시 실패한다`() {
        assertThrows(IllegalStateException::class.java) { GeometryCellProvenance.ANALYTIC.toGeoCode() }
        assertThrows(IllegalStateException::class.java) { GeometryCellProvenance.ROBOLECTRIC.toGeoCode() }
    }

    // ===== 뷰어 provisional badge(D86=A) emit 정합 =====

    /**
     * fs 토큰(기준점 100 제외)마다 [ChromeFontScaleLineCounts] 를 독립 재계산해 미확정 원천
     * (`DEVICE_PROVISIONAL`/`DEVICE_EXTRAPOLATED`) 행 수를 구하고, N>0 이면 badge span·표시
     * 규칙이 정확히 emit 됐는지, N=0 이면 emit 되지 않았는지 확인한다(emit/실측 상호 정합 —
     * `DesignPreviewViewerGenerator.provisionalRowCountAt` 를 재호출하지 않는 독립 재계산).
     */
    @Test
    fun `EN-9 뷰어 provisional badge 는 fs=100 을 제외한 미확정 원천 행 수를 fs 토큰마다 정확히 부기한다`() {
        assertWithMessage("provisional badge 기본 은닉 규칙을 찾지 못했다")
            .that(committedHtml).contains(".viewer-provisional-badge { display: none; margin-left: 8px; color: #FFCC66; }")

        for (fontScale in DesignPreviewProfile.FONT_SCALES) {
            val token = fontScale.toFontScaleToken()

            if (token == DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken()) {
                assertWithMessage("기준점(fs=100) provisional badge 가 emit 됐다 — 표 비소비 대상이라 badge 비대상이어야 한다")
                    .that(committedHtml).doesNotContain("viewer-provisional-badge--100")
                continue
            }

            val expectedN = ChromeFontScaleLineCounts.table.count { (_, cells) ->
                val p = cells.getValue(token).provenance
                p == GeometryCellProvenance.DEVICE_PROVISIONAL || p == GeometryCellProvenance.DEVICE_EXTRAPOLATED
            }

            if (expectedN == 0) {
                assertWithMessage("fs=$token 미확정 행 0건인데 badge span 이 emit 됐다")
                    .that(committedHtml).doesNotContain("viewer-provisional-badge--$token")
                continue
            }

            val expectedSpan = "<span class=\"viewer-provisional-badge viewer-provisional-badge--$token\">" +
                "기하 잠정 ${expectedN}행 — 실기기 확정 전</span>"
            assertWithMessage("fs=$token provisional badge span(N=$expectedN) 을 찾지 못했다")
                .that(committedHtml).contains(expectedSpan)

            val expectedRule = "body.viewer-fs-$token .viewer-provisional-badge--$token { display: inline; }"
            assertWithMessage("fs=$token provisional badge 표시 규칙을 찾지 못했다")
                .that(committedHtml).contains(expectedRule)
        }
    }

    /**
     * 표 patch 이후 21행 전부가 확정(`DEVICE_OBSERVED`/`DEVICE_HARNESS`) 이라
     * `DEVICE_PROVISIONAL`/`DEVICE_EXTRAPOLATED` 셀이 0건이다 — 8개(100 제외) fs 토큰 전부에서
     * badge span 자체가 emit 되지 않는다(N=0 이면 span 자체를 emit 하지 않는 규약). 위 전수
     * 테스트가 이미 이 사실을 독립 재계산으로 검증하지만, "패치 후 badge 자동 소멸"이라는 이
     * 값 자체(N=0)가 현재 실측 결론임을 리터럴 pin 으로 별도 고정한다(향후 신규 미확정 행이
     * 표에 추가되면 이 pin 이 의식적 재확인을 강제한다).
     */
    /**
     * positive-경로 검출력 축 — 실 `ChromeFontScaleLineCounts` 표가 21행 전건 확정(N=0)이라
     * 위 전수 테스트의 `expectedN>0` 분기가 어느 fs 토큰에서도 실행되지 않는다(vacuous). 이
     * 축은 표 데이터를 건드리지 않고, 생산 경로가 실제로 소비하는 emit 함수
     * ([DesignPreviewViewerGenerator.provisionalBadgeSpanLine]/
     * [DesignPreviewViewerGenerator.provisionalBadgeDisplayRule])를 합성 N(위장 3행)으로
     * 직접 호출해 span 문구·표시 규칙의 정확한 형식을 독립 리터럴로 대조한다 — N=0 이 아닌
     * 경로가 실제로 옳은 문자열을 내는지가 이 축이 있어야만 검출된다(제거하면 이 assert 가
     * 사라져도 위 전수 테스트는 그대로 GREEN 이다 — vacuity 를 자기증명).
     */
    @Test
    fun `EN-9 positive 경로 - 합성 N행으로 badge span·표시 규칙 emit 형식을 직접 검증한다`() {
        val syntheticToken = 150
        val syntheticN = 3

        val span = DesignPreviewViewerGenerator.provisionalBadgeSpanLine(syntheticToken, syntheticN)
        assertWithMessage("합성 N=$syntheticN span 이 기대 리터럴과 다르다")
            .that(span)
            .isEqualTo(
                "<span class=\"viewer-provisional-badge viewer-provisional-badge--150\">" +
                    "기하 잠정 3행 — 실기기 확정 전</span>\n"
            )

        val rule = DesignPreviewViewerGenerator.provisionalBadgeDisplayRule(syntheticToken)
        assertWithMessage("표시 규칙이 기대 리터럴과 다르다")
            .that(rule)
            .isEqualTo("body.viewer-fs-150 .viewer-provisional-badge--150 { display: inline; }")

        assertWithMessage("합성 N=0 span 과 합성 N=3 span 이 우연히 같다 — 검출력 붕괴")
            .that(DesignPreviewViewerGenerator.provisionalBadgeSpanLine(syntheticToken, 0))
            .isNotEqualTo(span)
    }

    @Test
    fun `EN-9 표 patch 후 8개 fs 토큰 전부에서 provisional badge 가 emit 되지 않는다`() {
        val fsTokens = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
            .filter { it != DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken() }
        assertThat(fsTokens).hasSize(8)

        for (token in fsTokens) {
            assertWithMessage("fs=$token provisional badge span 이 emit 됐다 — N=0 이라 비emit 이어야 한다")
                .that(committedHtml).doesNotContain("viewer-provisional-badge--$token")
        }
    }
}
