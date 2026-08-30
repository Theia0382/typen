package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-5(ES5 결정 서브셋 봉인, **load-bearing**) — 커밋본에서 byte 추출한 `geometry-engine`
 * 블록(GEO 데이터 리터럴 + 엔진 텍스트 전체) 을 [EngineAllowlistScanner] 로 스캔해 허용
 * 서브셋 밖 멤버 접근·전역 호출·ES5 밖 문법이 0건임을 확인한다.
 *
 * 이 게이트가 성립해야 EN-1(JVM 대조)이 브라우저 실행 결과의 대리로 성립한다 — 허용
 * 서브셋 안에서는 준수 ES5 엔진 전체의 double 산술·비교가 사양상 완전 결정이라 JVM(Rhino)
 * 산출이 곧 브라우저 산출인데, 서브셋을 벗어난 API(`Math.random`/`getBoundingClientRect` 등
 * 구현-근사·측정 의존 API)가 섞이면 JVM 산출과 실 브라우저(V8/SpiderMonkey/JSC) 산출이 갈릴
 * 수 있어 EN-1 의 tolerance-0 동등이 브라우저 대리성을 잃는다(R13).
 *
 * [EngineAllowlistScanner] 는 [MiniGeometryEngineSpikeTest] 의 S2-G2 프로토타입(Math 멤버 +
 * denylist 스캔만)을 승격한 완결판이다 — 이 클래스가 그 완결판을 커밋 산출물의 실 엔진 블록
 * 전체에 적용하는 본 구현이다.
 */
class DesignPreviewGeometryEngineAllowlistGateTest {

    private val engineBlockText: String by lazy { GeometryEngineBlockExtractor.extractEngineBlock() }

    @Test
    fun `EN-5 커밋 geometry-engine 블록은 allowlist 스캔을 위반 0건으로 통과한다`() {
        val violations = EngineAllowlistScanner.scan(engineBlockText)
        assertWithMessage("커밋 geometry-engine 블록에서 allowlist 스캔 위반이 검출됐다: $violations")
            .that(violations).isEmpty()
    }

    // ===== 자기검증형 RED — 결정성 붕괴 API 주입 시 스캔이 실제로 검출하는지 =====

    private val computeAnchor = "function compute(fsToken) {"

    @Test
    fun `EN-5 Math random 주입 시 allowlist 스캔이 자기검증형 RED 를 실관측한다`() {
        val corrupted = engineBlockText.replaceFirst(
            computeAnchor,
            "$computeAnchor var jitter = Math.random();"
        )
        assertWithMessage("주입 앵커를 찾지 못해 위반 주입 자체가 실패했다 — 커밋본 구조가 바뀌었는지 확인 필요")
            .that(corrupted).isNotEqualTo(engineBlockText)

        val violations = EngineAllowlistScanner.scan(corrupted)
        assertWithMessage("Math.random 주입에도 allowlist 스캔이 위반을 검출하지 못했다(자기검증 실패)")
            .that(violations).isNotEmpty()
        assertThat(violations.any { it.contains("Math.random") }).isTrue()
    }

    @Test
    fun `EN-5 getBoundingClientRect 주입 시 allowlist 스캔이 자기검증형 RED 를 실관측한다`() {
        val corrupted = engineBlockText.replaceFirst(
            computeAnchor,
            "$computeAnchor var r = document.body.getBoundingClientRect();"
        )
        assertWithMessage("주입 앵커를 찾지 못해 위반 주입 자체가 실패했다")
            .that(corrupted).isNotEqualTo(engineBlockText)

        val violations = EngineAllowlistScanner.scan(corrupted)
        assertWithMessage("getBoundingClientRect 주입에도 allowlist 스캔이 위반을 검출하지 못했다(자기검증 실패)")
            .that(violations).isNotEmpty()
        assertThat(violations.any { it.contains("getBoundingClientRect") }).isTrue()
    }

    @Test
    fun `EN-5 eval 전역 호출 주입 시 allowlist 스캔이 자기검증형 RED 를 실관측한다`() {
        val corrupted = engineBlockText.replaceFirst(computeAnchor, "$computeAnchor eval('1');")
        assertWithMessage("주입 앵커를 찾지 못해 위반 주입 자체가 실패했다")
            .that(corrupted).isNotEqualTo(engineBlockText)

        val violations = EngineAllowlistScanner.scan(corrupted)
        assertWithMessage("eval(...) 주입에도 allowlist 스캔이 위반을 검출하지 못했다(자기검증 실패)")
            .that(violations).isNotEmpty()
        assertThat(violations.any { it.contains("eval") }).isTrue()
    }

    @Test
    fun `EN-5 문자열 첨자 Math random 접근 주입 시 allowlist 스캔이 자기검증형 RED 를 실관측한다`() {
        val corrupted = engineBlockText.replaceFirst(
            computeAnchor,
            "$computeAnchor var jitter = Math['random']();"
        )
        assertWithMessage("주입 앵커를 찾지 못해 위반 주입 자체가 실패했다")
            .that(corrupted).isNotEqualTo(engineBlockText)

        val violations = EngineAllowlistScanner.scan(corrupted)
        assertWithMessage("Math['random'] 문자열 첨자 주입에도 allowlist 스캔이 위반을 검출하지 못했다(자기검증 실패)")
            .that(violations).isNotEmpty()
        assertThat(violations.any { it.contains("random") }).isTrue()
    }

    @Test
    fun `EN-5 화살표 함수 주입 시 allowlist 스캔이 자기검증형 RED 를 실관측한다`() {
        val corrupted = engineBlockText.replaceFirst(
            computeAnchor,
            "$computeAnchor var arrow = (x) => x + 1;"
        )
        assertWithMessage("주입 앵커를 찾지 못해 위반 주입 자체가 실패했다")
            .that(corrupted).isNotEqualTo(engineBlockText)

        val violations = EngineAllowlistScanner.scan(corrupted)
        assertWithMessage("화살표 함수 주입에도 allowlist 스캔이 위반을 검출하지 못했다(자기검증 실패)")
            .that(violations).isNotEmpty()
        assertThat(violations.any { it.contains("=>") }).isTrue()
    }
}
