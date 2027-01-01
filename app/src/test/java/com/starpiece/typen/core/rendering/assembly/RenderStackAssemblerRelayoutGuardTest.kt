package com.starpiece.typen.core.rendering.assembly

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.testing.assertDisplayConservation
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.typography.adapter.android.testing.CanonicalDpiStackFixtures
import com.starpiece.typen.typography.adapter.android.testing.LayoutChainDigest
import com.starpiece.typen.platform.logging.api.NoOpLogger
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [RenderStackAssembler.assembleIsolated] 가 laid-out [Document] 를 스택에 실어 반환함을 봉인하는
 * 재-layout 채택 가드 (XP-1).
 *
 * PDF 내보내기와 썸네일 생성은 같은 격리 조립([RenderStackAssembler.assembleIsolated])으로 스택을 얻으므로, 이 가드 하나가
 * 두 매체의 렌더 대상 문서를 함께 덮는다. 편집 스코프는 같은 조립의 [RenderStackAssembler.assemble] 을 쓰고, 그 경로의 재-layout
 * 채택은 `EditorScopeRelayoutAdoptionGuardTest` 가 실 Koin 조립으로 본다.
 *
 * # 왜 실 텍스트 측정(`@GraphicsMode(NATIVE)`)인가
 *
 * 오라클 ⑵⑶ 은 실 `AndroidTextMeasurement`/`LineBreaker` 의 Paint 측정 결과(문단이
 * 몇 line 으로 wrap 되는가)에 좌우된다 — 그래서 실 측정이 도는 그래픽 모드로 구동한다.
 *
 * # 쪽수 오라클의 성격
 *
 * ⑶ 의 쪽수 하한(`>= 2`)은 측정 정밀도가 아니라 **단조성**에만 의존한다 — 어떤 개연적 실
 * 측정에서도 명백히 2페이지를 넘는 문단 수([PARAGRAPH_COUNT])를 잡는다. 쪽수 리터럴 고정
 * 대신 정준 측정 dpi 아래 두 상이 DPI 엔진의 layoutDocument chain 동등을 `LayoutChainDigest`
 * 로 봉인한다(XP-1c).
 *
 * ⑷ 는 선행 단언 두 종(문단당 `lines.size >= 2` · 첫 자식 `startCharInPara > 0`)으로
 * 픽스처가 mid-paragraph 페이지 걸침을 실제로 만들었는지를 확인한 뒤,
 * [assertDisplayConservation] 으로 표시 경계 보존(I-LE3 — 서로소·합집합·이음매 연속)을
 * 검사한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderStackAssemblerRelayoutGuardTest : BaseTest() {

    private lateinit var assembler: RenderStackAssembler

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assembler = RenderStackAssembler(
            fontResolver = FontResolver(context.assets),
            logger = NoOpLogger,
            formulaFonts = TestFormulaFonts,
            formulaRenderer = RecordingFormulaRenderer(),
            cropGeometry = DefaultImageCropGeometry()
        )
    }

    /** 저장 chain = EphemeralPage 0건인 과소 chain 문서 — 한 PermanentPage 안 다량의 문단.
     * 문단마다 `i % 3` 으로 길이를 가변화(반복 2~4회)해 문단당 2~4 line 을 만들고, 페이지
     * 경계가 문단 경계와 주기적으로 맞아떨어지지 않게 해 mid-paragraph 페이지 걸침을
     * 결정론적으로 유도한다. */
    private fun underProvisionedDocument(paragraphCount: Int = PARAGRAPH_COUNT): Document {
        val paragraphs = (0 until paragraphCount).map { i ->
            val unit = "문단 $i 오버플로우 검증용 고정 길이 텍스트 내용입니다"
            val repeatCount = (i % 3) + 2
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(
                    Run(
                        id = RunId.generate(),
                        text = unit.repeat(repeatCount),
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

    @Test
    fun XP1_assembleIsolatedReturnsLaidOutDocumentAsSoleRenderTarget() {
        val document = underProvisionedDocument()
        val inputParent = document.pages.first() as PermanentPage
        assertWithMessage("fixture precondition: 입력은 0건 저장 chain 이어야 한다")
            .that(inputParent.ephemeralPageIds).isEmpty()

        val stack = assembler.assembleIsolated(document)

        // ⑴ stack.document !== 입력 — 재-layout 산출은 새 인스턴스다.
        assertThat(stack.document).isNotSameInstanceAs(document)

        // ⑵ 입력 chain ≠ stack.document chain — 산출이 자식 chain 을 보유한다.
        val outputParent = stack.document.pages.first { it.id == inputParent.id } as PermanentPage
        assertThat(outputParent.ephemeralPageIds).isNotEmpty()

        // ⑶ stack.document.pages.size >= 2 — 자기 격자 재-layout 이 실제로 overflow 를 냈다.
        assertThat(stack.document.pages.size).isAtLeast(2)

        // 선행 단언 — 문단당 line.size >= 2 (가변 길이 픽스처가 실제로 다중 line 을 만들었는지).
        val contentArea = stack.layoutEngine.computeContentArea(outputParent.pageSettings)
        val contentWidthEmu = contentArea.right - contentArea.left
        outputParent.flow.paragraphs.forEachIndexed { paraIndex, paragraph ->
            val lineLayout = stack.layoutEngine.getLineLayout(
                document = stack.document,
                paragraphId = paragraph.id,
                contentWidthEmu = Emu(contentWidthEmu)
            )
            assertWithMessage("paraIndex=$paraIndex 의 line layout 이 null 을 반환했다")
                .that(lineLayout).isNotNull()
            assertWithMessage(
                "paraIndex=$paraIndex 가 최소 2 line 이어야 mid-paragraph 페이지 걸침을 " +
                    "결정론적으로 유도한다(실제 ${lineLayout!!.lines.size})"
            ).that(lineLayout.lines.size).isAtLeast(2)
        }

        // 선행 단언 — 첫 자식 EphemeralPage 의 시작점이 문단 경계가 아니라 문단 중간이다.
        val firstChildId = outputParent.ephemeralPageIds.first()
        val firstChild = stack.document.pages.first { it.id == firstChildId } as EphemeralPage
        assertWithMessage(
            "첫 자식 EphemeralPage($firstChildId) 의 시작점이 문단 경계에 정렬돼 mid-paragraph " +
                "걸침을 검증하지 못한다(startCharInPara=${firstChild.flowRange.startCharInPara})"
        ).that(firstChild.flowRange.startCharInPara).isGreaterThan(0)

        // ⑷ 표시 경계 보존(I-LE3) — 서로소 + 합집합 + 부모↔첫 자식 이음매 연속.
        assertDisplayConservation(stack.layoutEngine, stack.document, outputParent)
    }

    /**
     * 화면 chain 축 (XP-1c) — [RenderStackAssembler.assembleIsolated] 의
     * chain 이 화면 scope 의 측정 축을 미러링한 [CanonicalDpiStackFixtures.screenLikeChain] 과
     * 같은 line 경계를 내는지 검사한다.
     *
     * [CanonicalDpiStackFixtures.canonicalDpiDocument] 는 단독 글리프('1'·'J'·'가') 문단이 측정 DPI 72 와 160 에서 줄당
     * 글자 수가 갈리는('1' 61/62 · 'J' 66/68 · '가' 36/37) 픽스처라 [underProvisionedDocument] 대신 이 픽스처를 쓴다 —
     * 측정 격자가 매체 DPI 로 바뀌면 바로 드러난다.
     *
     * 측정 풀이 매체 래스터 DPI 를 따르던 때에는 화면 미러 chain 이 래스터 160 으로 측정해 이 단언이 실패했다. 측정 풀이
     * 정준 72 로 고정된 지금 [CanonicalDpiStackFixtures.screenLikeChain] 은 래스터 DPI 를 받지 않으므로, 이 가드는 조립 함수가
     * 화면 미러 조립과 같은 측정 경로를 쓴다는 것을 봉인한다. 실 Koin 편집 scope(래스터 160)와 격리 조립을 맞세우는 교차
     * 매체 대조는 `CrossMediaLayoutChainGuardTest` 가 진다.
     */
    @Test
    fun XP1c_screenLikeChainMatchesIsolatedChain() {
        val document = CanonicalDpiStackFixtures.canonicalDpiDocument()
        val stack = assembler.assembleIsolated(document)
        val isolatedDigest = LayoutChainDigest.of(stack.layoutEngine, stack.document)

        val screenLike = CanonicalDpiStackFixtures.screenLikeChain(document)
        assertWithMessage(
            "화면 미러 chain(측정 정준 72)이 격리 조립 chain 과 같은 line 경계를 내야 한다. " +
                "첫 불일치: ${screenLike.firstDifference(isolatedDigest)}"
        ).that(screenLike).isEqualTo(isolatedDigest)
    }

    private companion object {
        /**
         * 문단당 2~4 line(`unit.repeat((i % 3) + 2)`) × 150 문단 ≈ 450 line — 46 line/page
         * 개연 추정치로 10페이지 안팎이라 어떤 실 측정에서도 2페이지를 넘는다.
         */
        private const val PARAGRAPH_COUNT = 150
    }
}
