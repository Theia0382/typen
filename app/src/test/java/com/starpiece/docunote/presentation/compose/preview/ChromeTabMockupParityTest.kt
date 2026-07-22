package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.DrawTab
import com.starpiece.docunote.presentation.compose.toolbar.HomeTab
import com.starpiece.docunote.presentation.compose.toolbar.InsertTab
import com.starpiece.docunote.presentation.compose.toolbar.LayoutTab
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [DesignPreviewChromeMockupGenerator.stageContent] 가 실 chrome 탭 컴포저블의 default 상태를
 * 정확히 미러링하는지 실 노드 semantics 로 검증하는 완전성 오라클.
 *
 * # 매핑 규약 (unmergedTree 열거)
 *
 * | # | 실 노드 측정 | 목업 대응물 | 검출 결함 클래스 |
 * |---|---|---|---|
 * | M1 | Text/EditableText 값 전수(공백 제외) | [DesignPreviewChromeMockupGenerator.stageContent] 부분 문자열 존재 | 라벨·값 누락 |
 * | M2 | Selected=true 이며 텍스트 보유 노드의 텍스트 집합 | `chrome-segment`/`chrome-shape-btn` 의 `--selected` 라벨 집합 | default 선택 편차 |
 * | M3 | Selected=true 노드 총수 | `--selected` 계열 클래스 총수(무텍스트 스와치 포함) | 무텍스트 선택 개수 편차 |
 * | M4 | Role.Switch 노드 수 | `chrome-switch-track` 수 | Switch 누락 |
 * | M5 | ProgressBarRangeInfo 보유 노드 수 | `chrome-slider-track` 수 | Slider 누락 |
 * | M6 | Role.RadioButton 노드 수 | `chrome-swatch`+`chrome-segment`+`chrome-shape-btn` 수 | 팔레트·세그먼트·도형 grid 누락 |
 * | M7 | (SSoT 보조) 선택 [ColorButton] 의 `colorButton-{ARGB}` testTag | `chrome-swatch--selected` 의 background hex | 선택 색상 편차 |
 *
 * M1 의 방향성은 실 노드 → 목업(누락형 봉인)이다. 세그먼트의 "✓ " 접두는 contains 매치에 무해하다
 * (실 텍스트 "실선" ⊆ 목업 "✓ 실선").
 *
 * # 정직한 한계
 *
 * - `contentDescription` 은 매핑 제외 — 아이콘은 근사 글리프라 문자열 대응이 불가하다. 아이콘
 *   단독 버튼(HOME Bold/Italic/Underline/Strikethrough)은 텍스트도 Role 도 없어 M1~M6 어느
 *   항목으로도 커버되지 않는다.
 * - [androidx.compose.material3.HorizontalDivider] 는 semantics 에 노출되지 않는다 — divider
 *   충실도는 [DesignPreviewChromeMockupGeneratorTest] 의 별도 리터럴 게이트가 담당한다.
 * - 드롭다운은 닫힌 상태 값 텍스트만 열거한다(목업도 닫힌 상태 — 대응 정합).
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33])` +
 * `createComposeRule` — [com.starpiece.docunote.presentation.compose.screens.editor.EditorAppBarTest]
 * 와 동일 소스셋 선례.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ChromeTabMockupParityTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** 실 노드 semantics 로부터 추출한, 목업과 대조할 최소 지표 집합. */
    private data class ParityMetrics(
        val texts: List<String>,
        val selectedTextedLabels: Set<String>,
        val selectedTotal: Int,
        val switchCount: Int,
        val sliderCount: Int,
        val radioButtonCount: Int,
        val selectedSwatchHexes: Set<String>
    )

    private fun SemanticsNode.flatten(): List<SemanticsNode> {
        val result = mutableListOf(this)
        children.forEach { result += it.flatten() }
        return result
    }

    private fun computeMetrics(root: SemanticsNode): ParityMetrics {
        val nodes = root.flatten()

        val texts = nodes.flatMap { node ->
            buildList {
                node.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
                node.config.getOrNull(SemanticsProperties.EditableText)?.let { add(it.text) }
            }
        }.map { it.trim() }.filter { it.isNotEmpty() }

        val selectedNodes = nodes.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }

        // 라벨 Text 는 selectable 노드 자신이 아니라 자식 노드(버튼 내부 Text 컴포저블)에 실린다
        // (unmergedTree 이므로 부모·자식이 병합되지 않는다) — 서브트리 전체에서 Text 를 모은다.
        val selectedTextedLabels = selectedNodes.mapNotNull { node ->
            node.flatten().flatMap { descendant ->
                descendant.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()
            }.joinToString(separator = "").trim().ifEmpty { null }
        }.toSet()

        val switchCount = nodes.count { it.config.getOrNull(SemanticsProperties.Role) == Role.Switch }
        val sliderCount = nodes.count { it.config.contains(SemanticsProperties.ProgressBarRangeInfo) }
        val radioButtonCount = nodes.count { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }

        val selectedSwatchHexes = selectedNodes.mapNotNull { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)
                ?.takeIf { it.startsWith("colorButton-") }
                ?.removePrefix("colorButton-")
                ?.let { "#" + it.substring(2) } // ARGB 8자리(AARRGGBB) 중 뒤 6자리 = RRGGBB
        }.toSet()

        return ParityMetrics(
            texts = texts,
            selectedTextedLabels = selectedTextedLabels,
            selectedTotal = selectedNodes.size,
            switchCount = switchCount,
            sliderCount = sliderCount,
            radioButtonCount = radioButtonCount,
            selectedSwatchHexes = selectedSwatchHexes
        )
    }

    private fun String.countClassToken(token: String): Int =
        Regex("class=\"${Regex.escape(token)}(?:\"|\\s)").findAll(this).count()

    private fun String.selectedLabels(baseClass: String): Set<String> =
        Regex("class=\"${Regex.escape(baseClass)} ${Regex.escape(baseClass)}--selected\"[^>]*>([^<]+)<")
            .findAll(this)
            .map { it.groupValues[1].removePrefix("✓ ").trim() }
            .toSet()

    private fun String.selectedSwatchBackgrounds(): Set<String> =
        Regex("""chrome-swatch chrome-swatch--selected"[^>]*background:(#[0-9A-Fa-f]{6})""")
            .findAll(this)
            .map { it.groupValues[1].uppercase() }
            .toSet()

    private fun verifyParity(variant: DesignPreviewChromeMockupGenerator.ChromeStageVariant) {
        composeTestRule.waitForIdle()
        val metrics = computeMetrics(composeTestRule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        val mockup = DesignPreviewChromeMockupGenerator.stageContent(variant)

        for (text in metrics.texts) {
            assertWithMessage("M1 누락 — 실 노드 텍스트 \"$text\" 가 ${variant.name} 목업에 없다")
                .that(mockup)
                .contains(text)
        }

        val mockupSelectedLabels = mockup.selectedLabels("chrome-segment") + mockup.selectedLabels("chrome-shape-btn")
        assertWithMessage("M2 — ${variant.name} 선택 라벨 집합 불일치")
            .that(mockupSelectedLabels)
            .isEqualTo(metrics.selectedTextedLabels)

        val mockupSelectedTotal = Regex("chrome-swatch--selected").findAll(mockup).count() +
            Regex("chrome-segment--selected").findAll(mockup).count() +
            Regex("chrome-shape-btn--selected").findAll(mockup).count()
        assertWithMessage("M3 — ${variant.name} 총 선택 노드 수 불일치")
            .that(mockupSelectedTotal)
            .isEqualTo(metrics.selectedTotal)

        assertWithMessage("M4 — ${variant.name} Switch 수 불일치")
            .that(mockup.countClassToken("chrome-switch-track"))
            .isEqualTo(metrics.switchCount)

        assertWithMessage("M5 — ${variant.name} Slider 수 불일치")
            .that(Regex("chrome-slider-track").findAll(mockup).count())
            .isEqualTo(metrics.sliderCount)

        val mockupRadioButtons = mockup.countClassToken("chrome-swatch") +
            mockup.countClassToken("chrome-segment") +
            mockup.countClassToken("chrome-shape-btn")
        assertWithMessage("M6 — ${variant.name} RadioButton 수 불일치")
            .that(mockupRadioButtons)
            .isEqualTo(metrics.radioButtonCount)

        assertWithMessage("M7 — ${variant.name} 선택 스와치 색상 불일치")
            .that(mockup.selectedSwatchBackgrounds())
            .isEqualTo(metrics.selectedSwatchHexes)
    }

    private fun setContentAndVerify(
        variant: DesignPreviewChromeMockupGenerator.ChromeStageVariant,
        content: @Composable () -> Unit
    ) {
        composeTestRule.setContent { DocunoteTheme { content() } }
        verifyParity(variant)
    }

    @Test
    fun homeDefault_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT) {
            HomeTab(
                isBold = false,
                isItalic = false,
                isUnderline = false,
                isStrikethrough = false,
                currentFontSize = SimpleTextFormat().fontSize,
                currentFormat = SimpleTextFormat(),
                onFormatChanged = {},
                onFontSizeChanged = {},
                onAlignmentChanged = {},
                onColorSelected = {}
            )
        }
    }

    @Test
    fun drawDefault_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_DEFAULT) {
            DrawTab(
                currentInputMode = InputMode.HandwritingInput,
                currentPenConfig = PenConfig.default(),
                fingerAsPenEnabled = true,
                onInputModeChanged = {},
                onPenConfigChanged = {},
                onFingerAsPenEnabledChanged = {}
            )
        }
    }

    @Test
    fun insertDefault_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT) {
            InsertTab(
                currentInputMode = InputMode.TextInput,
                selectedShapeType = ShapeType.RECTANGLE,
                currentShapeStyle = ShapeStyle.DEFAULT,
                onShapeTypeChanged = {},
                onShapeStyleChanged = {}
            )
        }
    }

    @Test
    fun layoutDefault_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.LAYOUT_DEFAULT) {
            LayoutTab(
                currentPageSettings = PageSettings.DEFAULT,
                onPageSettingsChanged = {}
            )
        }
    }
}
