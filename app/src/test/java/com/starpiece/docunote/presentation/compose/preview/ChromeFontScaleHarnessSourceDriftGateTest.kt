package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * R11 — androidTest 소스셋(`ChromeFontScaleLineCountHarnessTest`)과 이 test 소스셋 사이에는
 * 공유 배선이 전무하다(`sourceSets`/`srcDir`/`testFixtures` 선언 0건 — 빌드 스크립트 실측).
 * 하니스가 손전사한 폭 리터럴(`FIXTURE_WIDTH_DP`)·fs 토큰/실값 배열(`FS_TOKENS`/`FS_VALUES`)·
 * D89=A 분담 행 ID 세 목록(`ANDROID_TEST_ROW_IDS`/`MANUAL_CAPTURE_ROW_IDS`/`CONFIRMED_ROW_IDS`)
 * 이 이 소스셋의 SSoT(`DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP`·
 * `DesignPreviewProfile.FONT_SCALES`·`ChromeFontScaleLineCounts.table` 키 집합)와 이탈해도
 * 두 소스셋은 독립 컴파일되므로 컴파일 타임에 잡히지 않는다.
 *
 * 이 게이트는 하니스 **소스 파일 텍스트**를 구조적 정규식으로 파싱해 값을 추출하고, 그
 * 값을 이 소스셋의 독립 SSoT 와 tolerance 0 으로 대조한다 — "하니스 리터럴 대 자기 자신"이
 * 아니라 "하니스 리터럴 대 독립 SSoT" 대조이므로 vacuous 자기대조가 아니다.
 *
 * 폭 SSoT 사슬은 하니스 `FIXTURE_WIDTH_DP` ↔ 생성기 `TOOLBAR_WIDTH_DP` 대조만으로는
 * 닫히지 않는다 — `EditorScreen.kt` 의 실 `ToolbarPanel` 호출부 `.width(240.dp)` 리터럴은
 * 어느 대조에도 걸리지 않아, `TOOLBAR_WIDTH_DP`/`FIXTURE_WIDTH_DP` 를 함께 바꾸는 변경이
 * 생산 소스와 조용히 어긋날 수 있었다. 이 게이트는 같은 소스 텍스트 스캔 패턴으로 그
 * 생산 소스 리터럴도 추출해 `TOOLBAR_WIDTH_DP` 와 대조함으로써 사슬을 닫는다.
 *
 * 하니스 소스 경로는 Gradle Test 작업 디렉터리(모듈 루트) 기준 상대 경로로 해석한다(선례
 * [ChromeControlDimensionParityTest]).
 */
class ChromeFontScaleHarnessSourceDriftGateTest {

    private val harnessSource: String by lazy { File(HARNESS_SOURCE_PATH).readText() }
    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val insertTabSource: String by lazy { File(INSERT_TAB_SOURCE_PATH).readText() }

    private fun extractWidthDp(source: String): Double {
        val match = Regex("""FIXTURE_WIDTH_DP:\s*Double\s*=\s*(\d+(?:\.\d+)?)""").find(source)
            ?: error("하니스 소스에서 FIXTURE_WIDTH_DP 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1].toDouble()
    }

    private fun extractFsTokens(source: String): List<Int> {
        val match = Regex("""FS_TOKENS\s*=\s*listOf\(([^)]*)\)""").find(source)
            ?: error("하니스 소스에서 FS_TOKENS 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1].split(",").map { it.trim().toInt() }
    }

    private fun extractFsValues(source: String): List<Double> {
        val match = Regex("""FS_VALUES\s*=\s*listOf\(([^)]*)\)""").find(source)
            ?: error("하니스 소스에서 FS_VALUES 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1].split(",").map { it.trim().toDouble() }
    }

    /**
     * `listOf(...)` 리터럴 블록을 파싱한다 — 선언 좌변에 명시 타입 애노테이션
     * (`: List<String>`, 공집합 리터럴의 타입 추론용, `CONFIRMED_ROW_IDS` 선례)이 있어도
     * 매치한다.
     */
    private fun extractRowIdListLiteral(source: String, constantName: String): List<String> {
        val match = Regex("""$constantName\s*(?::\s*List<String>\s*)?=\s*listOf\(([\s\S]*?)\n {8}\)""").find(source)
            ?: error("하니스 소스에서 $constantName 리터럴 블록을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return Regex("\"([^\"]+)\"").findAll(match.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    private fun extractAndroidTestRowIds(source: String): List<String> =
        extractRowIdListLiteral(source, "ANDROID_TEST_ROW_IDS")

    private fun extractManualCaptureRowIds(source: String): List<String> =
        extractRowIdListLiteral(source, "MANUAL_CAPTURE_ROW_IDS")

    private fun extractConfirmedRowIds(source: String): List<String> =
        extractRowIdListLiteral(source, "CONFIRMED_ROW_IDS")

    /**
     * `EditorScreen.kt` 의 실 `ToolbarPanel` 호출부 `modifier = Modifier.width(NNN.dp)` 리터럴을
     * 추출한다. 같은 파일에 페이지 썸네일 패널의 `.width(120.dp)` 리터럴도 존재하므로
     * (`ChromeControlDimensionParityTest.CS1_editorScreenPanelWidthLiteralsAreUnique` 가 두
     * 리터럴의 유일성을 이미 검증), `ToolbarPanel(` 호출 직후의 `modifier = Modifier` 블록에
     * 한정해 매치한다.
     */
    private fun extractEditorScreenToolbarPanelWidthDp(source: String): Double {
        val match = Regex(
            """ToolbarPanel\(\s*modifier = Modifier\s*\.width\((\d+(?:\.\d+)?)\.dp\)"""
        ).find(source)
            ?: error(
                "EditorScreen.kt 소스에서 ToolbarPanel 의 modifier = Modifier.width(NNN.dp) 리터럴을 " +
                    "찾지 못했다 — 정규식 또는 선언 형태 이탈"
            )
        return match.groupValues[1].toDouble()
    }

    @Test
    fun `하니스 FIXTURE_WIDTH_DP 가 TOOLBAR_WIDTH_DP 와 tolerance 0 으로 일치한다`() {
        assertWithMessage(
            "하니스 FIXTURE_WIDTH_DP(${extractWidthDp(harnessSource)}) 가 생성기 TOOLBAR_WIDTH_DP" +
                "(${DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP}) 와 다르다 — 폭 SSoT 이탈(R11)"
        )
            .that(extractWidthDp(harnessSource))
            .isEqualTo(DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP)
    }

    @Test
    fun `EditorScreen 실 ToolbarPanel width 리터럴이 TOOLBAR_WIDTH_DP 와 tolerance 0 으로 일치한다`() {
        assertWithMessage(
            "EditorScreen.kt 의 ToolbarPanel width 리터럴" +
                "(${extractEditorScreenToolbarPanelWidthDp(editorScreenSource)}) 이 생성기 TOOLBAR_WIDTH_DP" +
                "(${DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP}) 와 다르다 — 생산 소스 폭 리터럴이 " +
                "목업/하니스 폭 SSoT 사슬에서 이탈했다(R11)"
        )
            .that(extractEditorScreenToolbarPanelWidthDp(editorScreenSource))
            .isEqualTo(DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP)
    }

    @Test
    fun `하니스 FS_VALUES 가 DesignPreviewProfile FONT_SCALES 와 tolerance 0 으로 일치한다`() {
        assertWithMessage("하니스 FS_VALUES 개수가 FONT_SCALES 개수와 다르다")
            .that(extractFsValues(harnessSource))
            .hasSize(DesignPreviewProfile.FONT_SCALES.size)
        assertWithMessage("하니스 FS_VALUES 가 DesignPreviewProfile.FONT_SCALES 와 다르다 — fs 실값 SSoT 이탈(R11)")
            .that(extractFsValues(harnessSource))
            .isEqualTo(DesignPreviewProfile.FONT_SCALES)
    }

    @Test
    fun `하니스 FS_TOKENS 가 FONT_SCALES 파생 토큰과 tolerance 0 으로 일치한다`() {
        val expectedTokens = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        assertWithMessage("하니스 FS_TOKENS 가 FONT_SCALES 파생 토큰과 다르다 — fs 토큰 SSoT 이탈(R11)")
            .that(extractFsTokens(harnessSource))
            .isEqualTo(expectedTokens)
    }

    @Test
    fun `하니스 ANDROID_TEST_ROW_IDS 가 정확히 12행이다`() {
        assertWithMessage(
            "탭 밴드·DRAW 펜 타입 라벨 8행이 아이콘 전용화로 census 밖(계급 B)이 되며 androidTest " +
                "채취 대상이 18행에서 12행으로 줄었다 — 하니스 ANDROID_TEST_ROW_IDS 개수" +
                "(${extractAndroidTestRowIds(harnessSource).size}) 가 다르다"
        )
            .that(extractAndroidTestRowIds(harnessSource))
            .hasSize(12)
    }

    @Test
    fun `하니스 MANUAL_CAPTURE_ROW_IDS 가 정확히 9행이다`() {
        assertWithMessage(
            "D89=A 는 실기기 수동 캡처 대상을 9행으로 정한다 — 하니스 MANUAL_CAPTURE_ROW_IDS 개수" +
                "(${extractManualCaptureRowIds(harnessSource).size}) 가 다르다"
        )
            .that(extractManualCaptureRowIds(harnessSource))
            .hasSize(9)
    }

    @Test
    fun `하니스 CONFIRMED_ROW_IDS 가 공집합이다`() {
        // 종전엔 tabs.insert/tabs.layout 2행이 witness 축① 대조 기준으로 RT-1 fixture 가
        // 계속 계측하는 "이미 확정" 행이었다 — 탭 밴드가 아이콘 전용화(D5=A1)로 census 밖
        // (계급 B)이 되며 그 두 행 자체가 표에서 삭제됐다. CONFIRMED_ROW_IDS 는 지금은
        // 항상 공집합이며, 향후 다른 행이 실기기 재관측으로 "이미 확정" 상태에 진입하면
        // (예: androidTest 계측이 불가능해 별도 사전 확정이 필요한 행) 재유입될 수 있는
        // 자리로만 남긴다.
        assertWithMessage(
            "하니스 CONFIRMED_ROW_IDS 가 공집합이 아니다(개수 ${extractConfirmedRowIds(harnessSource).size}) " +
                "— tabs.insert/tabs.layout 삭제 이후 이미 확정된 행은 없다"
        )
            .that(extractConfirmedRowIds(harnessSource))
            .isEmpty()
    }

    @Test
    fun `하니스 세 분담 목록이 중복 없이 ChromeFontScaleLineCounts 표 키 집합 전체를 덮는다`() {
        val androidTestIds = extractAndroidTestRowIds(harnessSource)
        val manualIds = extractManualCaptureRowIds(harnessSource)
        val confirmedIds = extractConfirmedRowIds(harnessSource)
        val union = androidTestIds + manualIds + confirmedIds

        assertWithMessage(
            "ANDROID_TEST_ROW_IDS/MANUAL_CAPTURE_ROW_IDS/CONFIRMED_ROW_IDS 세 집합 사이 중복이 있다 " +
                "— 총합(${union.size}) 이 합집합 크기(${union.toSet().size}) 와 다르다"
        )
            .that(union.size)
            .isEqualTo(union.toSet().size)

        assertWithMessage(
            "하니스 개수(${union.size}) 가 ROW_COUNT(${ChromeFontScaleLineCounts.ROW_COUNT}) 와 다르다"
        )
            .that(union)
            .hasSize(ChromeFontScaleLineCounts.ROW_COUNT)

        assertWithMessage(
            "세 집합 합집합이 ChromeFontScaleLineCounts 표 키 집합과 다르다 — D89=A 분담 파티션이 " +
                "표 전체를 덮지 못한다"
        )
            .that(union.toSet())
            .isEqualTo(ChromeFontScaleLineCounts.table.keys)
    }

    /** 자기검증 RED — 위장 주입으로 폭 추출 로직이 실제 값 변화를 검출하는지 확인한다(vacuous 방지). */
    @Test
    fun `자기검증 - 폭 리터럴 위조 주입 시 추출값이 실제 원본과 달라진다`() {
        val forged = harnessSource.replaceFirst(
            Regex("""FIXTURE_WIDTH_DP:\s*Double\s*=\s*\d+(?:\.\d+)?"""),
            "FIXTURE_WIDTH_DP: Double = 241.0"
        )
        assertWithMessage("위조 폭 리터럴 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다")
            .that(extractWidthDp(forged))
            .isNotEqualTo(extractWidthDp(harnessSource))
    }

    /**
     * 자기검증 RED — 위장 주입으로 androidTest 행 ID 집합 대조가 실제 이탈을 검출하는지
     * 확인한다(vacuous 방지). `"draw.switch0.title", "draw.switch0.subtitle"` 단독 조합은
     * 파일 상단 KDoc JSON 스키마 예시에도 등장해 [String.replaceFirst] 가 그 예시를 먼저
     * 위조할 위험이 있다 — `ANDROID_TEST_ROW_IDS` 선언에만 나타나는 전체 선두열(4개 항목
     * 전부)로 대상을 좁혀 실제 선언만 위조한다.
     */
    @Test
    fun `자기검증 - androidTest 행 ID 위조 주입 시 합집합 대조가 이탈을 검출한다`() {
        val forged = harnessSource.replaceFirst(
            "\"draw.switch0.title\", \"draw.switch0.subtitle\", \"draw.switch4.title\", \"draw.switch4.subtitle\",",
            "\"draw.switch0.titleForged\", \"draw.switch0.subtitle\", \"draw.switch4.title\", \"draw.switch4.subtitle\","
        )
        val forgedUnion = (
            extractAndroidTestRowIds(forged) +
                extractManualCaptureRowIds(forged) +
                extractConfirmedRowIds(forged)
            ).toSet()
        assertWithMessage("위조 행 ID 주입이 표 키 집합 대조에서 검출되지 않았다 — 게이트가 vacuous 하다")
            .that(forgedUnion)
            .isNotEqualTo(ChromeFontScaleLineCounts.table.keys)
    }

    /** 자기검증 RED — 위장 주입으로 fs 토큰 배열 대조가 실제 이탈을 검출하는지 확인한다(vacuous 방지). */
    @Test
    fun `자기검증 - fs 토큰 위조 주입 시 추출 배열이 실제 원본과 달라진다`() {
        val forged = harnessSource.replaceFirst(
            Regex("""FS_TOKENS\s*=\s*listOf\([^)]*\)"""),
            "FS_TOKENS = listOf(81, 90, 100, 108, 115, 130, 150, 170, 200)"
        )
        assertWithMessage("위조 fs 토큰 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다")
            .that(extractFsTokens(forged))
            .isNotEqualTo(extractFsTokens(harnessSource))
    }

    /**
     * 자기검증 RED — 위장 주입으로 `EditorScreen.kt` ToolbarPanel width 리터럴 추출 로직이
     * 실제 값 변화를 검출하는지 확인한다(vacuous 방지).
     */
    @Test
    fun `자기검증 - EditorScreen ToolbarPanel width 리터럴 위조 주입 시 추출값이 실제 원본과 달라진다`() {
        val forged = editorScreenSource.replaceFirst(
            Regex("""(ToolbarPanel\(\s*modifier = Modifier\s*\.width\()\d+(?:\.\d+)?(\.dp\))"""),
            "$1241$2"
        )
        assertWithMessage(
            "위조 ToolbarPanel width 리터럴 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다"
        )
            .that(extractEditorScreenToolbarPanelWidthDp(forged))
            .isNotEqualTo(extractEditorScreenToolbarPanelWidthDp(editorScreenSource))
    }

    // ===== 도형 그리드 축 결속 (SHAPE_TYPE_LABELS · MIN_SHAPE_GRID_ROWS) =====

    private fun extractShapeTypeLabels(source: String): List<String> {
        val match = Regex("""SHAPE_TYPE_LABELS\s*=\s*listOf\(([^)]*)\)""").find(source)
            ?: error("하니스 소스에서 SHAPE_TYPE_LABELS 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return Regex(""""([^"]+)"""").findAll(match.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    private fun extractMinShapeGridRows(source: String): Int {
        val match = Regex("""MIN_SHAPE_GRID_ROWS\s*=\s*(\d+)""").find(source)
            ?: error("하니스 소스에서 MIN_SHAPE_GRID_ROWS 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1].toInt()
    }

    private fun extractInsertTabShapeLabels(source: String): List<String> {
        val match = Regex("""fun ShapeType\.displayLabel\(\): String = when \(this\) \{([\s\S]*?)\n}""").find(source)
            ?: error("InsertTab 소스에서 displayLabel when 블록을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return Regex("""->\s*"([^"]+)"""").findAll(match.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    private fun extractInsertTabMaxItemsInEachRow(source: String): Int {
        val match = Regex("""maxItemsInEachRow\s*=\s*(\d+)""").find(source)
            ?: error("InsertTab 소스에서 maxItemsInEachRow 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1].toInt()
    }

    /**
     * 하니스가 손전사한 도형 타입 라벨 6종이 생산 소스(`InsertTab.displayLabel()`)의 표시 문자열
     * 집합과 정확히 같은지 대조한다 — 라벨이 바뀌면 세션 당일 노드 조회 실패로만 드러나 1회성
     * 세션이 소모되므로, 소스 텍스트 pin 이 유일한 사전 결속 경로다.
     */
    @Test
    fun `하니스 SHAPE_TYPE_LABELS 가 InsertTab displayLabel 표시 문자열과 일치한다`() {
        val harnessLabels = extractShapeTypeLabels(harnessSource)
        val productionLabels = extractInsertTabShapeLabels(insertTabSource)
        assertWithMessage("InsertTab displayLabel 문자열을 하나도 추출하지 못했다 — 정규식 이탈")
            .that(productionLabels).isNotEmpty()
        assertWithMessage("하니스 SHAPE_TYPE_LABELS 가 생산 표시 라벨 집합과 다르다(drift)")
            .that(harnessLabels.toSet()).isEqualTo(productionLabels.toSet())
    }

    /**
     * 하니스 구조 하한 상수(`MIN_SHAPE_GRID_ROWS`)가 생산 소스의 `maxItemsInEachRow` 와
     * 라벨 수에서 실제로 유도되는 값인지 대조한다 — 하니스는 그 분모를 손전사로 갖고 있어,
     * 생산 값이 바뀌면 하한이 조용히 틀린 값이 된다.
     */
    @Test
    fun `하니스 MIN_SHAPE_GRID_ROWS 가 InsertTab maxItemsInEachRow 유도값과 일치한다`() {
        val labels = extractInsertTabShapeLabels(insertTabSource)
        val itemsPerRow = extractInsertTabMaxItemsInEachRow(insertTabSource)
        val derived = (labels.size + itemsPerRow - 1) / itemsPerRow
        assertWithMessage(
            "하니스 MIN_SHAPE_GRID_ROWS 가 생산 유도값(ceil(${labels.size}/$itemsPerRow)=$derived)과 다르다"
        ).that(extractMinShapeGridRows(harnessSource)).isEqualTo(derived)
    }

    @Test
    fun `자기검증 - InsertTab 라벨 위조 주입 시 추출값이 실제 원본과 달라진다`() {
        val forged = insertTabSource.replaceFirst("""-> "직선"""", """-> "직선위조"""")
        assertWithMessage("위조 라벨 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다")
            .that(extractInsertTabShapeLabels(forged))
            .isNotEqualTo(extractInsertTabShapeLabels(insertTabSource))
    }

    @Test
    fun `자기검증 - InsertTab maxItemsInEachRow 위조 주입 시 추출값이 실제 원본과 달라진다`() {
        val forged = insertTabSource.replaceFirst("maxItemsInEachRow = 3", "maxItemsInEachRow = 4")
        assertWithMessage("위조 maxItemsInEachRow 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다")
            .that(extractInsertTabMaxItemsInEachRow(forged))
            .isNotEqualTo(extractInsertTabMaxItemsInEachRow(insertTabSource))
    }

    private fun extractBoxHeightSpSlotIds(source: String): List<String> {
        val match = Regex("""BOX_HEIGHT_SP_SLOT_IDS\s*=\s*listOf\(([^)]*)\)""").find(source)
            ?: error("하니스 소스에서 BOX_HEIGHT_SP_SLOT_IDS 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return Regex(""""([^"]+)"""").findAll(match.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    /**
     * 하니스가 손전사한 박스 높이 슬롯 ID(`sp<N>`)가 실 typescale fontSize sp 우주와 일치하는지
     * 대조한다 — 키 이름이 실 sp 와 어긋나면 그 계측값이 잘못된 sp 축의 1급 앵커로 승격된다.
     */
    @Test
    fun `하니스 BOX_HEIGHT_SP_SLOT_IDS 가 ROLE_FONT_SIZE_SP 우주와 일치한다`() {
        val slotSpValues = extractBoxHeightSpSlotIds(harnessSource)
            .map { it.removePrefix("sp").toDouble() }
            .toSet()
        assertWithMessage("하니스 박스 높이 슬롯 sp 집합이 typescale fontSize sp 우주와 다르다(drift)")
            .that(slotSpValues).isEqualTo(DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.values.toSet())
    }

    @Test
    fun `자기검증 - 하니스 슬롯 ID 위조 주입 시 추출값이 실제 원본과 달라진다`() {
        val forged = harnessSource.replaceFirst(
            "BOX_HEIGHT_SP_SLOT_IDS = listOf(\"sp11\"",
            "BOX_HEIGHT_SP_SLOT_IDS = listOf(\"sp13\""
        )
        assertWithMessage("위조 슬롯 ID 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다")
            .that(extractBoxHeightSpSlotIds(forged))
            .isNotEqualTo(extractBoxHeightSpSlotIds(harnessSource))
    }

    companion object {
        private const val HARNESS_SOURCE_PATH =
            "src/androidTest/java/com/starpiece/docunote/presentation/compose/preview/" +
                "ChromeFontScaleLineCountHarnessTest.kt"

        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt"

        private const val INSERT_TAB_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/InsertTab.kt"
    }
}
