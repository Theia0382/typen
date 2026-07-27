package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * D84 spike 판정 기록 — `DesignPreviewIconVectorSerializer.kt` 의 직렬화기로
 * `Icons.Outlined.Description`/`Icons.Filled.MoreVert` 를 직렬화해 참조 리터럴과
 * [svgPathDataEquivalent] 로 대조한 결과, **MoreVert 는 정규화 동치가 성립했으나
 * Description 은 성립하지 않았다** — spike 는 두 표본 모두의 GREEN 을 요구하므로 판정은
 * 실패, D84=B(SVG path 원천 = javap 손전사 리터럴)로 전환한다(사전 확정 분기).
 *
 * **불일치 원문**(정규화 완화·리터럴 수정 없이 그대로 보존):
 * - 직렬화 산출: `M8,16h8v2L8,18zM8,12h8v2L8,14zM14,2L6,2c-1.1,0,-2,0.9,-2,2v16c0,1.1,0.89,2,1.99,2` +
 *   `L18,22c1.1,0,2,-0.9,2,-2L20,8l-6,-6zM18,20L6,20L6,4h7v5h5v11z` — **가독 정규화한 재표기다**
 *   (수치는 동일, 포맷 상이). 실제 emit 은 모든 수치를 소수 3자리로 고정하고 curve 파라미터
 *   쌍을 공백으로 구분한다(`M3.000,17.250V21.000h3.750…` 형태).
 * - 대조 리터럴(상류 Material SVG 자산 표기): `M8 16h8v2H8z M8 12h8v2H8z M14 2H6c-1.1 0-2 .9-2 2v16` +
 *   `c0 1.1.89 2 1.99 2h12c1.1 0 2-.9 2-2V8l-6-6z M18 20H6V4h7v5h5v11z`
 * - **원인**: 세 번째 subpath 중간에서 두 표기가 서로 다른 절대점으로 수렴한다 — 리터럴은
 *   두 번째 curve 종점(4,20)+curveRelative(...,1.99,2)=(5.99,22)에서 `h12`(→17.99,22)로
 *   이어지는데, 실제 `DescriptionKt` 바이트코드는 그 지점에서 `PathBuilder.lineTo(18f,22f)`
 *   (절대, relative 아님)을 직접 호출한다 — 0.01 단위 발산(허용오차 1e-4 초과). 뒤이은
 *   `V8`/실제 `lineTo(20f,8f)` 지점도 동형 발산(19.99 대 20)이며, 그 결과 리터럴판 subpath
 *   는 시작점(14,2)으로 정확히 닫히지 않는(13.99,2) 반면 실제 바이트코드판은 정확히
 *   닫힌다 — 즉 발산의 출처는 직렬화기가 아니라 **대조 리터럴이 바이트코드가 아닌 상류
 *   Material SVG 자산 표기**라는 점이다(Compose 의 아이콘 포팅이 참조 SVG 대비 미세 좌표
 *   스냅을 갖는다). 직렬화기·정규화 함수 자체의 결함이 아니다 —
 *   [DesignPreviewIconVectorSerializerTest] 가 MoreVert·throw 경로 전건을 별도로 검증한다.
 *
 * **B 경로에서 drift 게이트는 비-vacuous 로 재정의된다** — 런타임 산출과 대조할
 * 손전사 리터럴이 이 시점엔 spike 대조 기록(위 문단)뿐이라 자기 대조는 무검출이므로, 이
 * 게이트는 대신 **compose BOM 버전 결속**을 기계 단언한다: `material-icons-extended`
 * (`app/build.gradle.kts:132`)는 무버전 선언(BOM 관리)이고 `gradle/libs.versions.toml` 에는
 * compose 계열 아티팩트 좌표 자체가 없어(실측 — koin-androidx-compose/navigation-compose/
 * kotlin-compose 플러그인 3건뿐) BOM(`app/build.gradle.kts:121`)이 유일한 버전 SSoT 다.
 * BOM 버전이 이 spike 를 측정한 [RECORDED_BOM_VERSION] 과 달라지면(라이브러리 업그레이드)
 * 이 게이트가 RED 로 전환해 재측정을 강제한다.
 *
 * **(b) 공시**: 이 결속은 BOM **버전 문자열의 불변**만 기계 확인한다 — `d` 리터럴
 * 좌표값 자체의 기하학적 정확성(반사가 진짜 그 아이콘을 그리는지)은 이 게이트로도, 어떤
 * 자동화로도 기계 검증되지 않는다(javap 수기 전사의 근본 한계 — 이 아이콘 세트의 나머지
 * 종을 추가할 때도 동일하게 사람이 바이트코드를 읽고 옮긴다).
 */
class DesignPreviewComposeBomVersionDriftGateTest {

    private val buildGradleSource: String by lazy { File(BUILD_GRADLE_PATH).readText() }

    @Test
    fun `compose BOM 버전이 이 spike 를 측정한 버전과 결속된다`() {
        val actual = extractComposeBomVersion(buildGradleSource)
        assertWithMessage(
            "compose-bom 버전이 D84 spike 측정 시점(${RECORDED_BOM_VERSION})과 달라졌다 — " +
                "javap 리터럴 재측정 필요(B 경로 drift 게이트)",
        )
            .that(actual)
            .isEqualTo(RECORDED_BOM_VERSION)
    }

    @Test
    fun `위장 버전 문자열 주입은 결속 실패로 검출된다(자기검증 RED)`() {
        val forged = buildGradleSource.replace(
            "androidx.compose:compose-bom:$RECORDED_BOM_VERSION",
            "androidx.compose:compose-bom:1999.01.01",
        )
        assertWithMessage("위조 버전 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다")
            .that(extractComposeBomVersion(forged))
            .isNotEqualTo(RECORDED_BOM_VERSION)
    }

    private fun extractComposeBomVersion(source: String): String {
        val match = Regex("""androidx\.compose:compose-bom:(\d{4}\.\d{2}\.\d{2})""").find(source)
            ?: error("빌드 스크립트에서 compose-bom 버전 좌표를 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1]
    }

    companion object {
        /** D84 spike(Description/MoreVert javap 대조)를 수행한 시점의 compose BOM 버전. */
        private const val RECORDED_BOM_VERSION = "2024.09.03"

        /** 경로는 Gradle Test 작업 디렉터리(모듈 루트) 기준 상대 경로다. */
        private const val BUILD_GRADLE_PATH = "build.gradle.kts"
    }
}
