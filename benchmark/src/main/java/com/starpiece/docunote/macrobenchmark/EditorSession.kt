package com.starpiece.docunote.macrobenchmark

import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import kotlin.math.roundToInt

/** 편집 화면 진입을 기다리는 상한. 넘으면 측정을 멈춘다(회차를 무효로 남기지 않는다). */
internal const val OPEN_TIMEOUT_MS = 30_000L

/** 편집 화면이 뜬 뒤 측정 전 안정 대기 — 진입 맞춤 · 원본 적재 · 자동 저장 첫 판정이 측정 창에 섞이지 않게 한다. */
internal const val SETTLE_MS = 2_000L

/** 앱 `EditorCanvasTestTags` 값의 사본 — 앱 Compose 루트가 testTag 를 resource-id 로 노출한다. */
internal const val VIEWPORT_BOX_TAG = "editor_canvas_viewport_box"
internal const val FIRST_PAGE_ANCHOR_TAG = "editor_canvas_first_page_anchor"

/**
 * 편집 화면 진입 직후의 화면 기하(화면 px).
 *
 * @property viewport 편집 viewport 노드의 보이는 영역
 * @property firstPage 첫 페이지 앵커 노드의 보이는 영역 — 시험 문서는 모든 페이지가 A4 세로라 첫 페이지가 교차축 최대
 *   페이지이고, 앵커의 위치 · 크기가 곧 첫 페이지의 화면 rect 다
 */
internal data class EditorGeometry(val viewport: Rect, val firstPage: Rect) {
    /** 첫 페이지 rect 의 비율 좌표 — (left + fx · width, top + fy · height). */
    fun page(fx: Float, fy: Float): Point = Point(
        (firstPage.left + fx * firstPage.width()).roundToInt(),
        (firstPage.top + fy * firstPage.height()).roundToInt(),
    )

    /** viewport rect 의 비율 좌표. */
    fun view(fx: Float, fy: Float): Point = Point(
        (viewport.left + fx * viewport.width()).roundToInt(),
        (viewport.top + fy * viewport.height()).roundToInt(),
    )
}

/**
 * 회차 준비 — 측정 앱 데이터를 지우고(`pm clear`) 시험 문서를 외부 열기로 넘긴 뒤, 편집 화면의 viewport 노드가 보일
 * 때까지 기다리고 [SETTLE_MS] 안정 대기한 다음, viewport · 첫 페이지 앵커 노드의 보이는 영역을 읽는다.
 *
 * 데이터를 지우므로 회차마다 Library 는 이 문서 하나, 뷰포트는 진입 맞춤(앵커 사이드카 없음), 사용자 설정은 기본값이다.
 * 앱은 외부 열기를 가져온 뒤 편집 화면으로 들어간다.
 *
 * @throws IllegalStateException [OPEN_TIMEOUT_MS] 안에 viewport 노드가 보이지 않거나, 안정 대기 뒤 viewport · 첫 페이지
 *   앵커 노드를 찾지 못할 때
 */
internal fun MacrobenchmarkScope.openFreshEditor(assetPath: String): EditorGeometry {
    device.executeShellCommand("pm clear ${TargetApp.PACKAGE}")
    val context = InstrumentationRegistry.getInstrumentation().context
    val uri = FixtureDocuments.contentUri(context, assetPath)
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, TargetApp.DNOTE_MIME)
            .setPackage(TargetApp.PACKAGE)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
    )
    checkNotNull(device.wait(Until.findObject(By.res(VIEWPORT_BOX_TAG)), OPEN_TIMEOUT_MS)) {
        "편집 화면이 ${OPEN_TIMEOUT_MS} ms 안에 뜨지 않았다: $assetPath"
    }
    device.waitForIdle()
    Thread.sleep(SETTLE_MS)
    // 안정 대기 뒤 다시 찾는다 — 진입 맞춤 배치가 첫 레이아웃 뒤에 바뀔 수 있다
    val viewport = checkNotNull(device.findObject(By.res(VIEWPORT_BOX_TAG))) { "viewport 노드 없음" }
    val firstPage = checkNotNull(device.findObject(By.res(FIRST_PAGE_ANCHOR_TAG))) { "첫 페이지 앵커 노드 없음" }
    return EditorGeometry(viewport.visibleBounds, firstPage.visibleBounds)
}
