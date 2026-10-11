package com.starpiece.docunote.macrobenchmark

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Point
import android.graphics.Rect
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** 편집 화면 진입을 기다리는 상한. 넘으면 측정을 멈춘다(회차를 무효로 남기지 않는다). */
internal const val OPEN_TIMEOUT_MS = 30_000L

/** 편집 화면이 뜬 뒤 측정 전 안정 대기 — 진입 맞춤 · 원본 적재 · 자동 저장 첫 판정이 측정 창에 섞이지 않게 한다. */
internal const val SETTLE_MS = 2_000L

/** 앱 `EditorCanvasTestTags.VIEWPORT_BOX` 값의 사본 — 앱 Compose 루트가 testTag 를 resource-id 로 노출한다. */
internal const val VIEWPORT_BOX_TAG = "editor_canvas_viewport_box"

/** 시험 문서의 용지 세로/가로 비(A4 297 / 210) — 화면에서 찾은 첫 페이지 사각형의 검산값. */
private const val A4_ASPECT = 297.0 / 210.0

/** [A4_ASPECT] 검산의 허용 상대 오차 — 넘으면 첫 페이지가 아닌 흰 영역을 잡은 것으로 보고 멈춘다. */
private const val ASPECT_TOLERANCE = 0.03

/**
 * 편집 화면 진입 직후의 화면 기하(화면 px).
 *
 * @property viewport 편집 viewport 노드의 보이는 영역
 * @property firstPage 첫 페이지의 화면 rect — 진입 직후 스크린샷에서 찾은 흰 용지 사각형([locateFirstPage])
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
 * 때까지 기다리고 [SETTLE_MS] 안정 대기한 다음, viewport 노드의 보이는 영역과 스크린샷에서 찾은 첫 페이지 사각형을 읽는다.
 *
 * 첫 페이지 위치를 노드로 읽지 않는 이유: 앱의 첫 페이지 앵커(`EditorCanvasTestTags.FIRST_PAGE_ANCHOR`)는 내용 없는 노드라
 * 접근성 트리에 나오지 않는다(기기 UI 계층 덤프에 viewport · graphicsLayer · 콘텐츠 Canvas 노드만 있다). 화면에 그려진 결과를
 * 재므로 앱의 진입 맞춤 산식을 여기에 옮겨 적지 않는다.
 *
 * 데이터를 지우므로 회차마다 Library 는 이 문서 하나, 뷰포트는 진입 맞춤(앵커 사이드카 없음), 사용자 설정은 기본값이다.
 * 앱은 외부 열기를 가져온 뒤 편집 화면으로 들어간다.
 *
 * @throws IllegalStateException [OPEN_TIMEOUT_MS] 안에 viewport 노드가 보이지 않거나, 안정 대기 뒤 viewport 노드나 A4 비율의
 *   첫 페이지 사각형을 찾지 못할 때 — 그 순간의 UI 계층 · 스크린샷을 측정 결과 디렉터리에 남긴다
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
    device.wait(Until.findObject(By.res(VIEWPORT_BOX_TAG)), OPEN_TIMEOUT_MS)
        ?: failWithHierarchy("편집 화면이 ${OPEN_TIMEOUT_MS} ms 안에 뜨지 않았다: $assetPath")
    device.waitForIdle()
    Thread.sleep(SETTLE_MS)
    // 안정 대기 뒤 다시 찾는다 — 진입 맞춤 배치가 첫 레이아웃 뒤에 바뀔 수 있다
    val viewport = (device.findObject(By.res(VIEWPORT_BOX_TAG)) ?: failWithHierarchy("viewport 노드 없음")).visibleBounds
    val shot = File(InstrumentationRegistry.getInstrumentation().context.cacheDir, "editor-entry.png")
    check(device.takeScreenshot(shot)) { "스크린샷 실패" }
    val bitmap = checkNotNull(BitmapFactory.decodeFile(shot.path)) { "스크린샷 디코드 실패" }
    val firstPage = locateFirstPage(bitmap, viewport)
    bitmap.recycle()
    if (firstPage == null || abs(firstPage.height().toDouble() / firstPage.width() - A4_ASPECT) > A4_ASPECT * ASPECT_TOLERANCE) {
        failWithHierarchy("A4 비율의 첫 페이지 사각형을 찾지 못했다: $firstPage (viewport $viewport)", shot)
    }
    return EditorGeometry(viewport, firstPage)
}

/**
 * 흰 용지로 보는 채널 하한 — 앱이 용지를 `Color.WHITE`(255)로, 밝은 테마 편집 화면 바탕을 (250, 250, 250)으로, 페이지
 * 테두리를 (221, 221, 221)로 그리므로(앱 값의 사본 — 진입 스크린샷 화소로 확인) 255 에 가까운 문턱이어야 바탕과 갈린다.
 */
private const val WHITE_MIN = 254

/** 흰 구간으로 인정하는 최소 연속 화소 — 글자 획 사이 1 ~ 2 px 틈을 용지의 시작으로 오인하지 않는다. */
private const val MIN_RUN = 6

/**
 * [viewport] 안에서 첫 페이지의 흰 용지 사각형을 찾는다.
 *
 * 가로는 viewport 세로 가운데 줄을 양 끝에서 안쪽으로 훑어 처음 만나는 흰 구간의 시작을 좌 · 우 변으로 삼는다. 세로는 찾은
 * 왼쪽 변에서 [MIN_RUN] 만큼 안쪽(왼쪽 여백 — 본문 · 획이 없다)의 세로 줄을 위에서 훑어, 처음 흰 구간이 시작하는 곳을 위 변,
 * 그 뒤 처음 흰색이 아닌 화소(다음 페이지와의 경계 — 1 px 테두리일 수 있다)를 아래 변으로 삼는다. 없으면 viewport 아래 변까지다.
 *
 * @return 화면 px rect, 흰 구간을 못 찾으면 null
 */
internal fun locateFirstPage(shot: Bitmap, viewport: Rect): Rect? {
    fun white(x: Int, y: Int): Boolean {
        val c = shot.getPixel(x, y)
        return Color.red(c) >= WHITE_MIN && Color.green(c) >= WHITE_MIN && Color.blue(c) >= WHITE_MIN
    }
    fun firstRun(range: IntProgression, wanted: Boolean, minRun: Int, at: (Int) -> Boolean): Int? {
        var start = -1
        var length = 0
        for (i in range) {
            if (at(i) == wanted) {
                if (length == 0) start = i
                length++
                if (length >= minRun) return start
            } else {
                length = 0
            }
        }
        return null
    }
    val cy = viewport.centerY()
    val left = firstRun(viewport.left until viewport.right, true, MIN_RUN) { x -> white(x, cy) } ?: return null
    val right = firstRun(viewport.right - 1 downTo viewport.left, true, MIN_RUN) { x -> white(x, cy) } ?: return null
    val column = left + MIN_RUN
    val top = firstRun(viewport.top until viewport.bottom, true, MIN_RUN) { y -> white(column, y) } ?: return null
    val bottom = firstRun(top until viewport.bottom, false, 1) { y -> white(column, y) }
    return Rect(left, top, right + 1, bottom ?: viewport.bottom)
}

/**
 * 그 순간의 UI 계층(과 주어지면 [screenshot])을 측정 결과 디렉터리(instrument 인자 `additionalTestOutputDir`)에 남기고
 * [message] 로 멈춘다 — 측정 앱은 테스트가 끝나면 종료되므로, 노드 · 사각형을 못 찾은 원인은 이 파일로만 볼 수 있다.
 */
private fun MacrobenchmarkScope.failWithHierarchy(message: String, screenshot: File? = null): Nothing {
    val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        ?: throw IllegalStateException("$message (UI 계층: 출력 디렉터리 인자 없음)")
    val stamp = System.currentTimeMillis()
    val dump = File(dir, "ui-hierarchy-$stamp.xml").also { it.parentFile?.mkdirs() }
    dump.outputStream().use { device.dumpWindowHierarchy(it) }
    screenshot?.copyTo(File(dir, "screenshot-$stamp.png"), overwrite = true)
    throw IllegalStateException("$message (UI 계층: $dump)")
}
