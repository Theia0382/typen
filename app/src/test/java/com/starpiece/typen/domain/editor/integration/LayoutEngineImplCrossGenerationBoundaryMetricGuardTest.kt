package com.starpiece.typen.domain.editor.integration

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.CountingLineBreaker
import com.starpiece.typen.document.layout.domain.testing.assertDisplayConservation
import com.starpiece.typen.document.layout.domain.testing.cachedBoundaryMetric
import com.starpiece.typen.document.layout.domain.testing.createMockTextMeasurement
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import org.junit.Test
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * H-R(재생성 뒤 엔진 세대 분리) 가드 — 순수 domain 2엔진(gen-1 편집 엔진 A · gen-2 렌더 엔진 B)이
 * 같은 line 격자로 조립되고 같은 [Document] 를 공유하되 서로 다른 Tier-3
 * ([com.starpiece.typen.document.layout.domain.cache.PageBoundaryCache]) 인스턴스를 보유할 때, A 의
 * 편집이 B 의 캐시된 부모 boundary metric 을 stale 로 남기지 않음(I-LE3 규칙 3 — 산출 원본
 * 자기 검증)을 검증한다.
 *
 * # 재생성 경로의 도메인 대응
 *
 * 두 엔진 인스턴스와 `layoutDocument` 호출 순서가 `EditorScreenHost` Activity 재생성
 * 경로(scope close 뒤 새 scope 의 gen-2 install)의 도메인 대응이다. 그 재생성 결선(DI) 자체는
 * 손으로 재현하지 않는다 — DI 결선의 증거는
 * [com.starpiece.typen.di.EditorScopeRelayoutAdoptionGuardTest] 와 실기기 검증이 소유한다.
 *
 * # 픽스처 격자
 *
 * `contentWidthEmu = 300,000`(3자/line, 글자당 100,000 EMU) · line 높이 167,640 EMU(fontSize
 * 22 half-pt 기본값) · `contentHeightEmu = 700,000`(4 line/page). 문단 3개 — p0="abcdef"(2
 * line), p1="ghijklmno"(3 line), p2="pqrstuvwx"(3 line), 합계 8 line = 정확히 2 페이지(부모 +
 * 자식1, 나머지 없음).
 */
class LayoutEngineImplCrossGenerationBoundaryMetricGuardTest {

    private fun smallPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(300_000L), heightEmu = Emu(700_000L)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    private fun newEngine(lineBreaker: ILineBreaker? = null): LayoutEngineImpl {
        val textMeasurement = createMockTextMeasurement()
        return LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = lineBreaker ?: LineBreaker(textMeasurement, TestFormulaFonts),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
    }

    private fun paragraph(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    /** p0="abcdef" / p1="ghijklmno" / p2="pqrstuvwx" 단일 [PermanentPage] 문서. */
    private fun buildDocument(): Triple<Document, PageId, ParagraphId> {
        val p0 = paragraph("abcdef")
        val p1 = paragraph("ghijklmno")
        val p2 = paragraph("pqrstuvwx")
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(p0, p1, p2)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        return Triple(document, page.id, p1.id)
    }

    @Test
    fun `AC5a - gen-1 편집 뒤 gen-2 슬라이스가 stale 부모 metric 없이 표시 보존을 만족한다`() {
        val engineA = newEngine()
        val engineB = newEngine()
        val (doc0, parentId, p1Id) = buildDocument()

        // gen-1 이 최초 layoutDocument — 부모 + 자식1 chain 을 만든다.
        val v0 = engineA.layoutDocument(doc0)
        // gen-2 도 같은(이미 settled 된) v0 를 layoutDocument — 재생성 install 의 도메인 대응.
        engineB.layoutDocument(v0)

        // 비공허성 선행 단언 — B 가 부모 boundary metric 을 실제로 캐시했음을 pin.
        val bMetricBeforeEdit = engineB.cachedBoundaryMetric(parentId)
        assertWithMessage("gen-2 의 layoutDocument(v0) 직후 부모 boundary metric 캐시가 비어 있다")
            .that(bMetricBeforeEdit).isNotNull()
        assertWithMessage("gen-2 의 v0 부모 boundary metric (lastFitParaIndex, lastFitCharInPara) 이 손계산과 다르다")
            .that(bMetricBeforeEdit!!.lastFitParaIndex to bMetricBeforeEdit.lastFitCharInPara)
            .isEqualTo(1 to 6)

        // gen-1 편집 — p1("ghijklmno") offset 3 에서 Enter: p1="ghi", pNew="jklmno".
        val editResult = EditorEngineImpl(layoutEngine = engineA, pageTranslation = DefaultElementPageTranslation()).execute(
            document = v0,
            cursor = Cursor(p1Id, 3),
            selection = Selection.collapsed(Cursor(p1Id, 3)),
            command = EditorCommand.InsertParagraphBreak
        )
        assertWithMessage("gen-1 InsertParagraphBreak 이 Success 로 반영되지 않았다: ${editResult.outcome}")
            .that(editResult.outcome).isInstanceOf(ExecutionOutcome.Success::class.java)
        val v1 = editResult.document
        val parent1 = v1.pages.first { it.id == parentId } as PermanentPage
        assertWithMessage("InsertParagraphBreak 뒤 부모 flow 의 paragraph 수가 4 가 아니다")
            .that(parent1.flow.paragraphs.size).isEqualTo(4)

        // 세대 분리(stale) 가 실제로 성립함을 pin — gen-1 은 새 fit 을 보유, gen-2 는 v0 시점 값 그대로.
        val aMetricAfterEdit = engineA.cachedBoundaryMetric(parentId)
        assertWithMessage("gen-1 의 편집 뒤 부모 boundary metric 캐시가 비어 있다")
            .that(aMetricAfterEdit).isNotNull()
        assertWithMessage("gen-1 의 편집 뒤 부모 boundary metric (lastFitParaIndex, lastFitCharInPara) 이 손계산과 다르다")
            .that(aMetricAfterEdit!!.lastFitParaIndex to aMetricAfterEdit.lastFitCharInPara)
            .isEqualTo(2 to 3)
        val bMetricAfterEdit = engineB.cachedBoundaryMetric(parentId)
        assertWithMessage(
            "gen-1 편집이 gen-2 의 캐시된 부모 boundary metric 을 앞당겨 바꿨다 — " +
                "세대 분리 전제가 성립하지 않는다"
        ).that(bMetricAfterEdit).isEqualTo(bMetricBeforeEdit)
        assertWithMessage(
            "gen-1 편집 뒤에도 gen-1 의 새 boundary metric 과 gen-2 의 캐시된 값이 같다 — " +
                "세대 분리(stale) 전제가 성립하지 않는다"
        ).that(aMetricAfterEdit).isNotEqualTo(bMetricAfterEdit)

        // 오라클 — gen-2(B) 가 v1 을 질의할 때 표시 보존(I-LE3)이 성립해야 한다.
        // pre-fix: B 가 stale 부모 metric 을 무검증으로 신뢰해 pNew 의 line 0 이 어느 페이지에도
        // 배정되지 않는다 (union 결락). post-fix: getFresh miss 로 B 가 재산출해 GREEN.
        assertDisplayConservation(engineB, v1, parent1)
    }

    /**
     * leg ⑴ 재생성 직후(§2.3.4) — gen-1 편집 없이, gen-2 가 gen-1 이 이미 settle 한 `v0` 를
     * `layoutDocument` 한 직후 곧바로 질의해도 표시 보존(I-LE3)이 성립함을 pin 한다.
     * 실기기의 251 M2("재생성 직후 화면이 빈다") 국면의 도메인 대응 — 회귀 가드다.
     */
    @Test
    fun `AC5a 부속 - 편집 없이 재생성만 거친 gen-2 도 표시 보존을 만족한다`() {
        val engineA = newEngine()
        val engineB = newEngine()
        val (doc0, parentId, _) = buildDocument()

        val v0 = engineA.layoutDocument(doc0)
        val v0AfterB = engineB.layoutDocument(v0)
        val parent0 = v0AfterB.pages.first { it.id == parentId } as PermanentPage

        // 비공허성 선행 단언 — B 가 부모 boundary metric 을 실제로 캐시했음을 pin.
        assertWithMessage("gen-2 의 layoutDocument(v0) 직후 부모 boundary metric 캐시가 비어 있다")
            .that(engineB.cachedBoundaryMetric(parentId)).isNotNull()

        assertDisplayConservation(engineB, v0AfterB, parent0)
    }

    /**
     * leg ⑵ caret 축(§2.3.4) — [LayoutEngine.resolveCaretPosition] 이 거치는
     * `ensurePageBoundaryMetric`(caret displayPage 산출)도 같은 자기 검증 경로를 지나므로 gen-1
     * 편집 뒤 gen-2 가 신설 문단의 caret 을 v1 기준 페이지로 해석함을 post-fix 계약으로 pin한다.
     * RED 는 청구하지 않는다 — §2.3.1 의 "5 소비자" 청구를 표시 슬라이스·caret 2축의 자동 증거로
     * 좁히는 근거일 뿐, 이 leg 자체는 회귀 가드다.
     */
    @Test
    fun `AC5a 부속 - gen-1 편집 뒤 gen-2 caret displayPage 가 v1 기준 페이지를 반환한다`() {
        val engineA = newEngine()
        val engineB = newEngine()
        val (doc0, parentId, p1Id) = buildDocument()

        val v0 = engineA.layoutDocument(doc0)
        engineB.layoutDocument(v0)

        val editResult = EditorEngineImpl(layoutEngine = engineA, pageTranslation = DefaultElementPageTranslation()).execute(
            document = v0,
            cursor = Cursor(p1Id, 3),
            selection = Selection.collapsed(Cursor(p1Id, 3)),
            command = EditorCommand.InsertParagraphBreak
        )
        val v1 = editResult.document
        val parent1 = v1.pages.first { it.id == parentId } as PermanentPage
        val pNewId = parent1.flow.paragraphs[2].id

        // pNew 의 line 0("jkl")은 gen-1 의 새 fit(부모가 pNew char 0..3 까지 표시)에 포함된다.
        val caret = engineB.resolveCaretPosition(v1, pNewId, 0, CursorAffinity.Downstream)
        assertWithMessage("gen-2 가 신설 문단(pNew)의 caret 을 해석하지 못했다").that(caret).isNotNull()
        assertWithMessage(
            "gen-2 의 caret displayPage 가 부모 PermanentPage 가 아니다 — stale 부모 metric 을 " +
                "신뢰해 자식 페이지로 잘못 라우팅했을 가능성"
        ).that(caret!!.pageId).isEqualTo(parentId)
    }

    /**
     * leg ⑶ 재-put(§2.3.2) — `getFresh` miss 로 인한 재산출은 [computeAndCachePermanentPageLayout]
     * 이 새 산출 원본으로 다시 `put` 하므로, 곧이은 동일 질의는 재산출을 유발하지 않는다.
     * [CountingLineBreaker] 로 gen-2 의 line layout 산출 횟수를 관측해 그 재-put 성립을 값으로
     * 잰다 — 이 leg 가 없으면 "매 질의 재산출" 구현과 "재-put 누락" 구현이 모두 겉보기 GREEN 이라
     * 프레임 예산(R2)이 봉인되지 않는다.
     */
    @Test
    fun `AC5a 부속 - gen-2 재산출은 편집 1회당 1회이고 이어지는 동일 질의는 재산출을 유발하지 않는다`() {
        val engineA = newEngine()
        val textMeasurementB = createMockTextMeasurement()
        val counting = CountingLineBreaker(LineBreaker(textMeasurementB, TestFormulaFonts))
        val engineB = LayoutEngineImpl(
            textMeasurement = textMeasurementB,
            lineBreaker = counting,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val (doc0, parentId, p1Id) = buildDocument()

        val v0 = engineA.layoutDocument(doc0)
        engineB.layoutDocument(v0)
        val callCountAfterInitialLayout = counting.callCount

        val editResult1 = EditorEngineImpl(layoutEngine = engineA, pageTranslation = DefaultElementPageTranslation()).execute(
            document = v0,
            cursor = Cursor(p1Id, 3),
            selection = Selection.collapsed(Cursor(p1Id, 3)),
            command = EditorCommand.InsertParagraphBreak
        )
        val v1 = editResult1.document
        val parent1 = v1.pages.first { it.id == parentId } as PermanentPage

        // 편집 후 첫 슬라이스 질의 — getFresh miss 로 gen-2 가 신설/변경 문단의 line layout 을 재산출.
        engineB.computePageTextSlice(v1, parentId)
        val callCountAfterFirstQuery = counting.callCount
        assertWithMessage("편집 뒤 첫 슬라이스 질의가 line layout 재산출을 유발하지 않았다")
            .that(callCountAfterFirstQuery).isGreaterThan(callCountAfterInitialLayout)

        // 곧이은 동일 질의 — 재-put 된 새 원본으로 getFresh 가 hit 해야 하므로 재산출 없음.
        engineB.computePageTextSlice(v1, parentId)
        assertWithMessage("동일 문서에 대한 반복 질의가 재산출을 다시 유발했다 — 재-put 이 누락됐다")
            .that(counting.callCount).isEqualTo(callCountAfterFirstQuery)

        // 다시 편집 — 재증가.
        val p1IdAfterFirstEdit = parent1.flow.paragraphs[1].id
        val editResult2 = EditorEngineImpl(layoutEngine = engineA, pageTranslation = DefaultElementPageTranslation()).execute(
            document = v1,
            cursor = Cursor(p1IdAfterFirstEdit, 1),
            selection = Selection.collapsed(Cursor(p1IdAfterFirstEdit, 1)),
            command = EditorCommand.InsertParagraphBreak
        )
        val v2 = editResult2.document
        engineB.computePageTextSlice(v2, parentId)
        assertWithMessage("두 번째 편집 뒤 슬라이스 질의가 재산출을 유발하지 않았다")
            .that(counting.callCount).isGreaterThan(callCountAfterFirstQuery)
    }
}
