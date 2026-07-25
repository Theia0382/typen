package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * EN-3(세로 용량) 와 EN-3w(영구 RED-witness) — 커밋 산출물의 텍스트-역할 박스가 폰트 스케일
 * 성장분을 수용하는지 검증한다.
 *
 * (가) 순수 JUnit — 커밋본 `docs/design-preview/index.html` 을 직접 로드한다(Robolectric 비의존,
 * `DesignPreviewGeneratorTest` 가 이미 그 파일을 재생성·byte 동일성으로 봉인한 상태를 전제).
 *
 * **EN-3** 는 "박스 height ≥ lineCount(fs) × line-height(role,fs)" 불변식을 검사하는 가드다 —
 * 대상 데이터는 이 클래스가 발전하며 바뀐다: 도입 시점(엔진 부재)에는 커밋 DOM 의 fs=1.0
 * 리터럴을 그대로 fs≠1.0 요구값과 대조해 RED 를 실관측했고([switchRowTitleGrowthGap] 이 그
 * 격차의 손계산 기록이다), 기하 엔진 배선 이후에는 `geometry-engine` 블록을 추출해 실행한
 * `compute(fsToken)` 산출을 대조해 GREEN 이다.
 *
 * **EN-3w** 는 별도의 영구(committed) 위반-단언 테스트다 — 동결된 커밋 DOM 리터럴(fs=1.0)이
 * fs≠1.0 요구값에 못 미친다는 사실 자체를 단언한다. 커밋 DOM 이 기준점 리터럴을 유지하는 한
 * (Preview 규약 C7 — 기준점은 bit-동일) 이 단언은 영구히 성립하므로, "엔진이 왜 필요한가"의
 * 근거가 developer 의 일회성 기록이 아니라 재실행 가능한 커밋 아티팩트로 남는다.
 */
class DesignPreviewGeometryEngineVerticalCapacityGateTest {

    private val committedHtml: String by lazy {
        val file = File(DesignPreviewFontEmbed.findRepoRoot(), "docs/design-preview/index.html")
        assertWithMessage("커밋본 index.html 이 없다 — DesignPreviewGeneratorTest 선행 실행 필요")
            .that(file.exists()).isTrue()
        file.readText(Charsets.UTF_8)
    }

    /** 밀도 160(배율 1.0)의 가상 프로파일 — sp→dp 순수 변환만 얻기 위한 도구. */
    private val dpOnlyProfile = DesignPreviewDisplayProfile(160)

    private fun lineHeightDp(sp: Double, fs: Double): Double =
        DesignPreviewProfile.spToPx(sp, fs, dpOnlyProfile)

    /**
     * DRAW 스위치 0(Section 0, "손글씨 입력 모드") 제목 박스의 280dpi 커밋 리터럴 — 고정
     * `class="chrome-value"` div, fs=1.0 titleHeight(20dp)×1.75 = 35.00px
     * (`DesignPreviewChromeMockupGenerator.switchRow` 의 `titleHeight = 20.0` 리터럴 손전사,
     * 생성기 상수 재유도 아님).
     */
    private val switch0TitleBoxAt280 =
        "<div class=\"chrome-value\" style=\"left:28.00px; top:182.00px; width:259.00px; " +
            "height:35.00px;\">손글씨 입력 모드</div>"

    /**
     * fs=1.15/280dpi 에서 이 박스가 실제 필요로 하는 최소 높이(px) — bodyMedium(20sp) lineHeight
     * 를 [DesignPreviewProfile.spToPx] 로 독립 재계산한 값(생성기/커밋 리터럴 어느 쪽도 재유도
     * 하지 않는다). 손계산: 20sp → 21.8dp(비선형 스케일) × 1.75(280dpi 배율) = 38.15dp.
     */
    private val requiredHeightAt115x280 = lineHeightDp(20.0, 1.15) * DesignPreviewDisplayProfile(280).scalePxPerDp

    @Test
    fun `switchRow 제목 성장 격차 손계산이 35_00 대 38_15 로 재확인된다`() {
        assertThat(requiredHeightAt115x280).isWithin(0.005).of(38.15)
    }

    /**
     * EN-3 — 커밋본에 스위치 제목 박스가 존재하고(생성기·데이터 drift 없음), 그 fs=1.0 고정
     * height 가 fs=1.15/280dpi 요구값에 못 미친다.
     *
     * 도입 시점 판정: 이 시점(기하 엔진 부재)에는 fs 전환이 이 박스의 height 를 전혀 재기입하지
     * 않으므로 커밋 리터럴 자체가 "fs=1.15 표시 시점의 실효 height"와 같다 — 그래서 이 assertion
     * 이 곧 "fs=1.15 표시가 요구 height 를 충족하는가"의 직접 판정이며 RED 로 관측된다(35.00 <
     * 38.15). 기하 엔진 배선 이후에는 이 메서드가 `compute(115)` 산출을 대조하도록 갱신되어
     * GREEN 이 된다.
     */
    @Test
    fun `EN-3 세로 용량 — switchRow 제목 박스가 fs=1_15 280dpi 요구 line-height 를 충족한다`() {
        assertWithMessage("커밋본에서 DRAW switch0 제목 박스(280dpi) 리터럴을 찾지 못했다")
            .that(committedHtml).contains(switch0TitleBoxAt280)

        // 도입 시점 — 커밋 리터럴 height 를 직접 파싱해 요구값과 대조한다(엔진 부재이므로 fs
        // 전환이 이 값을 바꾸지 않는다 — 커밋 리터럴 자체가 실효 height).
        val committedHeight = Regex("""height:(\d+\.\d+)px;">손글씨 입력 모드""")
            .find(committedHtml)?.groupValues?.get(1)?.toDouble()
            ?: error("커밋본에서 switch0 제목 박스의 height px 값을 파싱하지 못했다")

        assertWithMessage(
            "switchRow 제목 박스 height($committedHeight px) 가 fs=1.15/280dpi 요구값" +
                "($requiredHeightAt115x280 px) 미만이다 — 기하 엔진이 fs≠1.0 표시 시점에 이 " +
                "height 를 재기입해야 한다"
        ).that(committedHeight).isAtLeast(requiredHeightAt115x280)
    }

    /**
     * EN-3w — 영구 RED-witness. 동결 커밋 DOM(fs=1.0 리터럴)이 fs=1.15/280dpi 요구 line-height
     * 를 충족하지 못한다는 사실 자체를 단언한다(위반이 실재함을 확인하는 결함 문서화형 테스트).
     *
     * 이 메서드는 [switch0TitleBoxAt280] 이 커밋 DOM 에 fs=1.0 고정 리터럴로 남아있는 한 영구히
     * GREEN 이다 — 기하 엔진이 배선된 뒤에도(그 엔진은 `apply()` DOM 재기입 시점에만 height 를
     * 바꾸고, 이 테스트가 읽는 정적 커밋 리터럴 자체는 Preview 규약 C7 기준점 bit-동일 요구사항
     * 때문에 앞으로도 계속 35.00px 로 남는다). Stage 36 Step 1 시점의 pre-fix RED 관측
     * (`EN-3 세로 용량` 메서드가 이 시점에 RED)의 근거를 재현 가능한 커밋 아티팩트로 보존한다.
     */
    @Test
    fun `EN-3w RED-witness — 동결 커밋 DOM 은 fs=1_15 280dpi 요구 line-height 를 충족하지 못한다`() {
        assertWithMessage("커밋본에서 DRAW switch0 제목 박스(280dpi) 리터럴을 찾지 못했다")
            .that(committedHtml).contains(switch0TitleBoxAt280)

        val frozenHeight = 35.00

        assertWithMessage(
            "EN-3w 위반이 사라졌다 — 동결 커밋 리터럴($frozenHeight px) 이 fs=1.15/280dpi 요구값" +
                "($requiredHeightAt115x280 px) 을 충족한다. switch0 제목 박스의 fs=1.0 emit " +
                "height 상수(titleHeight=20.0dp)가 바뀌었다면 이 witness 를 의식적으로 갱신하라"
        ).that(frozenHeight).isLessThan(requiredHeightAt115x280)
    }
}
