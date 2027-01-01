package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.platform.logging.api.identityHex
import com.starpiece.typen.platform.logging.api.testing.RecordingLogger
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 편집 엔진 커서 이동의 관측 로그 — 커서 이동 협력 객체(`CursorNavigation`)의 상하 이동
 * (`resolveVerticalCursor`) 두 출구 · `LineStart`/`LineEnd`(`resolveLineEdgeCursor`) · 좌표 커서 이동
 * (`resolveCursorAtPoint`)과 [EditorEngineImpl.rebindLayoutEngine] 의 `logger.debug` 채록을 검증한다.
 *
 * 조립은 `EditorEngineImplRealLayoutEngineVerticalMoveIntegrationTest`(T-V1·T-V6)와 같은 실
 * [LayoutEngineImpl] 구동이다 — "ABCDEFGHIJK"(11자) 를 4/4/3 3-line 으로 나눈 단일 문단 단일
 * 페이지 문서, W = 1,000 EMU/글자, margins 0(page-local = contentArea-local). 판정 리터럴(
 * charOffset 9/11/4/7 등)은 그 통합 테스트가 이미 확정한 값을 재사용한다 — 이 파일의 판정
 * 하중은 채록 유무·형식·`to`/`line` 필드와 실 반환값의 일치에 있다.
 *
 * # RED 청구 없음 (T-13a~d·T-13g) · guard-first (T-13e)
 *
 * T-13a~d·T-13g 의 채록은 신설물이다 — 코드 변경 전 pre-fix RED 개념이 없다(신 동작 봉인).
 * T-13e 는 예외다 — `rebindLayoutEngine` 자체가 이 파일이 커밋되는 시점에 아직 없는
 * 인터페이스 멤버라 컴파일 실패로 RED 를 관측하고, 그 표면을 신설한 뒤 GREEN 전환한다.
 */
class EditorEngineImplKeyMoveObservabilityTest {

    private fun zeroMarginSettings(heightEmu: Long = 400_000L, widthEmu: Long = 400_000L): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(widthEmu), heightEmu = Emu(heightEmu)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    /** "ABCDEFGHIJK"(11자) 를 4/4/3 3-line 으로 나눈 단일 문단 단일 페이지 문서. */
    private fun elevenCharThreeLineDocument(breaker: RegistryLineBreaker): Pair<Document, Paragraph> {
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return document to para
    }

    private fun newLayoutEngine(breaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun moveCursor(direction: MoveDirection, granularity: MoveGranularity = MoveGranularity.Line) =
        EditorCommand.MoveCursor(CursorTarget.Direction(direction = direction, granularity = granularity))

    // =================================================================================
    // T-13a — 상하 이동, 이웃 hit
    // =================================================================================

    @Test
    fun `T-13a - Down with a neighbor logs one VerticalMove entry matching the returned cursor`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, logger = logger, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(para.id, 5)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.charOffset).isEqualTo(9)
        assertThat(logger.debugs).hasSize(1)
        val call = logger.debugs.single()
        assertThat(call.tag).isEqualTo("EditorEngineImpl")
        assertThat(call.message).isEqualTo(
            "VerticalMove dir=Down from=(p=${para.id.raw.take(8)},off=5) " +
                "to=(p=${result.cursor.paragraphId.raw.take(8)},off=${result.cursor.charOffset},aff=Downstream) " +
                "line=2 neighbor=hit goalX=1000 engine=${identityHex(layoutEngine)}"
        )
    }

    // =================================================================================
    // T-13b — 문서 끝 Down(clamp)
    // =================================================================================

    @Test
    fun `T-13b - Down at the document end clamps and logs neighbor=null(clamp)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, logger = logger, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(para.id, 9)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.charOffset).isEqualTo(11)
        assertThat(logger.debugs).hasSize(1)
        val call = logger.debugs.single()
        assertThat(call.message).isEqualTo(
            "VerticalMove dir=Down from=(p=${para.id.raw.take(8)},off=9) " +
                "to=(p=${result.cursor.paragraphId.raw.take(8)},off=11,aff=Downstream) " +
                "line=2 neighbor=null(clamp) goalX=1000 engine=${identityHex(layoutEngine)}"
        )
    }

    // =================================================================================
    // T-13b′ — locateVisualLine null 조기 출구 (문서에 없는 paragraphId)
    // =================================================================================

    @Test
    fun `T-13b prime - Down with an unknown paragraphId logs the early NoOp(visualLine=null) exit`() {
        val breaker = RegistryLineBreaker()
        val (document, _) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, logger = logger, pageTranslation = DefaultElementPageTranslation())
        val unknownId = ParagraphId.generate()
        val cursor = Cursor(unknownId, 0)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.NoOp(MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON))
        assertThat(logger.debugs).hasSize(1)
        val call = logger.debugs.single()
        assertThat(call.message).isEqualTo(
            "VerticalMove dir=Down from=(p=${unknownId.raw.take(8)},off=0) " +
                "outcome=NoOp(visualLine=null) engine=${identityHex(layoutEngine)}"
        )
    }

    // =================================================================================
    // T-13c — LineStart · LineEnd 각 1회
    // =================================================================================

    @Test
    fun `T-13c - bare LineStart and LineEnd each log exactly one LineMove entry`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)

        val startLogger = RecordingLogger()
        val startEngine = EditorEngineImpl(layoutEngine = layoutEngine, logger = startLogger, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(para.id, 5)
        val lineStart = startEngine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.LineStart))
        assertThat(lineStart.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(lineStart.cursor.charOffset).isEqualTo(4)
        assertThat(startLogger.debugs).hasSize(1)
        assertThat(startLogger.debugs.single().message).isEqualTo(
            "LineMove dir=LineStart from=(p=${para.id.raw.take(8)},off=5) " +
                "to=(p=${para.id.raw.take(8)},off=4,aff=Downstream) line=1 engine=${identityHex(layoutEngine)}"
        )

        val endLogger = RecordingLogger()
        val endEngine = EditorEngineImpl(layoutEngine = layoutEngine, logger = endLogger, pageTranslation = DefaultElementPageTranslation())
        val lineEnd = endEngine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.LineEnd))
        assertThat(lineEnd.outcome).isEqualTo(ExecutionOutcome.Success)
        // I-EE8 — clamp 없이 line 1 의 endCharOffset(8) 그대로(구 7).
        assertThat(lineEnd.cursor.charOffset).isEqualTo(8)
        assertThat(endLogger.debugs).hasSize(1)
        assertThat(endLogger.debugs.single().message).isEqualTo(
            "LineMove dir=LineEnd from=(p=${para.id.raw.take(8)},off=5) " +
                "to=(p=${para.id.raw.take(8)},off=8,aff=Upstream) line=1 engine=${identityHex(layoutEngine)}"
        )
    }

    // =================================================================================
    // T-13c′ — resolveLineEdgeCursor null 조기 출구 (문서에 없는 paragraphId)
    // =================================================================================

    @Test
    fun `T-13c prime - LineStart with an unknown paragraphId logs the early NoOp(visualLine=null) exit`() {
        val breaker = RegistryLineBreaker()
        val (document, _) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, logger = logger, pageTranslation = DefaultElementPageTranslation())
        val unknownId = ParagraphId.generate()
        val cursor = Cursor(unknownId, 0)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.LineStart))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.NoOp(MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON))
        assertThat(logger.debugs).hasSize(1)
        val call = logger.debugs.single()
        assertThat(call.message).isEqualTo(
            "LineMove dir=LineStart from=(p=${unknownId.raw.take(8)},off=0) " +
                "outcome=NoOp(visualLine=null) engine=${identityHex(layoutEngine)}"
        )
    }

    // =================================================================================
    // 좌표 커서 이동 히트 · 미스
    // =================================================================================

    @Test
    fun `coordinate cursor move logs one CursorAtPoint entry on hit and on miss`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)
        val pageId = document.pages.first().id

        val hitLogger = RecordingLogger()
        val hitEngine = EditorEngineImpl(layoutEngine = layoutEngine, logger = hitLogger, pageTranslation = DefaultElementPageTranslation())
        val hitPoint = PointEMU(x = Emu(1_000L), y = Emu(10_000L))
        val startCursor = Cursor(para.id, 0)
        val hitCursor = hitEngine.execute(
            document,
            startCursor,
            Selection.collapsed(startCursor),
            EditorCommand.MoveCursor(CursorTarget.Coordinate(pageId, hitPoint))
        ).cursor
        assertThat(hitCursor).isEqualTo(Cursor(para.id, 1))
        assertThat(hitLogger.debugs).hasSize(1)
        assertThat(hitLogger.debugs.single().message).isEqualTo(
            "CursorAtPoint page=${pageId.raw.take(8)} pt=(1000,10000) " +
                "to=(p=${para.id.raw.take(8)},off=1,aff=Downstream) line=0 basis=none engine=${identityHex(layoutEngine)}"
        )

        val missLogger = RecordingLogger()
        val missEngine = EditorEngineImpl(layoutEngine = layoutEngine, logger = missLogger, pageTranslation = DefaultElementPageTranslation())
        val missPoint = PointEMU(x = Emu(500_000L), y = Emu(10_000L))
        val miss = missEngine.execute(
            document,
            startCursor,
            Selection.collapsed(startCursor),
            EditorCommand.MoveCursor(CursorTarget.Coordinate(pageId, missPoint))
        )
        assertThat(miss.outcome).isEqualTo(ExecutionOutcome.NoOp(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON))
        assertThat(miss.cursor).isEqualTo(startCursor)
        assertThat(missLogger.debugs).hasSize(1)
        assertThat(missLogger.debugs.single().message).isEqualTo(
            "CursorAtPoint page=${pageId.raw.take(8)} pt=(500000,10000) " +
                "to=null basis=none engine=${identityHex(layoutEngine)}"
        )
    }

    // =================================================================================
    // T-13e — rebindLayoutEngine 1회
    // =================================================================================

    @Test
    fun `T-13e - rebindLayoutEngine logs one LayoutEngine rebound entry with matching identity hex`() {
        val previousEngine = newLayoutEngine(RegistryLineBreaker())
        val nextEngine = newLayoutEngine(RegistryLineBreaker())
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = previousEngine, logger = logger, pageTranslation = DefaultElementPageTranslation())

        engine.rebindLayoutEngine(nextEngine)

        // identityHex 를 거치지 않은 독립식 — 프로덕션 채록과 같은 helper 를 재호출해 replica 로
        // 퇴화하는 것을 막는다. 두 hex 가 다르다는 단언이 identityHex 자신의 참조-식별 사상을
        // 봉인한다 (상수·빈 문자열로 퇴화하면 이 단언이 실패한다).
        val expectedFromHex = Integer.toHexString(System.identityHashCode(previousEngine))
        val expectedToHex = Integer.toHexString(System.identityHashCode(nextEngine))
        assertThat(expectedFromHex).isNotEqualTo(expectedToHex)

        assertThat(logger.debugs).hasSize(1)
        val call = logger.debugs.single()
        assertThat(call.tag).isEqualTo("EditorEngineImpl")
        assertThat(call.message).isEqualTo(
            "LayoutEngine rebound: from=$expectedFromHex to=$expectedToHex"
        )
    }

    // =================================================================================
    // T-13g — granularity 게이트(키보드 경로 도달 불가)는 채록 0건
    // =================================================================================

    @Test
    fun `T-13g - Down with non-Line granularity records nothing`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, logger = logger, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(para.id, 5)

        val result = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            moveCursor(MoveDirection.Down, MoveGranularity.Character)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.NoOp(MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON))
        assertThat(logger.debugs).isEmpty()
    }
}
