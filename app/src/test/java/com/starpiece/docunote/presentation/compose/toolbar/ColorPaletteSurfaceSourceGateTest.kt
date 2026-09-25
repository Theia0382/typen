package com.starpiece.docunote.presentation.compose.toolbar

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 색상 팔레트 서식 표면 IME 중립화·인라인 이관·claim 4홉 배선(editor Spec §18.2·§18.9)의
 * **결선 좌표** 소스 드리프트 게이트 — 값·동작은 실호스팅 가드([ColorPalettePopupFlagsGuardTest] ·
 * [ColorPaletteSelectorTest] · [ImeSessionColorSurfaceGuardTest])가 재고, 이 게이트는 그 값이
 * 실제로 프레임워크·다음 홉에 전달되는지만 구조적 정규식으로 pin 한다
 * ([ImeSessionWiringSourceGateTest] 동형).
 */
class ColorPaletteSurfaceSourceGateTest {

    private val popupSource: String by lazy { File(POPUP_SOURCE_PATH).readText() }
    private val selectorSource: String by lazy { File(SELECTOR_SOURCE_PATH).readText() }
    private val homeTabSource: String by lazy { File(HOME_TAB_SOURCE_PATH).readText() }
    private val drawTabSource: String by lazy { File(DRAW_TAB_SOURCE_PATH).readText() }
    private val insertTabSource: String by lazy { File(INSERT_TAB_SOURCE_PATH).readText() }
    private val hsvColorFieldSource: String by lazy { File(HSV_COLOR_FIELD_SOURCE_PATH).readText() }
    private val toolbarPanelSource: String by lazy { File(TOOLBAR_PANEL_SOURCE_PATH).readText() }
    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val editorScreenHostSource: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }

    /** (a) `ColorPalettePopup` 이 `PopupProperties(focusable = false)` 를 채택한다. */
    @Test
    fun colorPalettePopupAdoptsNonFocusableProperties() {
        val block = POPUP_PROPERTIES_REGEX.find(popupSource)?.groupValues?.get(1)
        assertWithMessage(
            "ColorPalettePopup.kt 소스에서 PopupProperties( 호출 블록을 찾지 못했다 — 결선이" +
                " 제거됐거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "ColorPalettePopup 의 PopupProperties 가 focusable = false 를 채택하지 않는다 — 팝업이" +
                " window focus·IME 타깃을 가져가 편집 세션을 끊는다(editor Spec §18.9 위반) —" +
                " 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""focusable\s*=\s*false""")
    }

    /** (b) `ColorPaletteSelector` 가 팝업 열림 동안 Back 을 소비하는 `BackHandler` 를 갖는다. */
    @Test
    fun colorPaletteSelectorRegistersBackHandlerWhenExpanded() {
        assertWithMessage(
            "ColorPaletteSelector.kt 소스에서 BackHandler(enabled = expanded) 결선을 찾지 못했다 —" +
                " 팝업이 non-focusable 이라 시스템 Back 을 창으로 받지 못하므로, 이 결선이 없으면" +
                " Back 으로 팝업을 닫을 수단이 사라진다"
        )
            .that(selectorSource)
            .containsMatch("""BackHandler\(enabled\s*=\s*expanded\)""")
    }

    /**
     * (c) HOME·DRAW·INSERT(×3) 의 `ColorPaletteSelector(` 호출 5곳 전부가
     * `onFocusClaimChanged = onFocusClaimChanged` 를 관통한다 — `ColorPaletteSelector` 의
     * 이 파라미터는 단독 호스팅 계약 테스트를 위해 기본값 `{}` 를 갖는다. 그래서 호출부가
     * 인자를 빠뜨려도 **컴파일이 막아주지 않고**, 그 표면의 인라인 HEX 만 조용히 claim 을
     * 올리지 못한 채 문서 세션을 끊지 못한다(침묵 단선). 컴파일러가 잡지 못하는 이 누락을
     * 잡는 것이 이 게이트의 존재 이유이므로, 기본값을 지우지 않는 한 삭제해선 안 된다.
     */
    @Test
    fun allFiveColorPaletteSelectorCallSitesPassThroughFocusClaimChanged() {
        val callSites = listOf(
            "HomeTab.kt" to extractColorPaletteSelectorBlocks(homeTabSource),
            "DrawTab.kt" to extractColorPaletteSelectorBlocks(drawTabSource),
            "InsertTab.kt" to extractColorPaletteSelectorBlocks(insertTabSource),
        )

        val totalBlocks = callSites.sumOf { it.second.size }
        assertWithMessage(
            "ColorPaletteSelector( 호출 블록이 HOME(1)+DRAW(1)+INSERT(3) = 5곳이어야 하는데" +
                " 실측 $totalBlocks 곳이다 — 호출부가 늘거나 줄었다. 파일별 실측=" +
                callSites.map { (name, blocks) -> "$name=${blocks.size}" }
        ).that(totalBlocks).isEqualTo(5)

        callSites.forEach { (fileName, blocks) ->
            blocks.forEachIndexed { i, block ->
                assertWithMessage(
                    "$fileName 의 ColorPaletteSelector( 호출 [$i] 이" +
                        " onFocusClaimChanged = onFocusClaimChanged 를 관통하지 않는다 — 실제 블록=$block"
                ).that(block).containsMatch("""onFocusClaimChanged\s*=\s*onFocusClaimChanged""")
            }
        }
    }

    /** (d) `HexColorField` 가 `Modifier.editableFocusClaim(` 을 결선해 claim 채널에 합류한다. */
    @Test
    fun hexColorFieldWiresEditableFocusClaim() {
        val block = extractHexColorFieldBlock()

        assertWithMessage(
            "HsvColorField.kt 소스의 HexColorField 블록에서 .editableFocusClaim( 결선을 찾지" +
                " 못했다 — HEX 필드가 편집형 claim 채널에 합류하지 않으면 ImeFocusReclaimEffect 가" +
                " focus 를 즉시 회수해 입력 자체가 불가능해진다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""\.editableFocusClaim\(""")
    }

    /**
     * (e) `ColorPalettePopup` 안에 텍스트 입력 필드가 없다 — non-focusable 창 안의 텍스트
     * 필드는 focus 표시를 얻고도 키 입력이 문서로 새는 반쪽 상태가 되므로 금지한다
     * (editor Spec §18.9 [계약]). 커스텀 피커를 팝업 밖 인라인 절로 이관한 결정이 이 규범의
     * 집행 형태이며, 누군가 HEX 필드를 팝업으로 되돌려도 (a) flags 판정과 (c)(d) claim 배선은
     * 전부 GREEN 으로 남는다 — 그 복귀를 잡는 유일한 판정면이 이 leg 다.
     *
     * 검사 우주는 `ColorPalettePopup.kt` 단독이 아니라 그 콘텐츠를 나눠 담는
     * `RecentColorRow.kt` 도 포함한다 — 팝업 콘텐츠가 여러 파일로 나뉘어도 "팝업 안 텍스트
     * 필드 금지" 가 새 파일에서 무방비가 되지 않게 한다.
     */
    @Test
    fun colorPalettePopupContainsNoTextInputField() {
        val universe = listOf(
            POPUP_SOURCE_PATH to popupSource,
            RECENT_COLOR_ROW_SOURCE_PATH to File(RECENT_COLOR_ROW_SOURCE_PATH).readText(),
        )
        universe.forEach { (path, source) ->
            val matches = TEXT_FIELD_REGEX.findAll(source).map { it.value }.toList()
            assertWithMessage(
                "$path 소스에 텍스트 입력 필드 호출이 있다 — non-focusable 창 안의" +
                    " 텍스트 필드는 입력이 문서로 새는 반쪽 상태가 된다(editor Spec §18.9 위반)." +
                    " 커스텀 피커는 팝업 밖 인라인 절([CustomColorPickerSection])에 둔다 — 실측=$matches"
            ).that(matches).isEmpty()
        }
    }

    /**
     * (g) 최근 사용 색 값·콜백이 팔레트 호출 5곳(HOME·DRAW·INSERT×3) + `ToolbarPanel` 의
     * HOME·DRAW·INSERT 3탭 호출 + `InsertTab` 의 `ImageBorderSection(` 호출 + `EditorScreen`
     * 의 `ToolbarPanel(` 호출 + `EditorScreenHost` 의 결선까지 전 홉을 관통한다 — 각 파라미터가
     * 기본값을 갖는 홉마다 컴파일이 누락을 막아주지 않으므로, 관통을 구조적으로 pin 한다.
     */
    @Test
    fun recentColorValueAndCallbackPassThroughAllHops() {
        val selectorCallSites = listOf(
            "HomeTab.kt" to extractColorPaletteSelectorBlocks(homeTabSource),
            "DrawTab.kt" to extractColorPaletteSelectorBlocks(drawTabSource),
            "InsertTab.kt" to extractColorPaletteSelectorBlocks(insertTabSource),
        )
        // 호출 수 자체를 먼저 고정한다 — 추출 결과가 비면 아래 순회가 아무것도 검사하지 않고 통과한다.
        val totalBlocks = selectorCallSites.sumOf { it.second.size }
        assertWithMessage(
            "ColorPaletteSelector( 호출 블록이 HOME(1)+DRAW(1)+INSERT(3) = 5곳이어야 하는데" +
                " 실측 $totalBlocks 곳이다 — 파일별 실측=" +
                selectorCallSites.map { (name, blocks) -> "$name=${blocks.size}" }
        ).that(totalBlocks).isEqualTo(5)

        selectorCallSites.forEach { (fileName, blocks) ->
            blocks.forEachIndexed { i, block ->
                assertWithMessage(
                    "$fileName 의 ColorPaletteSelector( 호출 [$i] 이" +
                        " recentColors = recentColors 를 관통하지 않는다 — 실제 블록=$block"
                ).that(block).containsMatch(RECENT_COLORS_PASS_THROUGH)
                assertWithMessage(
                    "$fileName 의 ColorPaletteSelector( 호출 [$i] 이" +
                        " onRecentColorUsed = onRecentColorUsed 를 관통하지 않는다 — 실제 블록=$block"
                ).that(block).containsMatch(RECENT_COLOR_USED_PASS_THROUGH)
            }
        }

        listOf("HomeTab(", "DrawTab(", "InsertTab(").forEach { callPrefix ->
            val block = extractCallBlock(toolbarPanelSource, callPrefix)
            assertWithMessage(
                "ToolbarPanel.kt 의 $callPrefix 호출이 recentColors = recentColors 를 관통하지" +
                    " 않는다 — 실제 블록=$block"
            ).that(block).containsMatch(RECENT_COLORS_PASS_THROUGH)
            assertWithMessage(
                "ToolbarPanel.kt 의 $callPrefix 호출이 onRecentColorUsed = onRecentColorUsed 를" +
                    " 관통하지 않는다 — 실제 블록=$block"
            ).that(block).containsMatch(RECENT_COLOR_USED_PASS_THROUGH)
        }

        val imageBorderBlock = extractCallBlock(insertTabSource, "ImageBorderSection(")
        assertWithMessage(
            "InsertTab.kt 의 ImageBorderSection( 호출이 recentColors = recentColors 를 관통하지" +
                " 않는다 — 실제 블록=$imageBorderBlock"
        ).that(imageBorderBlock).containsMatch(RECENT_COLORS_PASS_THROUGH)
        assertWithMessage(
            "InsertTab.kt 의 ImageBorderSection( 호출이 onRecentColorUsed = onRecentColorUsed 를" +
                " 관통하지 않는다 — 실제 블록=$imageBorderBlock"
        ).that(imageBorderBlock).containsMatch(RECENT_COLOR_USED_PASS_THROUGH)

        val editorScreenToolbarPanelBlock = extractCallBlock(editorScreenSource, "ToolbarPanel(")
        assertWithMessage(
            "EditorScreen.kt 의 ToolbarPanel( 호출이 recentColors = recentColors 를 관통하지" +
                " 않는다 (블록 길이=${editorScreenToolbarPanelBlock.length})"
        ).that(editorScreenToolbarPanelBlock).containsMatch(RECENT_COLORS_PASS_THROUGH)
        assertWithMessage(
            "EditorScreen.kt 의 ToolbarPanel( 호출이 onRecentColorUsed = onRecentColorUsed 를" +
                " 관통하지 않는다 (블록 길이=${editorScreenToolbarPanelBlock.length})"
        ).that(editorScreenToolbarPanelBlock).containsMatch(RECENT_COLOR_USED_PASS_THROUGH)

        assertWithMessage(
            "EditorScreenHost.kt 소스에서 onRecentColorUsed = recentColorController::record" +
                " 결선을 찾지 못했다"
        ).that(editorScreenHostSource).containsMatch(HOST_RECORD_WIRING)
    }

    /**
     * (f) 정규식 양성/음성 자기 대조 — 판정식이 실제로 매치 능력을 보유함을 리터럴로 직접
     * 확인한다([ImeSessionWiringSourceGateTest] 의 자기 대조 형태와 동형).
     */
    @Test
    fun wiringRegexesMatchPositiveLiteralsAndRejectNegativeOnes() {
        // (a) 단일행 양성·음성 — ColorPalettePopup.kt:75 의 실 형상은 단일행이다. 블록
        // 추출([POPUP_PROPERTIES_REGEX])은 `PopupProperties(...)` 존재 자체만 재므로,
        // "false" 값 판정은 추출된 블록에 focusable=false 정규식을 다시 먹여야 한다
        // (판정 (a) 가 실제로 쓰는 2단 구조와 동일).
        val positiveBlock = POPUP_PROPERTIES_REGEX.find("properties = PopupProperties(focusable = false),")
            ?.groupValues?.get(1)
        assertThat(positiveBlock).isNotNull()
        assertThat(Regex("""focusable\s*=\s*false""").containsMatchIn(positiveBlock!!)).isTrue()

        val negativeBlock = POPUP_PROPERTIES_REGEX.find("properties = PopupProperties(focusable = true),")
            ?.groupValues?.get(1)
        assertThat(negativeBlock).isNotNull()
        assertThat(Regex("""focusable\s*=\s*false""").containsMatchIn(negativeBlock!!)).isFalse()

        // (b)
        assertThat(Regex("""BackHandler\(enabled\s*=\s*expanded\)""").containsMatchIn("BackHandler(enabled = expanded) { expanded = false }"))
            .isTrue()
        assertThat(Regex("""BackHandler\(enabled\s*=\s*expanded\)""").containsMatchIn("BackHandler(enabled = menuOpen) { menuOpen = false }"))
            .isFalse()

        // (c)
        val claimRegex = Regex("""onFocusClaimChanged\s*=\s*onFocusClaimChanged""")
        assertThat(claimRegex.containsMatchIn("onFocusClaimChanged = onFocusClaimChanged,")).isTrue()
        assertThat(claimRegex.containsMatchIn("onFocusClaimChanged = {},")).isFalse()

        // (d)
        val editableFocusClaimRegex = Regex("""\.editableFocusClaim\(""")
        assertThat(editableFocusClaimRegex.containsMatchIn(".editableFocusClaim(onFocusClaimChanged)")).isTrue()
        assertThat(editableFocusClaimRegex.containsMatchIn(".onFocusChanged { }")).isFalse()

        // (g) — 관통 판정은 같은 이름의 인자 전달만 잡고, 기본값·빈 람다·다른 값 전달은 잡지 않는다.
        val recentColorsRegex = Regex(RECENT_COLORS_PASS_THROUGH)
        assertThat(recentColorsRegex.containsMatchIn("recentColors = recentColors,")).isTrue()
        assertThat(recentColorsRegex.containsMatchIn("recentColors = emptyList(),")).isFalse()
        assertThat(recentColorsRegex.containsMatchIn("recentColors: List<Int> = emptyList(),")).isFalse()
        val recentColorUsedRegex = Regex(RECENT_COLOR_USED_PASS_THROUGH)
        assertThat(recentColorUsedRegex.containsMatchIn("onRecentColorUsed = onRecentColorUsed,")).isTrue()
        assertThat(recentColorUsedRegex.containsMatchIn("onRecentColorUsed = {},")).isFalse()
        val hostRecordRegex = Regex(HOST_RECORD_WIRING)
        assertThat(hostRecordRegex.containsMatchIn("onRecentColorUsed = recentColorController::record,")).isTrue()
        assertThat(hostRecordRegex.containsMatchIn("onRecentColorUsed = {},")).isFalse()

        // (e) — 텍스트 필드 호출 형태만 잡고, 이름에 TextField 가 섞인 식별자·주석 산문은 잡지 않는다.
        assertThat(TEXT_FIELD_REGEX.containsMatchIn("        HexColorField(")).isFalse()
        assertThat(TEXT_FIELD_REGEX.containsMatchIn("        OutlinedTextField(")).isTrue()
        assertThat(TEXT_FIELD_REGEX.containsMatchIn("        BasicTextField(")).isTrue()
        assertThat(TEXT_FIELD_REGEX.containsMatchIn("        TextField(")).isTrue()
        assertThat(TEXT_FIELD_REGEX.containsMatchIn(" * 이 팝업은 TextField 를 두지 않는다")).isFalse()
    }

    /**
     * `ColorPaletteSelector(` 의 모든 출현을 괄호 깊이 계수로 블록 추출한다 — 5곳의 들여쓰기가
     * 서로 달라([InsertTab.kt] 최상위 8칸 · 조건부 분기 12칸/16칸) 고정 길이 창 정규식으로는
     * 잡히지 않는다.
     */
    private fun extractColorPaletteSelectorBlocks(source: String): List<String> {
        val blocks = mutableListOf<String>()
        var searchFrom = 0
        while (true) {
            val start = source.indexOf("ColorPaletteSelector(", searchFrom)
            if (start < 0) break
            blocks += extractBalancedBlockFrom(source, start, "ColorPaletteSelector".length)
            searchFrom = start + "ColorPaletteSelector".length
        }
        return blocks
    }

    /**
     * `callPrefix`(예: `"ToolbarPanel("`, 여는 괄호까지 포함)로 시작하는 첫 호출을 괄호 깊이
     * 계수로 블록 추출한다. 호출을 정확히 1개만 기대한다 — 후보가 여럿인 소스는 개별 호출부가
     * 각자의 `indexOf` 오프셋으로 특정해야 한다.
     */
    private fun extractCallBlock(source: String, callPrefix: String): String {
        val start = source.indexOf(callPrefix)
        assertWithMessage(
            "소스에서 $callPrefix 호출을 찾지 못했다 — 결선이 제거됐거나 형태가 이탈했다"
        ).that(start).isAtLeast(0)
        return extractBalancedBlockFrom(source, start, callPrefix.length - 1)
    }

    private fun extractBalancedBlockFrom(source: String, start: Int, openLength: Int): String {
        var depth = 0
        var index = start + openLength
        var blockEnd = -1
        while (index < source.length) {
            when (source[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) blockEnd = index
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage(
            "괄호 깊이가 0 으로 돌아오는 지점을 찾지 못했다(불균형 또는 파일 끝까지 닫히지 않음)" +
                " — start=$start"
        ).that(blockEnd).isAtLeast(0)
        return source.substring(start, blockEnd + 1)
    }

    /**
     * `internal fun HexColorField(` 선언부터 함수 본문이 끝나는(중괄호 깊이 0 복귀) 지점까지를
     * 잘라낸다 — 같은 파일의 [HsvColorField] 본문과 섞이지 않게 한다. 파라미터 목록 안에
     * `onFocusClaimChanged: (Boolean) -> Unit = {}` 처럼 빈 람다 기본값이 있어, 선언 뒤 첫
     * `{` 를 곧장 본문 시작으로 보면 그 빈 `{}` 를 본문으로 오인한다 — 괄호 깊이 계수로
     * 파라미터 목록을 먼저 건너뛴 뒤에야 진짜 본문 여는 중괄호를 찾는다.
     */
    private fun extractHexColorFieldBlock(): String {
        val declIndex = hsvColorFieldSource.indexOf("internal fun HexColorField(")
        assertWithMessage(
            "HsvColorField.kt 소스에서 internal fun HexColorField( 선언을 찾지 못했다"
        ).that(declIndex).isAtLeast(0)
        val parenStart = hsvColorFieldSource.indexOf('(', declIndex)
        val parenEnd = extractBalancedBlockFrom(hsvColorFieldSource, parenStart, 0).length + parenStart - 1
        val braceStart = hsvColorFieldSource.indexOf('{', parenEnd)
        assertWithMessage(
            "HsvColorField.kt 소스에서 HexColorField 함수 본문의 여는 중괄호를 찾지 못했다" +
                "(파라미터 목록 끝=$parenEnd)"
        ).that(braceStart).isAtLeast(0)

        var depth = 0
        var index = braceStart
        var blockEnd = -1
        while (index < hsvColorFieldSource.length) {
            when (hsvColorFieldSource[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) blockEnd = index
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage(
            "HsvColorField.kt 소스에서 HexColorField 함수 본문의 닫는 중괄호를 찾지 못했다"
        ).that(blockEnd).isAtLeast(0)
        return hsvColorFieldSource.substring(braceStart, blockEnd + 1)
    }

    private companion object {
        private const val POPUP_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopup.kt"
        private const val SELECTOR_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSelector.kt"
        private const val HOME_TAB_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/HomeTab.kt"
        private const val DRAW_TAB_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/DrawTab.kt"
        private const val INSERT_TAB_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/InsertTab.kt"
        /** 최근 사용 색 값 관통 — 같은 이름 인자를 그대로 넘기는 형상. */
        private const val RECENT_COLORS_PASS_THROUGH = """recentColors\s*=\s*recentColors"""

        /** 최근 사용 색 기록 콜백 관통 — 같은 이름 인자를 그대로 넘기는 형상. */
        private const val RECENT_COLOR_USED_PASS_THROUGH = """onRecentColorUsed\s*=\s*onRecentColorUsed"""

        /** 편집 화면 호스트의 기록 콜백 결선 — 앱 수명 보유자의 기록 함수 참조를 넘기는 형상. */
        private const val HOST_RECORD_WIRING = """onRecentColorUsed\s*=\s*recentColorController::record"""

        private const val HSV_COLOR_FIELD_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HsvColorField.kt"
        private const val RECENT_COLOR_ROW_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorRow.kt"
        private const val TOOLBAR_PANEL_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/ToolbarPanel.kt"
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt"
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"

        /**
         * `PopupProperties(` 블록 추출 — 선례([ContextMenuPopupDismissPolicySourceGateTest])의
         * `PopupProperties\(([\s\S]{0,200}?)\n {8}\)` 는 여는 괄호 뒤 개행 + 정확히 공백 8칸 + `)`
         * 형상(대상 `AnchoredContextMenuPopup.kt` 가 다중행)을 요구한다. 치환 대상
         * `ColorPalettePopup.kt:75` 는 `properties = PopupProperties(focusable = true),` **단일행**
         * 이라 그 형상에 매치되지 않는다 — 그대로 이식하면 가드 선작성·구현 양쪽에서 "블록 미발견"
         * RED 가 나 guard-first 판정이 무의미해진다. 중첩 괄호가 없는 전제([PopupProperties] 의
         * 인자에 함수 호출이 없다)를 쓰는 이 판정식은 단일행·다중행 양 형상을 수용한다.
         */
        private val POPUP_PROPERTIES_REGEX = Regex("""PopupProperties\(([^()]{0,200}?)\)""")

        /**
         * 텍스트 입력 컴포저블 **호출** 형태 — 줄머리 공백 뒤 곧바로 오는 `…TextField(` 만
         * 잡는다. 앞에 식별자 문자가 붙는 형태(`HexColorField(`)와 주석 산문 안의 언급은
         * 제외되므로, 구조적 금지(팝업 창 안 텍스트 필드)만 검출한다.
         */
        private val TEXT_FIELD_REGEX = Regex("""(?m)^\s*(?:[A-Z][A-Za-z]*)?TextField\(""")
    }
}
