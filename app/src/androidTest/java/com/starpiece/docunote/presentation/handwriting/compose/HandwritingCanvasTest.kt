package com.starpiece.docunote.presentation.handwriting.compose

import android.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * HandwritingCanvas Compose UI 테스트
 *
 * Phase 3 Stage 3: Composable 렌더링 검증
 *
 * **테스트 범위**:
 * - HandwritingCanvas Composable 렌더링
 * - 빈 캔버스 렌더링
 * - 단일 스트로크 렌더링
 * - 여러 스트로크 렌더링
 * - InProgressStrokesView 통합
 *
 * **실행 방법**:
 * ```bash
 * # Direct ADB execution (DevContainer 환경)
 * ./gradlew assembleDebugAndroidTest
 * adb install -r app/build/outputs/apk/debug/app-debug.apk
 * adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
 * adb shell am instrument -w -r \
 *   -e class com.starpiece.docunote.presentation.handwriting.compose.HandwritingCanvasTest \
 *   com.starpiece.docunote.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 *
 * **참고 사항**:
 * - Android Ink API는 실제 디바이스/에뮬레이터 필요
 * - Preview는 Android Studio에서 확인
 * - Compose Test는 UI 렌더링 검증만 수행
 */
@RunWith(AndroidJUnit4::class)
class HandwritingCanvasTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 테스트: 빈 캔버스 렌더링
     *
     * 스트로크가 없는 상태에서 정상적으로 렌더링되는지 확인합니다.
     */
    @Test
    fun handwritingCanvas_empty_renders() {
        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = emptyList(),
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 160f
                )
            }
        }

        // 캔버스가 렌더링되었는지 확인
        // InProgressStrokes는 content description이 없으므로 렌더링 성공만 확인
        composeTestRule.waitForIdle()
    }

    /**
     * 테스트: 단일 스트로크 렌더링
     *
     * 하나의 스트로크가 정상적으로 렌더링되는지 확인합니다.
     */
    @Test
    fun handwritingCanvas_singleStroke_renders() {
        val testStroke = Stroke(
            id = "test-1",
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 2.0f
        ).apply {
            addPoint(StrokePoint(x = 0, y = 0, pressure = 1.0f))
            addPoint(StrokePoint(x = 1000000, y = 1000000, pressure = 1.0f))
        }

        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = listOf(testStroke),
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 160f
                )
            }
        }

        composeTestRule.waitForIdle()
    }

    /**
     * 테스트: 여러 스트로크 렌더링
     *
     * 다양한 펜 타입의 스트로크가 정상적으로 렌더링되는지 확인합니다.
     */
    @Test
    fun handwritingCanvas_multipleStrokes_renders() {
        val penStroke = Stroke(
            id = "pen",
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 2.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 200000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 200000, pressure = 1.0f))
        }

        val pressurePenStroke = Stroke(
            id = "pressure",
            penType = PenType.PRESSURE_PEN,
            color = Color.BLUE,
            baseWidth = 3.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 400000, pressure = 0.3f))
            addPoint(StrokePoint(x = 500000, y = 400000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 400000, pressure = 0.5f))
        }

        val highlighterStroke = Stroke(
            id = "highlighter",
            penType = PenType.HIGHLIGHTER,
            color = Color.YELLOW,
            baseWidth = 4.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 600000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 600000, pressure = 1.0f))
        }

        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = listOf(penStroke, pressurePenStroke, highlighterStroke),
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 160f
                )
            }
        }

        composeTestRule.waitForIdle()
    }

    /**
     * 테스트: 스트로크 추가 후 재렌더링
     *
     * InkStrokeManager를 사용하여 스트로크를 동적으로 추가하고
     * 재렌더링되는지 확인합니다.
     */
    @Test
    fun handwritingCanvas_addStroke_recomposes() {
        val manager = InkStrokeManager()

        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = manager.strokes,
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 160f
                )
            }
        }

        // 초기 상태 확인 (빈 캔버스)
        composeTestRule.waitForIdle()

        // 스트로크 추가
        composeTestRule.runOnUiThread {
            val newStroke = Stroke(
                id = "new-stroke",
                penType = PenType.PEN,
                color = Color.BLACK,
                baseWidth = 2.0f
            ).apply {
                addPoint(StrokePoint(x = 0, y = 0, pressure = 1.0f))
                addPoint(StrokePoint(x = 500000, y = 500000, pressure = 1.0f))
            }
            manager.addStroke(newStroke)
        }

        // 재렌더링 확인
        composeTestRule.waitForIdle()
    }

    /**
     * 테스트: 다양한 DPI 렌더링
     *
     * 서로 다른 DPI에서 정상적으로 렌더링되는지 확인합니다.
     */
    @Test
    fun handwritingCanvas_variousDPI_renders() {
        val testStroke = Stroke(
            id = "test-dpi",
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 2.0f
        ).apply {
            addPoint(StrokePoint(x = 0, y = 0, pressure = 1.0f))
            addPoint(StrokePoint(x = 1000000, y = 1000000, pressure = 1.0f))
        }

        // 160 DPI (MDPI)
        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = listOf(testStroke),
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 160f
                )
            }
        }
        composeTestRule.waitForIdle()

        // 320 DPI (XHDPI)
        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = listOf(testStroke),
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 320f
                )
            }
        }
        composeTestRule.waitForIdle()

        // 480 DPI (XXHDPI)
        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = listOf(testStroke),
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 480f
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /**
     * 테스트: 다양한 펜 굵기 렌더링
     *
     * 서로 다른 굵기의 스트로크가 정상적으로 렌더링되는지 확인합니다.
     */
    @Test
    fun handwritingCanvas_variousWidths_renders() {
        val thinStroke = Stroke(
            id = "thin",
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 1.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 200000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 200000, pressure = 1.0f))
        }

        val mediumStroke = Stroke(
            id = "medium",
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 5.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 400000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 400000, pressure = 1.0f))
        }

        val thickStroke = Stroke(
            id = "thick",
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 10.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 600000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 600000, pressure = 1.0f))
        }

        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = listOf(thinStroke, mediumStroke, thickStroke),
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 160f
                )
            }
        }

        composeTestRule.waitForIdle()
    }

    /**
     * 테스트: 다양한 색상 렌더링
     *
     * 서로 다른 색상의 스트로크가 정상적으로 렌더링되는지 확인합니다.
     */
    @Test
    fun handwritingCanvas_variousColors_renders() {
        val blackStroke = Stroke(
            id = "black",
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 2.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 200000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 200000, pressure = 1.0f))
        }

        val redStroke = Stroke(
            id = "red",
            penType = PenType.PEN,
            color = Color.RED,
            baseWidth = 2.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 400000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 400000, pressure = 1.0f))
        }

        val blueStroke = Stroke(
            id = "blue",
            penType = PenType.PEN,
            color = Color.BLUE,
            baseWidth = 2.0f
        ).apply {
            addPoint(StrokePoint(x = 100000, y = 600000, pressure = 1.0f))
            addPoint(StrokePoint(x = 900000, y = 600000, pressure = 1.0f))
        }

        composeTestRule.setContent {
            DocunoteTheme {
                HandwritingCanvas(
                    strokes = listOf(blackStroke, redStroke, blueStroke),
                    currentPenType = PenType.PEN,
                    currentColor = Color.BLACK,
                    currentWidth = 2.0f,
                    dpi = 160f
                )
            }
        }

        composeTestRule.waitForIdle()
    }
}
