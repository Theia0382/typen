package com.starpiece.docunote.ui.editor

import android.graphics.PointF
import android.graphics.RectF
import android.util.Log
import android.view.MotionEvent
import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.GeneralClickAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Tap
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.starpiece.docunote.R
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.view.EditorActivity
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.view.MainEditorView
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.sqrt

/**
 * DOCUNOTE-63 Phase 1: Long Press 위치와 Context Menu 표시 위치 불일치 정밀 측정
 *
 * 목적:
 * - Long Press 이벤트 발생 위치 정확히 측정
 * - Context Menu가 실제로 표시되는 위치 정확히 측정
 * - 두 위치 간 좌표 차이 계산 및 분석
 *
 * 측정 데이터:
 * - Long Press 좌표 (x, y)
 * - Context Menu 좌표 (x, y)
 * - 선택된 텍스트의 Bounds (RectF)
 * - 좌표 차이 (Δx, Δy, 거리)
 * - Paragraph 정보
 *
 * 테스트 시나리오:
 * 1. 빈 Paragraph Long Press (크래시 재현 확인)
 * 2. 화면 상단 텍스트 Long Press
 * 3. 화면 중앙 텍스트 Long Press
 * 4. 화면 하단 텍스트 Long Press
 * 5. 왼쪽 경계 근처 텍스트 Long Press
 * 6. 오른쪽 경계 근처 텍스트 Long Press
 * 7. 짧은 텍스트 Long Press
 * 8. 긴 텍스트 Long Press
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ContextMenuPositionPrecisionTest {

    companion object {
        private const val TAG = "CtxMenuPrecision"

        // 측정 데이터 구조체
        data class MeasurementData(
            val testName: String,
            val longPressPoint: PointF,
            val contextMenuPoint: PointF?,
            val selectionBounds: RectF?,
            val paragraphInfo: String,
            val screenPosition: String,
            val deltaX: Float,
            val deltaY: Float,
            val distance: Float,
            val result: String,
            val notes: String
        ) {
            fun toLogString(): String {
                return """
                |========================================
                |Test Case: $testName
                |Long Press: (${longPressPoint.x}, ${longPressPoint.y})
                |Context Menu: ${if (contextMenuPoint != null) "(${contextMenuPoint.x}, ${contextMenuPoint.y})" else "NOT SHOWN"}
                |Delta: (Δx=$deltaX, Δy=$deltaY)
                |Distance: $distance px
                |Selection Bounds: $selectionBounds
                |Paragraph: $paragraphInfo
                |Screen Position: $screenPosition
                |Result: $result
                |Notes: $notes
                |========================================
                """.trimMargin()
            }
        }
    }

    @get:Rule
    val activityRule = ActivityScenarioRule(EditorActivity::class.java)

    private lateinit var mainEditorView: MainEditorView
    private lateinit var viewModel: EditorViewModel
    private val measurements = mutableListOf<MeasurementData>()

    @Before
    fun setup() {
        activityRule.scenario.onActivity { activity ->
            mainEditorView = activity.findViewById(R.id.main_editor_view)
            viewModel = mainEditorView.viewModel
                ?: throw IllegalStateException("ViewModel not initialized")
        }
        Log.d(TAG, "Setup complete")
    }

    /**
     * Scenario 1: 빈 Paragraph Long Press
     *
     * 목적: 크래시 재현 확인
     * 예상: NullPointerException 또는 크래시 가능성
     */
    @Test
    fun test01_EmptyParagraph_LongPress() {
        val testName = "빈 Paragraph Long Press (크래시 재현)"
        Log.d(TAG, "\n\n=== $testName ===")

        try {
            // 빈 상태에서 중앙 지점 Long Press
            val centerX = mainEditorView.width / 2f
            val centerY = mainEditorView.height / 2f

            val measurement = performLongPressAndMeasure(
                testName = testName,
                x = centerX,
                y = centerY,
                expectedParagraphText = "(empty)",
                screenPosition = "center"
            )

            measurements.add(measurement)
            Log.d(TAG, measurement.toLogString())

        } catch (e: Exception) {
            Log.e(TAG, "❌ CRASH DETECTED in $testName", e)
            measurements.add(
                MeasurementData(
                    testName = testName,
                    longPressPoint = PointF(0f, 0f),
                    contextMenuPoint = null,
                    selectionBounds = null,
                    paragraphInfo = "CRASH",
                    screenPosition = "center",
                    deltaX = 0f,
                    deltaY = 0f,
                    distance = 0f,
                    result = "CRASH",
                    notes = "Exception: ${e.message}"
                )
            )
            throw e
        }
    }

    /**
     * Scenario 2: 화면 상단 텍스트 Long Press
     */
    @Test
    fun test02_TopArea_LongPress() {
        val testName = "화면 상단 텍스트 Long Press"
        Log.d(TAG, "\n\n=== $testName ===")

        // Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Top Area Test"))
        Thread.sleep(300)

        // Long press near top
        val x = mainEditorView.width / 2f
        val y = mainEditorView.height * 0.1f  // 10% from top

        val measurement = performLongPressAndMeasure(
            testName = testName,
            x = x,
            y = y,
            expectedParagraphText = "Top Area Test",
            screenPosition = "top-center"
        )

        measurements.add(measurement)
        Log.d(TAG, measurement.toLogString())
    }

    /**
     * Scenario 3: 화면 중앙 텍스트 Long Press
     */
    @Test
    fun test03_CenterArea_LongPress() {
        val testName = "화면 중앙 텍스트 Long Press"
        Log.d(TAG, "\n\n=== $testName ===")

        // Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Center Area Test"))
        Thread.sleep(300)

        // Long press at center
        val x = mainEditorView.width / 2f
        val y = mainEditorView.height / 2f

        val measurement = performLongPressAndMeasure(
            testName = testName,
            x = x,
            y = y,
            expectedParagraphText = "Center Area Test",
            screenPosition = "center"
        )

        measurements.add(measurement)
        Log.d(TAG, measurement.toLogString())
    }

    /**
     * Scenario 4: 화면 하단 텍스트 Long Press
     */
    @Test
    fun test04_BottomArea_LongPress() {
        val testName = "화면 하단 텍스트 Long Press"
        Log.d(TAG, "\n\n=== $testName ===")

        // Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Bottom Area Test"))
        Thread.sleep(300)

        // Long press near bottom
        val x = mainEditorView.width / 2f
        val y = mainEditorView.height * 0.9f  // 90% from top

        val measurement = performLongPressAndMeasure(
            testName = testName,
            x = x,
            y = y,
            expectedParagraphText = "Bottom Area Test",
            screenPosition = "bottom-center"
        )

        measurements.add(measurement)
        Log.d(TAG, measurement.toLogString())
    }

    /**
     * Scenario 5: 왼쪽 경계 근처 텍스트 Long Press
     */
    @Test
    fun test05_LeftBoundary_LongPress() {
        val testName = "왼쪽 경계 근처 텍스트 Long Press"
        Log.d(TAG, "\n\n=== $testName ===")

        // Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Left"))
        Thread.sleep(300)

        // Long press near left edge
        val x = mainEditorView.width * 0.1f  // 10% from left
        val y = mainEditorView.height / 2f

        val measurement = performLongPressAndMeasure(
            testName = testName,
            x = x,
            y = y,
            expectedParagraphText = "Left",
            screenPosition = "center-left"
        )

        measurements.add(measurement)
        Log.d(TAG, measurement.toLogString())
    }

    /**
     * Scenario 6: 오른쪽 경계 근처 텍스트 Long Press
     */
    @Test
    fun test06_RightBoundary_LongPress() {
        val testName = "오른쪽 경계 근처 텍스트 Long Press"
        Log.d(TAG, "\n\n=== $testName ===")

        // Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Right"))
        Thread.sleep(300)

        // Long press near right edge
        val x = mainEditorView.width * 0.9f  // 90% from left
        val y = mainEditorView.height / 2f

        val measurement = performLongPressAndMeasure(
            testName = testName,
            x = x,
            y = y,
            expectedParagraphText = "Right",
            screenPosition = "center-right"
        )

        measurements.add(measurement)
        Log.d(TAG, measurement.toLogString())
    }

    /**
     * Scenario 7: 짧은 텍스트 Long Press
     */
    @Test
    fun test07_ShortText_LongPress() {
        val testName = "짧은 텍스트 Long Press"
        Log.d(TAG, "\n\n=== $testName ===")

        // Type short text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Hi"))
        Thread.sleep(300)

        val x = mainEditorView.width / 2f
        val y = mainEditorView.height / 2f

        val measurement = performLongPressAndMeasure(
            testName = testName,
            x = x,
            y = y,
            expectedParagraphText = "Hi",
            screenPosition = "center"
        )

        measurements.add(measurement)
        Log.d(TAG, measurement.toLogString())
    }

    /**
     * Scenario 8: 긴 텍스트 Long Press
     */
    @Test
    fun test08_LongText_LongPress() {
        val testName = "긴 텍스트 Long Press"
        Log.d(TAG, "\n\n=== $testName ===")

        // Type long text
        val longText = "This is a very long text to test context menu positioning with multiple words"
        onView(withId(R.id.main_editor_view))
            .perform(typeText(longText))
        Thread.sleep(300)

        val x = mainEditorView.width / 2f
        val y = mainEditorView.height / 2f

        val measurement = performLongPressAndMeasure(
            testName = testName,
            x = x,
            y = y,
            expectedParagraphText = longText,
            screenPosition = "center"
        )

        measurements.add(measurement)
        Log.d(TAG, measurement.toLogString())
    }

    /**
     * Helper: Long Press를 수행하고 위치 측정
     *
     * @return 측정 데이터
     */
    private fun performLongPressAndMeasure(
        testName: String,
        x: Float,
        y: Float,
        expectedParagraphText: String,
        screenPosition: String
    ): MeasurementData {
        val longPressPoint = PointF(x, y)
        Log.d(TAG, "Long Press at: ($x, $y)")

        // Perform long press
        onView(withId(R.id.main_editor_view))
            .perform(clickXY(x, y, isLongClick = true))

        Thread.sleep(500)  // Wait for context menu to appear

        // Measure context menu position and selection bounds
        var contextMenuPoint: PointF? = null
        var selectionBounds: RectF? = null
        var paragraphInfo = expectedParagraphText
        var notes = ""

        activityRule.scenario.onActivity { activity ->
            try {
                // Get document via textEditorEngine
                val document = viewModel.textEditorEngine.getDocument()
                val section = document.sections.firstOrNull()
                val paragraph = section?.paragraphs?.firstOrNull()

                if (paragraph != null) {
                    val text = paragraph.getText()
                    paragraphInfo = "P[0]: \"${text.take(50)}${if (text.length > 50) "..." else ""}\""

                    // Get current cursor position (which is the selection in MVP Phase 1)
                    val cursorPos = viewModel.textEditorEngine.getCursorPosition()
                    val startOffset = 0  // MVP: Full paragraph selection
                    val endOffset = text.length

                    Log.d(TAG, "Selection: [$startOffset, $endOffset] (full paragraph)")

                    // Get selection bounds from LayoutEngine
                    val boundsEMU: RectEMU? = viewModel.layoutEngine.getSelectionBounds(
                        paragraph = paragraph,
                        startOffset = startOffset,
                        endOffset = endOffset
                    )

                    if (boundsEMU != null) {
                        // Convert EMU to screen pixels
                        selectionBounds = emuToScreenRect(boundsEMU)
                        Log.d(TAG, "Selection Bounds (screen px): $selectionBounds")
                    }
                } else {
                    Log.w(TAG, "No paragraph found")
                    paragraphInfo = "(no paragraph)"
                    notes += "No paragraph. "
                }

                // Try to get Context Menu position
                // Note: This is challenging because PopupWindow doesn't expose its actual position easily
                // We would need to either:
                // 1. Add instrumentation to PopupWindowContextMenuView to expose position
                // 2. Use reflection to access PopupWindow internal position
                // 3. Use UI Automator to find the menu view and get its screen coordinates

                // For now, we'll use the selection bounds center as proxy
                if (selectionBounds != null) {
                    contextMenuPoint = PointF(
                        selectionBounds!!.centerX(),
                        selectionBounds!!.top - 100f  // Approximate menu offset
                    )
                    notes += "Context Menu position is approximated. "
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error measuring position", e)
                notes += "Error: ${e.message}. "
            }
        }

        // Calculate delta
        val deltaX = if (contextMenuPoint != null) {
            contextMenuPoint.x - longPressPoint.x
        } else {
            Float.NaN
        }

        val deltaY = if (contextMenuPoint != null) {
            contextMenuPoint.y - longPressPoint.y
        } else {
            Float.NaN
        }

        val distance = if (contextMenuPoint != null) {
            sqrt(deltaX * deltaX + deltaY * deltaY)
        } else {
            Float.NaN
        }

        val result = when {
            contextMenuPoint == null -> "FAIL - Menu Not Shown"
            distance < 200f -> "PASS - Good accuracy"
            distance < 400f -> "MARGINAL - Needs improvement"
            else -> "FAIL - Poor accuracy"
        }

        return MeasurementData(
            testName = testName,
            longPressPoint = longPressPoint,
            contextMenuPoint = contextMenuPoint,
            selectionBounds = selectionBounds,
            paragraphInfo = paragraphInfo,
            screenPosition = screenPosition,
            deltaX = deltaX,
            deltaY = deltaY,
            distance = distance,
            result = result,
            notes = notes
        )
    }

    /**
     * Helper: RectEMU를 화면 픽셀 RectF로 변환
     */
    private fun emuToScreenRect(rectEMU: RectEMU): RectF {
        // EMU to px conversion: 1 inch = 914400 EMU = 160 px (at mdpi)
        val emuToPx = 160f / 914400f

        return RectF(
            rectEMU.left.toFloat() * emuToPx,
            rectEMU.top.toFloat() * emuToPx,
            rectEMU.right.toFloat() * emuToPx,
            rectEMU.bottom.toFloat() * emuToPx
        )
    }

    /**
     * Helper: 특정 좌표에서 클릭/Long Click 수행
     */
    private fun clickXY(x: Float, y: Float, isLongClick: Boolean = false) =
        GeneralClickAction(
            if (isLongClick) Tap.LONG else Tap.SINGLE,
            { view ->
                val screenPos = IntArray(2)
                view.getLocationOnScreen(screenPos)
                floatArrayOf(screenPos[0] + x, screenPos[1] + y)
            },
            Press.FINGER,
            0,
            0
        )

    /**
     * Print final summary of all measurements
     */
    private fun printSummary() {
        Log.d(TAG, "\n\n")
        Log.d(TAG, "╔════════════════════════════════════════════════════════════════╗")
        Log.d(TAG, "║       CONTEXT MENU POSITION PRECISION TEST SUMMARY            ║")
        Log.d(TAG, "╚════════════════════════════════════════════════════════════════╝")
        Log.d(TAG, "")
        Log.d(TAG, "Total Test Cases: ${measurements.size}")
        Log.d(TAG, "")

        val passCount = measurements.count { it.result.startsWith("PASS") }
        val failCount = measurements.count { it.result.startsWith("FAIL") }
        val marginalCount = measurements.count { it.result.startsWith("MARGINAL") }

        Log.d(TAG, "Results Summary:")
        Log.d(TAG, "  ✅ PASS:     $passCount")
        Log.d(TAG, "  ⚠️ MARGINAL: $marginalCount")
        Log.d(TAG, "  ❌ FAIL:     $failCount")
        Log.d(TAG, "")

        if (measurements.isNotEmpty()) {
            val validDistances = measurements.mapNotNull {
                if (it.distance.isNaN()) null else it.distance
            }

            if (validDistances.isNotEmpty()) {
                val avgDistance = validDistances.average()
                val maxDistance = validDistances.maxOrNull() ?: 0f
                val minDistance = validDistances.minOrNull() ?: 0f

                Log.d(TAG, "Distance Statistics:")
                Log.d(TAG, "  Average: %.2f px".format(avgDistance))
                Log.d(TAG, "  Maximum: %.2f px".format(maxDistance))
                Log.d(TAG, "  Minimum: %.2f px".format(minDistance))
                Log.d(TAG, "")
            }
        }

        Log.d(TAG, "Detailed Results:")
        Log.d(TAG, "")

        measurements.forEach { measurement ->
            Log.d(TAG, measurement.toLogString())
        }

        Log.d(TAG, "")
        Log.d(TAG, "╔════════════════════════════════════════════════════════════════╗")
        Log.d(TAG, "║                      END OF SUMMARY                            ║")
        Log.d(TAG, "╚════════════════════════════════════════════════════════════════╝")
    }
}
