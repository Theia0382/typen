package com.starpiece.docunote.presentation.layout.fixtures

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool

/**
 * 정준 DPI guard 3종(G1·G2·G3)이 공유하는 스택 조립 헬퍼 + 픽스처 문서.
 *
 * # 왜 이 파일 하나에 모으는가
 *
 * 측정/래스터 풀을 만드는 경로는 이 파일의 [screenLikeChain] · [measurementStack] ·
 * [rasterPool] 세 함수뿐이다. 가드 파일들은 이 세 함수와 [LayoutChainDigest.of] ·
 * [canonicalDpiDocument] 만 참조하고 `PaintPool` / `AndroidTextMeasurement` 생성자를 직접
 * 부르지 않는다 — 그래서 측정/래스터 조립 방식이 바뀌어도 이 파일 한 곳만 고치면 전 가드가
 * 함께 넘어간다.
 *
 * [screenLikeChain] · [measurementStack] 은 측정을 [PaintPool.measurement] (정준 DPI) 로
 * 고정한다 — 두 함수의 `rasterDpi` 매개변수는 line 경계에 더 이상 관여하지 않으며, 호출부의
 * named-argument 형태를 보존하기 위해서만 남아 있다.
 */
internal object CanonicalDpiStackFixtures {

    /**
     * 화면 scope 조립을 미러링한 chain — 단일 DPI([rasterDpi])가 측정·래스터 양쪽을 겸한다
     * (현행 아키텍처의 실제 모습). [document] 를 이 chain 자신의 엔진으로 재-layout 한 뒤
     * [LayoutChainDigest] 로 환산한다.
     *
     * 측정은 [PaintPool.measurement] (정준 DPI) 로 고정된다 — [rasterDpi] 는 이제 측정에
     * 영향을 주지 않는다(그것이 이 chain 이 화면(160)↔PDF/썸네일(72) 사이에서도 같은 line
     * 경계를 내는 이유). 화면 scope 조립을 완전히 미러링하려면 래스터 풀도 만들어야 하지만,
     * [LayoutChainDigest] 는 측정 유래 값(line·segment EMU)만 담으므로 래스터 풀은 이 함수
     * 결과에 관여하지 않는다 — [rasterDpi] 는 호출부의 named-argument 호환을 위해 남는다.
     *
     * @param document 재-layout 대상 원본 문서
     * @param rasterDpi 대조하려는 매체의 래스터 DPI (화면 대조에는 160f, PDF/썸네일 대조에는
     *   72f) — line 경계에는 영향을 주지 않는다
     */
    fun screenLikeChain(document: Document, rasterDpi: Float): LayoutChainDigest {
        val fontResolver = FontResolver(ApplicationProvider.getApplicationContext<Context>().assets)
        val measurementPaintPool = PaintPool.measurement(fontResolver)
        val textMeasurement = AndroidTextMeasurement(measurementPaintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement)
        val layoutEngine: LayoutEngine = LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = lineBreaker
        )
        val laidOutDocument = layoutEngine.layoutDocument(document)
        return LayoutChainDigest.of(layoutEngine, laidOutDocument)
    }

    /**
     * 측정 전용 [LayoutEngine] — [rasterPool] 과 독립된 조립이다. G3 의 line layout 산출원.
     *
     * 측정은 [PaintPool.measurement] (정준 DPI) 로 고정된다 — [rasterDpi] 는 더 이상 측정에
     * 쓰이지 않는다(호출부는 항상 정준값을 넘긴다 — named-argument 호환을 위해 시그니처는
     * 유지한다).
     *
     * @param fontResolver 폰트 해석기 (호출부가 재사용하도록 인자로 받는다 — 이 함수는 스스로
     *   생성하지 않는다)
     * @param rasterDpi 미사용 (시그니처 보존용) — 측정은 항상 정준 DPI
     */
    fun measurementStack(fontResolver: FontResolver, rasterDpi: Float): LayoutEngine {
        val measurementPaintPool = PaintPool.measurement(fontResolver)
        val textMeasurement = AndroidTextMeasurement(measurementPaintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement)
        return LayoutEngineImpl(textMeasurement = textMeasurement, lineBreaker = lineBreaker)
    }

    /**
     * 래스터 전용 [PaintPool] 생성 경로 — 가드 파일이 `PaintPool` 생성자를 직접 부르지 않게
     * 감싼다.
     *
     * @param dpi 래스터 매체 DPI
     * @param fontResolver 폰트 해석기
     */
    fun rasterPool(dpi: Float, fontResolver: FontResolver): PaintPool = PaintPool.raster(dpi, fontResolver)

    /**
     * G1·G2·G3 공용 픽스처 문서 — 단독 글리프 문단 3종('1'·'J'·'가')과 한글 혼합 문단을
     * 4-주기로 순환하는 [paragraphCount] 개 문단, 한 [PermanentPage] 에 귀속.
     *
     * 단독 글리프 문단은 같은 문자를 반복해 72↔160 DPI 사이 줄당 글자 수 격차를 결정론적으로
     * 유도한다(2차 Investigation §3.1 실측 — '1' 61/62 · 'J' 66/68 · '가' 36/37). 혼합 문단은
     * G3 leg① 의 도출식 상한(0.03px/글리프)을 실제 데이터로 검사하기 위한 대조군이다.
     *
     * 문단 4종 모두 [TextFormat] 기본값(11pt SANS_SERIF)을 쓴다.
     *
     * @param paragraphCount 생성할 문단 수 (기본 40 — 4종 × 10주기)
     */
    fun canonicalDpiDocument(paragraphCount: Int = DEFAULT_PARAGRAPH_COUNT): Document {
        val variants: List<(Int) -> String> = listOf(
            { "1".repeat(SINGLE_GLYPH_REPEAT) },
            { "J".repeat(SINGLE_GLYPH_REPEAT) },
            { "가".repeat(HANGUL_GLYPH_REPEAT) },
            { index -> "정준DPI혼합문단${index}검증abcdeJ가나다라마바사".repeat(MIXED_PARAGRAPH_REPEAT) }
        )
        val paragraphs = (0 until paragraphCount).map { index ->
            val text = variants[index % variants.size](index)
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(
                    Run(
                        id = RunId.generate(),
                        text = text,
                        format = TextFormat()
                    )
                )
            )
        }
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs)
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /** 문단 순환 인덱스 — [canonicalDpiDocument] 의 'J' 단독 글리프 문단 오프셋(4-주기 중 1번째). */
    const val J_PARAGRAPH_CYCLE_OFFSET = 1

    private const val DEFAULT_PARAGRAPH_COUNT = 40
    private const val SINGLE_GLYPH_REPEAT = 200
    private const val HANGUL_GLYPH_REPEAT = 120
    private const val MIXED_PARAGRAPH_REPEAT = 3
}

/**
 * [LayoutEngine.layoutDocument] 산출 chain 의 구조적 지문 — 리터럴 기대값 없이 **두 조립을
 * 서로 비교**하기 위한 오라클. 측정 유래 값(line·segment 의 EMU)이 핵심이라 [PermanentPage]
 * 자체의 정체(`PageId`)는 담지 않는다 — 같은 문서를 서로 다른 엔진으로 두 번 재-layout 하면
 * `PageId` 가 같지만(원본 `PermanentPage.id` 보존) 자식 `EphemeralPage` 의 id 는 매번 새로
 * 발급되므로, id 를 지문에 넣으면 항상 불일치가 나 비교가 공허해진다.
 *
 * @property pageCount [Document.pages] 전체 개수 (PermanentPage + EphemeralPage)
 * @property permanentPages 원본 문서의 [PermanentPage] 순서를 보존한 지문 목록
 */
internal data class LayoutChainDigest(
    val pageCount: Int,
    val permanentPages: List<PermanentPageDigest>
) {

    /**
     * @property childFlowRangeCount 이 [PermanentPage] 가 보유한 자식 [EphemeralPage] 수
     * @property childFlowRanges 자식 [EphemeralPage] 순서대로의 [FlowRangeDigest] 4-튜플 목록
     * @property paragraphs [PermanentPage.flow] 의 문단 순서대로의 [ParagraphDigest]
     */
    data class PermanentPageDigest(
        val childFlowRangeCount: Int,
        val childFlowRanges: List<FlowRangeDigest>,
        val paragraphs: List<ParagraphDigest>
    )

    data class FlowRangeDigest(
        val startParaIndex: Int,
        val startCharInPara: Int,
        val endParaIndex: Int,
        val endCharInPara: Int
    )

    data class ParagraphDigest(val lines: List<LineDigest>)

    data class LineDigest(
        val endCharOffset: Int,
        val width: Long,
        val lineHeight: Long,
        val baselineOffset: Long,
        val segments: List<SegmentDigest>
    )

    data class SegmentDigest(val startOffset: Int, val endOffset: Int, val widthEMU: Long)

    /**
     * 이 지문과 [other] 사이의 첫 불일치 지점을 사람이 읽을 수 있는 문장으로 낸다. 실패
     * 메시지에 "어디가 왜 다른가"를 바로 보여줘 digest 전체 dump 를 눈으로 비교하는 부담을
     * 없앤다.
     *
     * @return 완전히 같으면 `null`, 아니면 첫 불일치 지점 요약
     */
    fun firstDifference(other: LayoutChainDigest): String? {
        if (pageCount != other.pageCount) {
            return "pageCount: $pageCount vs ${other.pageCount}"
        }
        if (permanentPages.size != other.permanentPages.size) {
            return "permanentPages.size: ${permanentPages.size} vs ${other.permanentPages.size}"
        }
        permanentPages.forEachIndexed { pageIndex, page ->
            val otherPage = other.permanentPages[pageIndex]
            if (page.childFlowRanges != otherPage.childFlowRanges) {
                return "permanentPages[$pageIndex].childFlowRanges: " +
                    "${page.childFlowRanges} vs ${otherPage.childFlowRanges}"
            }
            if (page.paragraphs.size != otherPage.paragraphs.size) {
                return "permanentPages[$pageIndex].paragraphs.size: " +
                    "${page.paragraphs.size} vs ${otherPage.paragraphs.size}"
            }
            page.paragraphs.forEachIndexed { paraIndex, paragraph ->
                val otherParagraph = otherPage.paragraphs[paraIndex]
                if (paragraph.lines.size != otherParagraph.lines.size) {
                    return "permanentPages[$pageIndex].paragraphs[$paraIndex].lines.size: " +
                        "${paragraph.lines.size} vs ${otherParagraph.lines.size}"
                }
                paragraph.lines.forEachIndexed { lineIndex, line ->
                    val otherLine = otherParagraph.lines[lineIndex]
                    if (line != otherLine) {
                        return "permanentPages[$pageIndex].paragraphs[$paraIndex].lines[$lineIndex]: " +
                            "$line vs $otherLine"
                    }
                }
            }
        }
        return null
    }

    companion object {
        /**
         * [document] (이미 [layoutEngine] 로 재-layout 된 산출)를 구조적 지문으로 환산한다.
         * 리터럴 기대값 없이 두 chain 을 [firstDifference]/`equals` 로 비교하는 용도다.
         *
         * @param layoutEngine [document] 를 산출한 그 엔진 (line layout 재조회용 — 캐시·측정
         *   격자가 산출 엔진과 같아야 의미 있는 line 정보가 나온다)
         * @param document 이미 laid-out 된 문서 (렌더 스택의 `.document`, scope 의
         *   `EditorDependencies.document` 등)
         */
        fun of(layoutEngine: LayoutEngine, document: Document): LayoutChainDigest {
            val pageById = document.pages.associateBy { it.id }
            val permanentPages = document.pages.filterIsInstance<PermanentPage>()
            val permanentDigests = permanentPages.map { page ->
                val contentArea = layoutEngine.computeContentArea(page.pageSettings)
                val contentWidthEmu = contentArea.width
                val childFlowRanges = page.ephemeralPageIds.map { childId ->
                    val child = pageById.getValue(childId) as EphemeralPage
                    FlowRangeDigest(
                        startParaIndex = child.flowRange.startParaIndex,
                        startCharInPara = child.flowRange.startCharInPara,
                        endParaIndex = child.flowRange.endParaIndex,
                        endCharInPara = child.flowRange.endCharInPara
                    )
                }
                val paragraphDigests = page.flow.paragraphs.map { paragraph ->
                    val lineLayout = layoutEngine.getLineLayout(
                        document = document,
                        paragraphId = paragraph.id,
                        contentWidthEmu = contentWidthEmu
                    ) ?: error("line layout null for paragraph=${paragraph.id}")
                    ParagraphDigest(
                        lines = lineLayout.lines.map { line ->
                            LineDigest(
                                endCharOffset = line.endCharOffset,
                                width = line.width,
                                lineHeight = line.lineHeight,
                                baselineOffset = line.baselineOffset,
                                segments = line.segments.map { segment ->
                                    SegmentDigest(
                                        startOffset = segment.startOffset,
                                        endOffset = segment.endOffset,
                                        widthEMU = segment.widthEMU
                                    )
                                }
                            )
                        }
                    )
                }
                PermanentPageDigest(
                    childFlowRangeCount = childFlowRanges.size,
                    childFlowRanges = childFlowRanges,
                    paragraphs = paragraphDigests
                )
            }
            return LayoutChainDigest(pageCount = document.pages.size, permanentPages = permanentDigests)
        }
    }
}
