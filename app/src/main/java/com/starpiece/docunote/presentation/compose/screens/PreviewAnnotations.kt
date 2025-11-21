package com.starpiece.docunote.presentation.compose.preview

import android.content.res.Configuration
import androidx.compose.ui.tooling.preview.Preview

/**
 * Light + Dark 모드를 동시에 프리뷰합니다.
 *
 * 모든 Composable 컴포넌트는 Light/Dark 모드에서 올바르게 렌더링되는지
 * 확인하기 위해 이 Annotation을 사용해야 합니다.
 *
 * **사용 예시**:
 * ```kotlin
 * @LightDarkPreviews
 * @Composable
 * private fun MyButtonPreview() {
 *     DocunoteTheme {
 *         MyButton(text = "Click Me")
 *     }
 * }
 * ```
 */
@Preview(
    name = "Light Mode",
    showBackground = true,
    backgroundColor = 0xFFFFFFFF
)
@Preview(
    name = "Dark Mode",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
    backgroundColor = 0xFF000000
)
annotation class LightDarkPreviews

/**
 * 다양한 폰트 스케일을 프리뷰합니다.
 *
 * 접근성을 고려하여 Normal(1.0f)과 Large(1.5f) 폰트 스케일에서
 * UI가 올바르게 표시되는지 확인합니다.
 *
 * **사용 시나리오**:
 * - 텍스트가 많은 컴포넌트
 * - 레이아웃이 복잡한 컴포넌트
 * - 접근성 테스트가 필요한 컴포넌트
 *
 * **사용 예시**:
 * ```kotlin
 * @FontScalePreviews
 * @Composable
 * private fun MyCardPreview() {
 *     DocunoteTheme {
 *         MyCard(
 *             title = "Title Text",
 *             content = "Body content text"
 *         )
 *     }
 * }
 * ```
 */
@Preview(
    name = "Normal Font (1.0x)",
    fontScale = 1.0f,
    showBackground = true
)
@Preview(
    name = "Large Font (1.5x)",
    fontScale = 1.5f,
    showBackground = true
)
annotation class FontScalePreviews

/**
 * 태블릿 화면 크기를 프리뷰합니다.
 *
 * Docunote는 태블릿 전용 앱이므로 10인치와 12인치 태블릿 화면에서
 * 레이아웃이 올바르게 표시되는지 확인합니다.
 *
 * **화면 크기**:
 * - 10-inch Tablet: 800x1280 dp (가로 모드)
 * - 12-inch Tablet: 1024x1366 dp (가로 모드)
 *
 * **사용 시나리오**:
 * - 화면 전체를 사용하는 컴포넌트
 * - 레이아웃이 화면 크기에 따라 변경되는 컴포넌트
 * - 반응형 디자인 검증
 *
 * **사용 예시**:
 * ```kotlin
 * @TabletPreviews
 * @Composable
 * private fun MyScreenPreview() {
 *     DocunoteTheme {
 *         MyScreen()
 *     }
 * }
 * ```
 */
@Preview(
    name = "10-inch Tablet (800x1280)",
    widthDp = 800,
    heightDp = 1280,
    showBackground = true
)
@Preview(
    name = "12-inch Tablet (1024x1366)",
    widthDp = 1024,
    heightDp = 1366,
    showBackground = true
)
annotation class TabletPreviews

/**
 * 모든 주요 프리뷰 조합을 한 번에 실행합니다.
 *
 * Light/Dark 모드와 Normal/Large 폰트 스케일을 조합하여
 * 4가지 경우를 모두 프리뷰합니다.
 *
 * **주의**: 4개의 프리뷰가 생성되므로 렌더링 시간이 길어질 수 있습니다.
 * 중요한 컴포넌트나 최종 검증 시에만 사용하세요.
 *
 * **사용 시나리오**:
 * - 출시 전 최종 검증
 * - 핵심 UI 컴포넌트
 * - 접근성이 중요한 컴포넌트
 *
 * **사용 예시**:
 * ```kotlin
 * @CompletePreviews
 * @Composable
 * private fun MyImportantComponentPreview() {
 *     DocunoteTheme {
 *         MyImportantComponent()
 *     }
 * }
 * ```
 */
@Preview(
    name = "Light + Normal Font",
    fontScale = 1.0f,
    showBackground = true,
    backgroundColor = 0xFFFFFFFF
)
@Preview(
    name = "Light + Large Font",
    fontScale = 1.5f,
    showBackground = true,
    backgroundColor = 0xFFFFFFFF
)
@Preview(
    name = "Dark + Normal Font",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    fontScale = 1.0f,
    showBackground = true,
    backgroundColor = 0xFF000000
)
@Preview(
    name = "Dark + Large Font",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    fontScale = 1.5f,
    showBackground = true,
    backgroundColor = 0xFF000000
)
annotation class CompletePreviews
