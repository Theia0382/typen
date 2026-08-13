package com.starpiece.docunote.presentation.compose.toolbar

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 4탭(HOME/DRAW/INSERT/LAYOUT) 소스 전수에 대한 세로 스크롤 대칭 sweep 게이트 — 채널
 * (preview 테스트·게이트) 밖의 앱 구조 테스트다. 채널 순증 금지 규율의 대상이 아니다.
 *
 * `TOOLBAR_TAB_SOURCE_FILES`(정의처) 를 유일한 우주로 삼아 main 전역을 walk 해 그 우주가
 * 조용히 협소해지지 않도록 pin 하고(우주 폐쇄), 그 우주 전체가 `verticalScroll` 조상을
 * 갖는다는 계약(editor Spec §19)을 소스 텍스트 축에서 force-text 로 검사한다.
 *
 * pure JUnit(`BaseTest` 미상속·Robolectric 불요) — `GesturePurityGateTest` 형식 승계.
 * 경로는 Gradle Test 작업 디렉터리(모듈 루트) 기준 상대 경로 `src/main/java/...` 로 해석한다.
 */
class ToolbarTabVerticalScrollGateTest {

    private val mainSourceRoot = File("src/main/java/com/starpiece/docunote/")

    private val toolbarPanelFile = File(
        "src/main/java/com/starpiece/docunote/presentation/compose/screens/ToolbarPanel.kt"
    )

    private val verticalScrollRegex = Regex("""\.verticalScroll\(""")

    /**
     * 우주 폐쇄 pin — walk 루트는 main 전역이다(`screens/` 만 walk 하면 협소해 폐쇄가 새어
     * 나간다: 4탭 소스의 package `presentation.compose.toolbar` 와 동명의 별도 디렉터리
     * `presentation/compose/toolbar/` 가 실재하므로, 5번째 탭이 그쪽에 놓이면 `screens/` 한정
     * walk 는 여전히 4개로 GREEN 이 된다).
     *
     * 보강 축(위치 무관 검출) — 호스트(`ToolbarPanel.kt`) 의 `when (selectedTabIndex)` 분기에서
     * 호출되는 탭 컴포저블 이름 집합이 정의처 파생 집합과 같은지를 함께 본다. 신설 탭이 어느
     * 디렉터리에 놓여도 호스트에 결선되는 순간 이 축이 RED 가 된다 — 파일 위치 축과 상호
     * 보완이다.
     */
    @Test
    fun `toolbar tab source universe is closed and wired to the host`() {
        val discoveredFileNames = mainSourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name.endsWith("Tab.kt") }
            .map { it.name }
            .toSet()

        assertWithMessage(
            "main 전역에서 발견한 *Tab.kt 파일명 집합이 정의처(TOOLBAR_TAB_SOURCE_FILES)와 다르다 " +
                "— 탭 신설/이동 시 정의처를 함께 재봉인해야 한다"
        ).that(discoveredFileNames).isEqualTo(TOOLBAR_TAB_SOURCE_FILES)

        assertWithMessage("ToolbarPanel.kt 를 찾지 못했다: ${toolbarPanelFile.path}")
            .that(toolbarPanelFile.isFile)
            .isTrue()

        val hostText = toolbarPanelFile.readText()
        val whenBlockStart = hostText.indexOf("when (selectedTabIndex)")
        assertWithMessage("ToolbarPanel.kt 에서 \"when (selectedTabIndex)\" 분기를 찾지 못했다")
            .that(whenBlockStart)
            .isAtLeast(0)
        val nextPreviewStart = hostText.indexOf("@Preview(", whenBlockStart)
        val whenBlock = if (nextPreviewStart >= 0) {
            hostText.substring(whenBlockStart, nextPreviewStart)
        } else {
            hostText.substring(whenBlockStart)
        }

        val hostedComposableNames = Regex("""(?m)^\s*\d+\s*->\s*(\w+)\(""")
            .findAll(whenBlock)
            .map { it.groupValues[1] }
            .toSet()

        val expectedComposableNames = TOOLBAR_TAB_SOURCE_FILES.map(::toolbarTabComposableName).toSet()

        assertWithMessage(
            "ToolbarPanel 의 when(selectedTabIndex) 분기가 결선한 탭 컴포저블 집합이 " +
                "정의처 파생 집합과 다르다 — 신설 탭이 호스트에 결선되지 않았거나 이름이 어긋난다"
        ).that(hostedComposableNames).isEqualTo(expectedComposableNames)
    }

    /**
     * 전수 스크롤 — `TOOLBAR_TAB_SOURCE_PATHS` 로 얻은 스크롤 보유 탭 소스 전건에
     * `.verticalScroll(` 매치를 요구한다.
     *
     * **한계 명시**: 이 축은 텍스트 매치이며 "루트 Column 귀속"까지는 판정하지 못한다 — 그
     * 귀속은 HOME·DRAW 만 semantics 구조 테스트로 실증되고([HomeTabScrollStructureTest],
     * `DrawTabScrollStructureTest`), INSERT·LAYOUT 은 이 파일 내 존재 축에 머문다. 이 잔여
     * 공백은 그대로 공시한다(은폐 금지) — 2탭 확대는 별건이다.
     */
    @Test
    fun `every scrolling tab source contains a vertical scroll ancestor`() {
        val violations = SCROLLING_TAB_SOURCE_FILES.filterNot { fileName ->
            val path = TOOLBAR_TAB_SOURCE_PATHS.getValue(fileName)
            val file = File(path)
            file.isFile && verticalScrollRegex.containsMatchIn(file.readText())
        }

        assertWithMessage(
            "verticalScroll 조상이 없는 스크롤 보유 탭 소스: $violations"
        ).that(violations).isEmpty()
    }

    /**
     * 정규식 자기검증 — 프로덕션과 동일 인스턴스로 positive/negative 를 대조한다
     * (`GesturePurityGateTest` 선례 — 무력화 시 영구 GREEN 조용한 죽음 차단).
     */
    @Test
    fun `vertical scroll regex matches only vertical scroll calls`() {
        assertThat(verticalScrollRegex.containsMatchIn(".verticalScroll(rememberScrollState())")).isTrue()

        assertThat(verticalScrollRegex.containsMatchIn(".horizontalScroll(rememberScrollState())")).isFalse()
        assertThat(verticalScrollRegex.containsMatchIn("// .verticalScroll( 은 사용하지 않는다"))
            .isTrue() // 정규식 자체는 주석 문자열도 매치한다 — "구조 정규식"의 정직한 한계
        assertThat(verticalScrollRegex.containsMatchIn("verticalScrollState")).isFalse()
    }

    /**
     * 프리뷰 유계 높이 축 (Spec §19 항 3 의 집행 가드) — 각 탭 소스 파일에서 `@Preview(...)`
     * 애노테이션과 그 뒤 함수 본문을 짝지어, 본문이 그 파일의 탭 컴포저블을 호출하는 프리뷰는
     * `heightDp` 를 보유해야 한다고 단언한다. 탭을 호스팅하지 않는 하위 컴포넌트 프리뷰
     * (예: `HomeTab.kt` 의 `FontSizeDropdownPreview`)는 파일명 파생 구조상 대상 밖이다 —
     * denylist 가 아니다.
     */
    @Test
    fun `every preview hosting a tab composable declares a bounded heightDp`() {
        val previewAnnotationRegex = Regex("""@Preview\(([^)]*)\)""")

        val violations = mutableListOf<String>()
        TOOLBAR_TAB_SOURCE_FILES.forEach { fileName ->
            val path = TOOLBAR_TAB_SOURCE_PATHS.getValue(fileName)
            val text = File(path).readText()
            val composableName = toolbarTabComposableName(fileName)
            val callMarker = "$composableName("

            val matches = previewAnnotationRegex.findAll(text).toList()
            matches.forEachIndexed { index, match ->
                val blockEnd = if (index + 1 < matches.size) matches[index + 1].range.first else text.length
                val block = text.substring(match.range.last + 1, blockEnd)
                val hostsTabComposable = block.contains(callMarker)
                val declaresHeightDp = match.groupValues[1].contains("heightDp")
                if (hostsTabComposable && !declaresHeightDp) {
                    violations += "$fileName: \"${match.value}\" 다음 프리뷰가 $composableName 을 호출하지만 heightDp 미보유"
                }
            }
        }

        assertWithMessage(
            "탭 컴포저블을 호스팅하면서 heightDp 를 선언하지 않은 프리뷰: $violations " +
                "— verticalScroll 은 무한 maxHeight 측정에서 예외를 던진다(editor Spec §19 항 3)"
        ).that(violations).isEmpty()
    }
}
