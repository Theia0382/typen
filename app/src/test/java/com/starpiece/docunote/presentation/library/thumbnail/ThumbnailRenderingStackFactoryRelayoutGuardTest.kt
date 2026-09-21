package com.starpiece.docunote.presentation.library.thumbnail

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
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
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.layout.fixtures.assertDisplayConservation
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.fixtures.CanonicalDpiStackFixtures
import com.starpiece.docunote.presentation.layout.fixtures.LayoutChainDigest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [ThumbnailRenderingStackFactory.create] 가 laid-out [Document] 를 스택에 실어 반환함을
 * 봉인하는 재-layout 채택 가드 (XP-2) — [com.starpiece.docunote.presentation.export.PdfRenderingStackFactoryRelayoutGuardTest]
 * (XP-1) 동형.
 *
 * `@GraphicsMode(NATIVE)` 신설 이유·오라클 성격은 XP-1 KDoc 참조 — 두 팩토리는 조립 순서·
 * DPI 파생 정책까지 동형이라 가드 형태도 동일하게 유지한다. 쪽수 리터럴 고정 대신 정준
 * 측정 dpi 아래 두 상이 DPI 엔진의 layoutDocument chain 동등을 `LayoutChainDigest` 로
 * 봉인하는 것도 XP-1 과 동형이다(XP-2c — Planning §2.5 G2, [AC1]).
 *
 * ⑷ 는 선행 단언 두 종(문단당 `lines.size >= 2` · 첫 자식 `startCharInPara > 0`)으로
 * 픽스처가 mid-paragraph 페이지 걸침을 실제로 만들었는지를 확인한 뒤,
 * [assertDisplayConservation] 으로 표시 경계 보존(I-LE3 — 서로소·합집합·이음매 연속)을
 * 검사한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThumbnailRenderingStackFactoryRelayoutGuardTest : BaseTest() {

    private lateinit var factory: ThumbnailRenderingStackFactory

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        factory = ThumbnailRenderingStackFactory(
            fontResolver = FontResolver(context.assets),
            byteSourceResolver = ImageByteSourceResolver.EMPTY,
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
    fun XP2_createReturnsLaidOutDocumentAsSoleRenderTarget() {
        val document = underProvisionedDocument()
        val inputParent = document.pages.first() as PermanentPage
        assertWithMessage("fixture precondition: 입력은 0건 저장 chain 이어야 한다")
            .that(inputParent.ephemeralPageIds).isEmpty()

        val stack = factory.create(document)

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
                contentWidthEmu = contentWidthEmu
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
     * [AC1] 화면 chain 축 (XP-2c — Planning §2.5 G2) — [ThumbnailRenderingStackFactory.create]
     * 의 chain 이 화면 DPI(160) 를 흉내 낸 [CanonicalDpiStackFixtures.screenLikeChain] 과 같은
     * line 경계를 내는지 검사한다. [PdfRenderingStackFactoryRelayoutGuardTest.XP1c_screenLikeChainAt160DiffersFromPdfChainAt72]
     * 동형(두 팩토리는 DPI SSoT 정책이 같다).
     */
    @Test
    fun XP2c_screenLikeChainAt160DiffersFromThumbnailChainAt72() {
        val document = CanonicalDpiStackFixtures.canonicalDpiDocument()
        val stack = factory.create(document)
        val thumbnailDigest = LayoutChainDigest.of(stack.layoutEngine, stack.document)

        val screenLikeAt72 = CanonicalDpiStackFixtures.screenLikeChain(document, rasterDpi = 72f)
        assertWithMessage(
            "72dpi screen-like chain 과 Thumbnail(72) chain 은 같은 DPI 이므로 항상 동등해야 " +
                "한다 (대조 leg). 첫 불일치: ${screenLikeAt72.firstDifference(thumbnailDigest)}"
        ).that(screenLikeAt72).isEqualTo(thumbnailDigest)

        val screenLikeAt160 = CanonicalDpiStackFixtures.screenLikeChain(document, rasterDpi = 160f)
        assertWithMessage(
            "화면(160) chain 이 Thumbnail(72) chain 과 같은 line 경계를 내야 한다 (정준 DPI " +
                "도입 전에는 실패 예상 — RED 자체가 기대 증거다). 첫 불일치: " +
                "${screenLikeAt160.firstDifference(thumbnailDigest)}"
        ).that(screenLikeAt160).isEqualTo(thumbnailDigest)
    }

    private companion object {
        /**
         * 문단당 2~4 line(`unit.repeat((i % 3) + 2)`) × 150 문단 ≈ 450 line — 46 line/page
         * 개연 추정치로 10페이지 안팎이라 어떤 실 측정에서도 2페이지를 넘는다.
         */
        private const val PARAGRAPH_COUNT = 150
    }
}
