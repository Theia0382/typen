package com.starpiece.docunote.macrobenchmark

import android.graphics.Point
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 프레임 시간 기준선 시나리오 9종. 메서드 이름이 보고 도구(`tools/frame_report.py`)의 시나리오 키다.
 *
 * 회차마다 [openFreshEditor] 가 측정 앱 데이터를 지우고 시험 문서를 외부 열기로 넣어 같은 상태에서 시작한다. 측정 창은
 * 조작 블록뿐이고, 진입 · 준비는 창 밖이다. 컴파일 상태는 [CompilationMode.DEFAULT](라이브러리 기준 프로필 설치)로
 * 고정한다 — 다른 이슈가 같은 수치와 비교하려면 같은 모드로 잰다.
 *
 * 좌표는 진입 화면의 첫 페이지 rect(`P`) · viewport rect(`V`) 비율이다. 시험 문서(`tools/dnote_testdoc.py --set frame`)의
 * 배치에 기댄다 — 첫 단락(쪽 머리 문구 한 줄)은 페이지 y 0.139 ~ 0.151, 1 쪽 사각형은 x 0.345 ~ 0.655 · y 0.377 ~ 0.523,
 * 손글씨 획은 y 0.573 ~ 0.865 띠다. `s1` ~ `s7` 은 혼합 문서(frame-mixed, 1 쪽 획 20), `s8` · `s9` 는 묶음 문서(frame-bundle —
 * 같은 사각형 자리, 1 쪽 획 120 과 사진 하나가 그 띠 안, 모두 본문 영역 x 0.190 ~ 0.810 안)를 연다. 시나리오가 의도한 경로를
 * 실제로 구동했는지는 보고 도구가 trace 구간 횟수로 가린다. 시나리오 정의와 판정 규칙의 문면은 QA 문서 "프레임 성능 측정" 이다.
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

    /** S2 펜 획 — 스타일러스로 첫 페이지를 가로지르는 획 3 개(손글씨는 hit 와 무관하게 받는다). */
    @Test
    fun s2PenStroke() = measure { g ->
        for (y in PEN_STROKE_YS) stylusSwipe(g.page(0.2f, y), g.page(0.8f, y), PEN_STROKE_MS)
    }

    /** S3 element 드래그 — 1 쪽 사각형을 탭으로 선택해 두고, 오른쪽으로 끌었다가 되돌린다. */
    @Test
    fun s3ElementDrag() = measure(
        prepare = { g -> tap(g.page(RECT_CENTER_X, RECT_CENTER_Y)); Thread.sleep(PREPARE_SETTLE_MS) },
    ) { g -> dragRectCenterAndBack(g) }

    /**
     * S8 묶음 끌기 — 묶음 문서를 열어 그리기 탭의 올가미 도구로 1 쪽의 사각형 · 획 · 사진을 한 손가락 올가미로 모두 고르고,
     * [s3ElementDrag] 와 같은 좌표 · 시간으로 묶음을 끌었다 되돌린다. 시작점(사각형 중심)이 묶음 경계 안이라 손가락이 묶음을 잡는다.
     */
    @Test
    fun s8BundleDrag() = measure(
        fixture = FixtureDocuments.FRAME_BUNDLE,
        prepare = { g ->
            clickByDescription(DRAW_TAB_DESC)
            clickByDescription(LASSO_TOOL_DESC)
            val corners = listOf(
                g.page(LASSO_LEFT, LASSO_TOP), g.page(LASSO_RIGHT, LASSO_TOP),
                g.page(LASSO_RIGHT, LASSO_BOTTOM), g.page(LASSO_LEFT, LASSO_BOTTOM),
            )
            motion("DOWN", corners.first())
            corners.drop(1).forEach { motion("MOVE", it) }
            motion("MOVE", corners.first())
            motion("UP", corners.first())
            Thread.sleep(PREPARE_SETTLE_MS)
        },
    ) { g -> dragRectCenterAndBack(g) }

    /** S9 묶음 문서의 단일 element 끌기 — [s8BundleDrag] 의 대조. 같은 문서에서 사각형만 탭으로 골라 같은 끌기를 한다. */
    @Test
    fun s9BundleDocElementDrag() = measure(
        fixture = FixtureDocuments.FRAME_BUNDLE,
        prepare = { g -> tap(g.page(RECT_CENTER_X, RECT_CENTER_Y)); Thread.sleep(PREPARE_SETTLE_MS) },
    ) { g -> dragRectCenterAndBack(g) }

    /**
     * S4 텍스트 선택 드래그 + 가장자리 자동 스크롤 — 첫 단락을 길게 눌러 선택을 시작하고, 손가락을 viewport 아래 가장자리
     * 밴드(48 dp) 안으로 옮겨 [EDGE_HOLD_MS] 동안 정지한다(정지 손가락의 자동 스크롤 tick 경로).
     */
    @Test
    fun s4TextSelectionEdgeScroll() = measure { g ->
        motion("DOWN", g.page(0.25f, HEADING_Y))
        Thread.sleep(LONG_PRESS_MS)
        motion("MOVE", g.view(0.5f, 0.5f))
        val band = Point(g.viewport.centerX(), g.viewport.bottom - EDGE_BAND_INSET_PX)
        motion("MOVE", band)
        Thread.sleep(EDGE_HOLD_MS)
        motion("UP", band)
    }

    /**
     * S5 pinch zoom — viewport 의 아래쪽 본문에서 벌렸다 오므리기 2 주기. 두 포인터의 중심이 사각형 밖이 되게 제스처
     * 영역을 아래로 좁힌다(위 여백 = 높이 × 0.6, 아래 여백 = × 0.05 → 중심 ≈ V(0.5, 0.775)).
     */
    @Test
    fun s5PinchZoom() = measure { g ->
        val viewport = checkNotNull(device.findObject(By.res(VIEWPORT_BOX_TAG))) { "viewport 노드 없음" }
        val height = g.viewport.height()
        viewport.setGestureMargins(0, (height * 0.6f).toInt(), 0, (height * 0.05f).toInt())
        repeat(PINCH_CYCLES) {
            viewport.pinchOpen(PINCH_PERCENT, PINCH_SPEED_PX_PER_S)
            viewport.pinchClose(PINCH_PERCENT, PINCH_SPEED_PX_PER_S)
        }
    }

    /** S6 키 입력 — 첫 단락 끝 오른쪽을 탭해 커서를 두고(화면 키보드가 뜬다), 영문 10 자를 4 번 키 이벤트로 넣는다. */
    @Test
    fun s6KeyTyping() = measure(prepare = { g -> tap(g.page(0.6f, HEADING_Y)); Thread.sleep(TYPING_PREPARE_MS) }) {
        repeat(TYPING_CHUNKS) {
            text(TYPING_TEXT)
            Thread.sleep(TYPING_GAP_MS)
        }
    }

    /**
     * S7 정지 유휴 — 진입 뒤 아무 조작 없이 정지한다. 무효화가 없으면 프레임이 없어 [FrameTimingMetric] 이 측정을 멈추므로
     * 프레임 수는 [IdleFrameCountMetric] 으로 0 까지 기록한다.
     */
    @Test
    fun s7Idle() = measure(frameMetric = IdleFrameCountMetric()) { Thread.sleep(IDLE_MS) }

    /** 사각형 중심에서 오른쪽으로 끌었다가 되돌린다 — [s3ElementDrag] · [s8BundleDrag] · [s9BundleDocElementDrag] 공통 조작. */
    private fun MacrobenchmarkScope.dragRectCenterAndBack(g: EditorGeometry) {
        val start = g.page(RECT_CENTER_X, RECT_CENTER_Y)
        val moved = g.page(DRAG_TO_X, RECT_CENTER_Y)
        swipe(start, moved, DRAG_MS)
        swipe(moved, start, DRAG_MS)
    }

    /** 접근성 설명이 [description] 인 노드를 눌러 준비 조작을 한다(툴바 탭 · 도구 버튼). 없으면 측정을 멈춘다. */
    private fun MacrobenchmarkScope.clickByDescription(description: String) {
        checkNotNull(device.wait(Until.findObject(By.desc(description)), UI_WAIT_MS)) { "'$description' 노드 없음" }.click()
        device.waitForIdle()
    }

    @OptIn(ExperimentalMetricApi::class)
    private fun measure(
        fixture: String = FixtureDocuments.FRAME_MIXED,
        frameMetric: Metric = FrameTimingMetric(),
        prepare: MacrobenchmarkScope.(EditorGeometry) -> Unit = {},
        act: MacrobenchmarkScope.(EditorGeometry) -> Unit,
    ) {
        var geometry: EditorGeometry? = null
        rule.measureRepeated(
            packageName = TargetApp.PACKAGE,
            metrics = listOf(frameMetric, ExpectedFrameDurationMetric()) +
                TraceSections.ALL.map { TraceSectionMetric(it, TraceSectionMetric.Mode.Sum) },
            compilationMode = CompilationMode.DEFAULT,
            // 프로세스 수명은 openFreshEditor 의 pm clear 가 정한다
            startupMode = null,
            iterations = iterations(),
            setupBlock = { geometry = openFreshEditor(fixture).also { prepare(it) } },
        ) {
            act(checkNotNull(geometry))
        }
    }

    private companion object {
        const val DEFAULT_ITERATIONS = 5

        const val PAN_SWIPES = 6
        const val PAN_SWIPE_MS = 600L

        val PEN_STROKE_YS = listOf(0.30f, 0.55f, 0.80f)
        const val PEN_STROKE_MS = 1_500L

        /** 준비 조작(선택 탭) 뒤 측정 창 전 대기 — 선택 표시 · 메뉴 등장이 측정 창에 섞이지 않게 한다. */
        const val PREPARE_SETTLE_MS = 1_000L

        /** 1 쪽 사각형의 중심(페이지 비율) — 선택 탭과 끌기 시작점. */
        const val RECT_CENTER_X = 0.5f
        const val RECT_CENTER_Y = 0.45f

        /** 끌기 끝점의 페이지 x 비율 — 중심에서 0.15 오른쪽(사각형 폭 0.31 의 약 절반). */
        const val DRAG_TO_X = 0.65f
        const val DRAG_MS = 1_500L

        /** 앱 툴바 "그리기" 탭 · 그리기 탭 "올가미" 도구 버튼의 접근성 설명(앱 `ToolbarPanel` · `DrawTab` 문구의 사본). */
        const val DRAW_TAB_DESC = "그리기"
        const val LASSO_TOOL_DESC = "올가미"
        const val UI_WAIT_MS = 5_000L

        /** 올가미 사각 다각형(페이지 비율) — 머리 단락(y 0.151 까지) 아래에서 사각형 · 획 띠 · 사진을 모두 둘러싼다. */
        const val LASSO_LEFT = 0.05f
        const val LASSO_RIGHT = 0.95f
        const val LASSO_TOP = 0.27f
        const val LASSO_BOTTOM = 0.88f

        /** 첫 단락(쪽 머리 문구 한 줄)의 세로 가운데 — 페이지 y 0.139 ~ 0.151. */
        const val HEADING_Y = 0.145f
        const val LONG_PRESS_MS = 700L

        /** viewport 아래 변에서 밴드 안쪽으로 들어간 거리(px) — 48 dp 밴드 안. */
        const val EDGE_BAND_INSET_PX = 8
        const val EDGE_HOLD_MS = 5_000L

        const val PINCH_CYCLES = 2
        const val PINCH_PERCENT = 0.6f
        const val PINCH_SPEED_PX_PER_S = 2_000

        /** 커서 배치 · 화면 키보드 등장 뒤 측정 창 전 대기. */
        const val TYPING_PREPARE_MS = 1_500L
        const val TYPING_CHUNKS = 4
        const val TYPING_TEXT = "DocunoteAB"
        const val TYPING_GAP_MS = 250L

        const val IDLE_MS = 5_000L

        /** 회차 수 — instrument 인자 `-e docunote.iterations <n>`(기기 smoke 는 1), 없으면 [DEFAULT_ITERATIONS]. */
        fun iterations(): Int =
            InstrumentationRegistry.getArguments().getString("docunote.iterations")?.toInt()
                ?: DEFAULT_ITERATIONS
    }
}
