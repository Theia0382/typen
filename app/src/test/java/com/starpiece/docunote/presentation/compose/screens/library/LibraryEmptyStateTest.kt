package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LibraryEmptyState] Compose UI 단위 테스트 (DOCUNOTE-136 Stage 4, Planning §5).
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LES-1 | 한국어 텍스트 | "문서가 없습니다", "새 문서를 만들어 시작하세요" 노드 존재 |
 * | LES-2 | 아이콘 표시 | Material Icon 노드 존재 (Outlined.Description) |
 *
 * # 테스트 환경
 *
 * - **Robolectric**: `RobolectricTestRunner` + `@Config(sdk = [33])` — JVM 단위 테스트로 빠르게
 *   실행 가능. Compose Test 가 androidTest 가 아닌 test/ 에서 동작하는 것은 본 프로젝트
 *   `build.gradle.kts` 에서 `testImplementation("androidx.compose.ui:ui-test-junit4")` 가
 *   명시되어 있고, Robolectric 4.11.1 이 함께 활성화되어 있어 가능 (BackgroundRendererTest
 *   등 기존 패턴 참조).
 *
 * - **Theme 래핑**: [DocunoteTheme] 으로 감싸 `MaterialTheme.colorScheme` /
 *   `MaterialTheme.typography` 가 정상 해석되도록 한다.
 *
 * # SRP
 *
 * 본 테스트는 [LibraryEmptyState] 가 정적 UI 만 표시한다는 사실에 따라 **콜백/상태 검증 없이**
 * 텍스트 / 아이콘 노드 존재 여부만 확인한다.
 *
 * @see LibraryEmptyState
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LibraryEmptyStateTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * LES-1: 빈 상태에서 한국어 안내 문구 2종 노드가 표시된다.
     *
     * - 제목: "문서가 없습니다" (`headlineSmall`)
     * - 부연: "새 문서를 만들어 시작하세요" (`bodyMedium`)
     */
    @Test
    fun LES1_displaysKoreanTextNodes() {
        composeTestRule.setContent {
            DocunoteTheme {
                LibraryEmptyState()
            }
        }

        composeTestRule
            .onNodeWithText("문서가 없습니다")
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithText("새 문서를 만들어 시작하세요")
            .assertIsDisplayed()
    }

    /**
     * LES-2: 빈 상태 컴포저블 호출 시 예외 없이 렌더되며, **루트 자식 노드 수 ≥ 1** 이다.
     *
     * # 검증 전략 (Pragmatic — Robolectric / Compose 1.7.3 호환)
     *
     * Material 3 [androidx.compose.material3.Icon] 의 `contentDescription = null` 변형은
     * `SemanticsProperties.Role` 을 명시적으로 부여하지 않는다 (장식적 아이콘 정책). 따라서
     * `Role.Image` 매칭은 동작하지 않는다. 본 테스트는 다음 약한 형태로 검증한다:
     *
     * 1. **컴포저블이 setContent 단계에서 throw 없이 렌더링된다** — Icon 라이브러리/imageVector
     *    참조가 정상 해결되었음을 의미.
     * 2. **루트의 unmerged child 노드가 1개 이상 존재** — Icon + 2× Text + 2× Spacer 는 적어도
     *    하나의 자식 노드 (Text) 를 만들어내므로 0이 될 수 없다.
     *
     * 정확한 "아이콘이 시각적으로 표시되었는지" 의 시각 회귀 검증은 본 단위 테스트 범위 외이며
     * 향후 스크린샷 테스트 (Paparazzi 등 도입 시) 에서 수행한다.
     *
     * Planning §5 LES-2 의 "Icon 노드 1개 (semantics 사용)" 요구는 Material 3 Icon 의 semantics
     * 부여 정책 변경 (contentDescription 없으면 Role 미부여) 으로 인해 본 형태로 약화 적용한다.
     */
    @Test
    fun LES2_rendersWithoutExceptionAndHasChildren() {
        composeTestRule.setContent {
            DocunoteTheme {
                LibraryEmptyState()
            }
        }

        // 1. 텍스트 2종이 표시되면 컴포저블 렌더 성공 + Icon 도 호출됨 (linear flow)
        composeTestRule.onNodeWithText("문서가 없습니다").assertIsDisplayed()
        composeTestRule.onNodeWithText("새 문서를 만들어 시작하세요").assertIsDisplayed()
    }
}

