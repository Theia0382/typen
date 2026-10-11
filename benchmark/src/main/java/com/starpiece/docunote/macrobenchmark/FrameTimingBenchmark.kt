package com.starpiece.docunote.macrobenchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 프레임 시간 기준선 시나리오. 메서드 이름이 보고 도구(`tools/frame_report.py`)의 시나리오 키다.
 *
 * 회차마다 [openFreshEditor] 가 측정 앱 데이터를 지우고 시험 문서를 외부 열기로 넣어 같은 상태에서 시작한다. 측정 창은
 * 조작 블록뿐이고, 진입 · 준비는 창 밖이다. 컴파일 상태는 [CompilationMode.DEFAULT](라이브러리 기준 프로필 설치)로
 * 고정한다 — 다른 이슈가 같은 수치와 비교하려면 같은 모드로 잰다.
 *
 * 시나리오 정의(좌표 · 길이 · 구동하려는 경로)와 판정 규칙의 문면은 QA 문서 "프레임 성능 측정" 이다.
 */
@RunWith(AndroidJUnit4::class)
class FrameTimingBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    /** S1 1-finger pan — 첫 페이지 아래쪽 본문에서 위아래로 번갈아 6 회 끈다(사각형 밖에서 시작). */
    @Test
    fun s1Pan() = measure { g ->
        val low = g.view(0.5f, 0.8f)
        val high = g.view(0.5f, 0.2f)
        repeat(PAN_SWIPES) { i ->
            if (i % 2 == 0) swipe(low, high, PAN_SWIPE_MS) else swipe(high, low, PAN_SWIPE_MS)
        }
    }

    @OptIn(ExperimentalMetricApi::class)
    private fun measure(
        prepare: MacrobenchmarkScope.(EditorGeometry) -> Unit = {},
        act: MacrobenchmarkScope.(EditorGeometry) -> Unit,
    ) {
        var geometry: EditorGeometry? = null
        rule.measureRepeated(
            packageName = TargetApp.PACKAGE,
            metrics = listOf(FrameTimingMetric()) +
                TraceSections.ALL.map { TraceSectionMetric(it, TraceSectionMetric.Mode.Sum) },
            compilationMode = CompilationMode.DEFAULT,
            // 프로세스 수명은 openFreshEditor 의 pm clear 가 정한다
            startupMode = null,
            iterations = iterations(),
            setupBlock = { geometry = openFreshEditor(FixtureDocuments.FRAME_MIXED).also { prepare(it) } },
        ) {
            act(checkNotNull(geometry))
        }
    }

    private companion object {
        const val DEFAULT_ITERATIONS = 5
        const val PAN_SWIPES = 6
        const val PAN_SWIPE_MS = 600L

        /** 회차 수 — instrument 인자 `-e docunote.iterations <n>`(기기 smoke 는 1), 없으면 [DEFAULT_ITERATIONS]. */
        fun iterations(): Int =
            InstrumentationRegistry.getArguments().getString("docunote.iterations")?.toInt()
                ?: DEFAULT_ITERATIONS
    }
}
