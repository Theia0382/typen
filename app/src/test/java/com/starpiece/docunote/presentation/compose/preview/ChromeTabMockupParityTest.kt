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
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineStyle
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
 * [DesignPreviewChromeMockupGenerator.stageContent] 가 실 chrome 탭 콘텐츠(스코프: 탭
 * 컴포저블 4종 — HOME/DRAW/INSERT/LAYOUT)의 상태를 정확히 미러링하는지 실 노드 semantics
 * 로 검증하는 **탭 콘텐츠 상태 parity 오라클**.
 *
 * 화면 구조 완전성(패널·클래스 존재·개수)은 `DesignPreviewStructureManifestGateTest` 소관이고,
 * Editor AppBar 콘텐츠는 `EditorAppBarMockupParityTest` 소관이다 — 본 파일은 탭 컴포저블
 * 4종의 상태 parity만 검증한다.
 *
 * default 4 variant(HOME/DRAW/INSERT/LAYOUT)에 형광펜·지우개·단색 채우기·이미지 선택·
 * 사용자 정의 여백 5종 상태 변형을 더한 9 variant 전체를 대상으로 한다. 각 변형은 실
 * 도메인 전이 함수([PenConfig.withPenType] / [ShapeStyle.withFillType] 등)를 그대로 경유해
 * 상태를 조성한다 — 실기기 default 재현이 곧 mockup 의 SSoT 파생이다.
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
 * M1 의 방향성은 실 노드 → 목업(누락형 봉인)이다. 선택 세그먼트의 접두는 SVG Check 아이콘
 * (DOM 상 라벨 뒤·row-reverse 시각 반전)이라 라벨 텍스트 자체는 접두 없이 그대로 노출된다
 * (실 텍스트 "실선" == 목업 라벨 "실선").
 *
 * # 정직한 한계
 *
 * - `contentDescription` 은 매핑 제외 — 아이콘은 근사 글리프라 문자열 대응이 불가하다. 아이콘
 *   단독 버튼(HOME Bold/Italic/Underline/Strikethrough)은 텍스트도 Role 도 없어 M1~M6 어느
 *   항목으로도 커버되지 않는다.
 * - [androidx.compose.material3.HorizontalDivider] 는 semantics 에 노출되지 않는다 — divider
 *   충실도는 [DesignPreviewChromeMockupGeneratorTest] 의 별도 리터럴 게이트가 담당한다.
 * - 드롭다운은 닫힌 상태 값 텍스트만 열거한다(목업도 닫힌 상태 — 대응 정합).
 * - **명시 미러링 예외 1건 — INSERT 페이지 관리 2버튼** ([MOCKUP_UNMIRRORED_TEXTS]). 상세와
 *   존치 근거는 그 상수의 KDoc 이 소유하며, 예외 목록이 낡으면(= 실 노드에서 사라지면)
 *   [verifyParity] 가 실패한다.
 * - **역방향 명시 예외 1건 — 동결 목업 전용 텍스트** ([MOCKUP_ONLY_TEXTS]). "페이지 나누기"는
 *   실 UI 버튼이 제거된 뒤에도 동결 목업 emit 이 계속 소비한다. [verifyParity] 가 등재
 *   variant 범위 안에서는 목업 실재를, 전 variant 에서는 실 노드 부재를 함께 단언해 소실·
 *   재출현 양방향으로 낡지 않게 한다.
 * - LAYOUT 탭의 사용자 정의 용지(CUSTOM) 상태 — 방향 세그먼트 숨김 + 폭·높이 2필드 표출 —
 *   는 미러 대상이 아니다. 이 클래스가 대조하는 LAYOUT 목업 host 두 곳은 전부 고정 용지
 *   프리셋이라 그 상태에서는 방향 세그먼트가 그대로 그려지고 2필드는 열리지 않는다 —
 *   INSERT 페이지 관리 2버튼과 같은 처분으로, 침묵하는 구멍이 아니라 이름 붙은 구멍으로
 *   등재한다. 다만 [MOCKUP_UNMIRRORED_TEXTS] 에는 넣지 않는다 — 그 집합은 "실 노드는
 *   존재하는데 목업만 침묵" 을 재는 예외라 실 노드 존재를 전제하는데, 고정 프리셋 host
 *   에는 폭·높이 노드 자체가 렌더되지 않아 그 전제가 성립하지 않는다(넣으면 노드 부재로
 *   [verifyParity] 가 RED 가 된다). 이 프리셋 상태 불변은 `LayoutTabPageSizeInputTest` 의
 *   보조 가드(T46)가 별도로 봉인한다.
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

    private val chromeMockup = DesignPreviewChromeMockupGenerator(DesignPreviewProfile.BASE)

    companion object {
        /**
         * M1(실 노드 텍스트 → 목업 존재) 오라클의 **명시 미러링 예외** — INSERT 탭 페이지 관리
         * 2버튼.
         *
         * # 왜 예외인가
         *
         * design-preview chrome 채널은 목업 HTML 을 실 chrome 의 근사 미러로 emit 하는 데 그치지
         * 않고, 그 emit 결과 위에 **세로 리듬 px pin**(`ChromeControlDimensionParityTest` 의
         * CY 계열 손계산 체인) · **45조합 기하 엔진 게이트**(`DesignPreviewGeometryEngine*`) ·
         * **행 census 참조**(`RowRecorderGeometryReferenceTest`,
         * `ChromeFontScaleLineCountProbeTest`) · **커밋본 byte 동일 산출물**
         * (`docs/design-preview/index.html`, 서브셋 폰트 cmap census) 이 층층이 얹힌 보정
         * 생태계다. INSERT 탭 콘텐츠에 행 3 개를 넣으면 그 아래 전 요소의 top 이 이동해 이
         * 생태계 전반의 리터럴을 함께 재산출해야 하며(실측: 목업 미러링만 반영했을 때 preview
         * 계열에서 30건 이상이 RED 로 전환), 그 재산출은 커밋 산출물 재발행을 동반하는 채널
         * 운영 작업이다.
         *
         * 채널 자체는 이미 동결된 상태이므로, 그 재보정은 함께 수행하지 않고 **누락을 명시
         * 등재**한다 — 침묵하는 구멍이 아니라 이름이 붙은 구멍으로 남기고, 채널 갱신은 별도
         * 채널 운영 작업으로 둔다.
         *
         * # 예외가 낡지 않도록
         *
         * [verifyParity] 는 이 목록의 각 항목이 **실제로 실 노드에 존재함**을 함께 단언한다 —
         * 실 chrome 에서 이 버튼들이 사라지거나 라벨이 바뀌면 예외 자체가 RED 로 표면화되어
         * 목록이 조용히 썩지 않는다.
         */
        private val MOCKUP_UNMIRRORED_TEXTS = setOf(
            "새 페이지 삽입",
            "페이지 삭제"
        )

        /**
         * M1 오라클의 **역방향 명시 예외** — [MOCKUP_UNMIRRORED_TEXTS]와 반대 방향으로, 동결
         * 목업에는 남아 있으나 실 chrome 에는 없는 텍스트.
         *
         * # 왜 예외인가
         *
         * "페이지 나누기" 는 INSERT 탭의 페이지 분할 버튼 라벨이었다. 그 실 UI 버튼이
         * 제거된 뒤에도, [ChromeTabMockupParityTest] 가 대조하는 동결 목업
         * ([DesignPreviewChromeMockupGenerator.stageContent])은 여전히 그 버튼을 emit 한다
         * (`DesignPreviewChromeMockupGenerator.kt:2528`) — 세로 리듬 px pin·45조합 기하 엔진
         * 게이트·행 census·커밋본 byte 동일 산출물이 층층이 얹힌 [MOCKUP_UNMIRRORED_TEXTS]와
         * 동일한 동결 생태계이기 때문이다(재발행은 별도 채널 운영 작업이 담당한다).
         *
         * 이 잔존이 조용한 구멍이 아니라 이름 붙은 구멍이 되도록, 동결 결합체 전수를
         * 여기 명시한다: `docs/design-preview/index.html`(30회) + 동결 ledger 3종
         * (`dn-rv-ledger-full-*.json` 각 15회) + census 행 `ChromeFontScaleLineCounts.kt`
         * `insert.pageBreakButton` + `chrome-font-scale-line-counts.json`(동결 채취물) +
         * androidTest 하니스 `ChromeFontScaleLineCountHarnessTest.kt:440`(무증상 잔존 —
         * 실행 시에만 RED) + 목업 emit `DesignPreviewChromeMockupGenerator.kt:2528` +
         * 아이콘 provenance 게이트의 `MOCKUP_ONLY_ICON_CONSTANTS` 예외
         * ([DesignPreviewIconProvenanceGateTest]). 이 목록은 차기 채널 재기준화 이슈가
         * 일괄 해소할 입력이다.
         *
         * # 예외가 낡지 않도록
         *
         * [verifyParity] 가 이 집합의 각 항목에 대해 ⑴ [MOCKUP_ONLY_TEXTS_VARIANT_SCOPE] 에
         * 등재된 variant 범위 안에서는 목업 실재를(사라지면 동결 결합체가 흔들렸다는 신호),
         * ⑵ **전 variant 무조건**으로 실 노드 부재를(재출현하면 UI 가 되살아났다는 신호)
         * 함께 단언한다. 스코프 자체의 신선도는 [MOCKUP_ONLY_TEXTS_VARIANT_SCOPE] 의 KDoc이
         * 소유한다 — 장래 `INSERT_` variant 추가 시 손열거 스코프가 조용히 뒤처지지 않도록
         * 그 등호 단언을 그 상수 자신이 [verifyParity] 밖에서 기계로 확인한다.
         */
        private val MOCKUP_ONLY_TEXTS = setOf("페이지 나누기")

        /**
         * [MOCKUP_ONLY_TEXTS] 각 항목이 목업에 실재해야 하는 variant 범위 — "페이지 나누기"는
         * 생성기의 `nonScrollingTabRecords`(`InsertTab.kt` 사상)와 동형으로 INSERT 계열
         * 3변형에만 emit 된다([DesignPreviewChromeMockupGenerator.ChromeStageVariant]
         * `INSERT_DEFAULT`/`INSERT_SOLID_FILL`/`INSERT_IMAGE_SELECTED`). 그 밖의 variant 는
         * 이 스코프 밖이라 목업 실재를 단언하지 않는다 — 무조건 적용하면 HOME/DRAW/LAYOUT
         * 목업(그 텍스트가 애초에 없는 목업)에서 거짓 RED 가 난다.
         *
         * 손열거이므로 장래 `INSERT_` 계열 variant 가 추가되고 이 맵이 갱신되지 않으면
         * 그 신규 variant 는 조용히 스코프 밖에 남는다 — [insertScopeMatchesAllInsertVariants]
         * 가 `ChromeStageVariant` 의 `INSERT_` 접두 전수와 이 맵의 등재 집합이 항상 같음을
         * 기계로 단언해, 그 누락을 컴파일 아닌 테스트 RED 로 표면화한다.
         */
        private val MOCKUP_ONLY_TEXTS_VARIANT_SCOPE:
            Map<String, Set<DesignPreviewChromeMockupGenerator.ChromeStageVariant>> = mapOf(
            "페이지 나누기" to setOf(
                DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT,
                DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_SOLID_FILL,
                DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_IMAGE_SELECTED
            )
        )
    }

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

    /**
     * `--selected` 라벨을 추출한다. 세그먼트 선택 셀의 접두는 Check SVG 노드라 이 정규식이
     * 캡처하는 텍스트에는 라벨만 실린다 — 실 `SegmentedButton` 도 아이콘을 별도 `Icon` 노드로
     * 렌더해 Text semantics 에 라벨만 싣는 것과 동형이다. 남는 접두 제거(`^[^가-힣]+`)는
     * `chrome-shape-btn` 처럼 텍스트 접두를 갖는 표면에 대한 방어로 유지한다(실 라벨은 전부
     * 순 한글이다).
     */
    private fun String.selectedLabels(baseClass: String): Set<String> =
        Regex("class=\"${Regex.escape(baseClass)} ${Regex.escape(baseClass)}--selected\"[^>]*>([^<]+)<")
            .findAll(this)
            .map { it.groupValues[1].removePrefix("✓ ").replace(Regex("^[^가-힣]+"), "").trim() }
            .toSet()

    /**
     * `chrome-swatch--selected` 배경 hex 집합 — `#RRGGBB` 리터럴과 `rgba(r, g, b, a)`(형광펜
     * 팔레트 — alpha 반투명) 양형을 모두 매치하고, rgba 는 `#RRGGBB` 로 정규화해 비교한다.
     * 실 `colorButton-{ARGB}` testTag 추출(`selectedSwatchHexes`)이 RGB 축만 취하므로(alpha
     * 절삭) 표면별 alpha 값(customAlpha, P12)은 판별력 손실 없이 이 축 밖이다.
     */
    private fun String.selectedSwatchBackgrounds(): Set<String> =
        Regex("""chrome-swatch chrome-swatch--selected"[^>]*background:(?:(#[0-9A-Fa-f]{6})|rgba\((\d+), (\d+), (\d+), [0-9.]+\))""")
            .findAll(this)
            .map { match ->
                val hexLiteral = match.groupValues[1]
                if (hexLiteral.isNotEmpty()) {
                    hexLiteral.uppercase()
                } else {
                    val (r, g, b) = Triple(match.groupValues[2].toInt(), match.groupValues[3].toInt(), match.groupValues[4].toInt())
                    "#%02X%02X%02X".format(r, g, b)
                }
            }
            .toSet()

    private fun verifyParity(variant: DesignPreviewChromeMockupGenerator.ChromeStageVariant) {
        composeTestRule.waitForIdle()
        val metrics = computeMetrics(composeTestRule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        val mockup = chromeMockup.stageContent(variant)

        for (text in metrics.texts) {
            if (text in MOCKUP_UNMIRRORED_TEXTS) continue
            assertWithMessage("M1 누락 — 실 노드 텍스트 \"$text\" 가 ${variant.name} 목업에 없다")
                .that(mockup)
                .contains(text)
        }

        // 예외 목록 신선도 — 등재된 미러링 예외는 그 variant 의 실 노드에 실재해야 한다.
        // (INSERT 변형에서만 도달하는 텍스트이므로 그 variant 안에서만 검사한다.)
        val presentExemptions = metrics.texts.toSet().intersect(MOCKUP_UNMIRRORED_TEXTS)
        if (presentExemptions.isNotEmpty()) {
            assertWithMessage(
                "M1 예외 목록이 낡았다 — ${variant.name} 실 노드에 없는 예외 항목은 제거해야 한다"
            )
                .that(presentExemptions)
                .isEqualTo(MOCKUP_UNMIRRORED_TEXTS)
        }

        // 역방향 예외 — 목업 전용 텍스트는 전 variant 에서 실 노드 부재를 무조건 단언하고
        // (재출현 봉인의 본체), 등재된 variant 범위 안에서만 목업 실재를 단언한다(신선도).
        for (text in MOCKUP_ONLY_TEXTS) {
            assertWithMessage(
                "재출현 — 목업 전용 항목 \"$text\" 이 ${variant.name} 실 노드에 나타났다. " +
                    "UI 가 되살아났다면 MOCKUP_ONLY_TEXTS 예외를 해제해야 한다"
            )
                .that(metrics.texts)
                .doesNotContain(text)

            if (variant in MOCKUP_ONLY_TEXTS_VARIANT_SCOPE.getValue(text)) {
                assertWithMessage(
                    "낡음 — 목업 전용 항목 \"$text\" 이 ${variant.name} 목업에서 사라졌다. " +
                        "동결 결합체가 흔들렸다"
                )
                    .that(mockup)
                    .contains(text)
            }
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

    /**
     * [MOCKUP_ONLY_TEXTS_VARIANT_SCOPE] 의 "페이지 나누기" 손열거 스코프가 `ChromeStageVariant`
     * 의 `INSERT_` 접두 variant 전수와 항상 같은지를 기계로 확인한다 — 장래 `INSERT_` 계열
     * variant 가 추가되고 이 맵이 갱신되지 않으면 이 단언이 RED 로 표면화된다.
     */
    @Test
    fun insertScopeMatchesAllInsertVariants() {
        val allInsertVariants = DesignPreviewChromeMockupGenerator.ChromeStageVariant.entries
            .filter { it.name.startsWith("INSERT_") }
            .toSet()
        assertWithMessage("MOCKUP_ONLY_TEXTS_VARIANT_SCOPE 의 INSERT_ 스코프가 낡았다 — 신규 INSERT_ variant 가 등재되지 않았다")
            .that(MOCKUP_ONLY_TEXTS_VARIANT_SCOPE.getValue("페이지 나누기"))
            .isEqualTo(allInsertVariants)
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
                onColorSelected = {},
                onFocusClaimChanged = {}
            )
        }
    }

    @Test
    fun drawDefault_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_DEFAULT) {
            DrawTab(
                currentInputMode = InputMode.ShapeDrawing,
                currentPenConfig = PenConfig.default(),
                fingerAsPenEnabled = true,
                onPenConfigChanged = {},
                onFingerAsPenEnabledChanged = {},
                onFocusClaimChanged = {}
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
                onShapeStyleChanged = {},
                onFocusClaimChanged = {}
            )
        }
    }

    @Test
    fun layoutDefault_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.LAYOUT_DEFAULT) {
            LayoutTab(
                currentPageSettings = PageSettings.DEFAULT,
                onPageSettingsChanged = {},
                onFocusClaimChanged = {}
            )
        }
    }

    @Test
    fun drawHighlighter_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_HIGHLIGHTER) {
            DrawTab(
                currentInputMode = InputMode.ShapeDrawing,
                currentPenConfig = PenConfig.highlighter(),
                fingerAsPenEnabled = true,
                onPenConfigChanged = {},
                onFingerAsPenEnabledChanged = {},
                onFocusClaimChanged = {}
            )
        }
    }

    @Test
    fun drawEraser_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_ERASER) {
            DrawTab(
                currentInputMode = InputMode.ShapeDrawing,
                currentPenConfig = PenConfig().withPenType(PenType.ERASER),
                fingerAsPenEnabled = true,
                onPenConfigChanged = {},
                onFingerAsPenEnabledChanged = {},
                onFocusClaimChanged = {}
            )
        }
    }

    @Test
    fun insertSolidFill_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_SOLID_FILL) {
            InsertTab(
                currentInputMode = InputMode.ShapeDrawing,
                selectedShapeType = ShapeType.RECTANGLE,
                currentShapeStyle = ShapeStyle.DEFAULT.withFillType(FillType.SOLID),
                onShapeTypeChanged = {},
                onShapeStyleChanged = {},
                onFocusClaimChanged = {}
            )
        }
    }

    @Test
    fun insertImageSelected_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_IMAGE_SELECTED) {
            InsertTab(
                currentInputMode = InputMode.TextInput,
                selectedShapeType = ShapeType.RECTANGLE,
                currentShapeStyle = ShapeStyle.DEFAULT,
                onShapeTypeChanged = {},
                onShapeStyleChanged = {},
                selectedImageStyle = ImageStyle(border = LineStyle()),
                onImageStyleChanged = {},
                onFocusClaimChanged = {}
            )
        }
    }

    @Test
    fun layoutCustomMargin_parity() {
        setContentAndVerify(DesignPreviewChromeMockupGenerator.ChromeStageVariant.LAYOUT_CUSTOM_MARGIN) {
            LayoutTab(
                currentPageSettings = PageSettings.DEFAULT.copy(
                    margins = PageMargins(left = 720_000L, top = 720_000L, right = 720_000L, bottom = 720_000L)
                ),
                onPageSettingsChanged = {},
                onFocusClaimChanged = {}
            )
        }
    }
}
