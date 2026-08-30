package com.starpiece.docunote.presentation.library.thumbnail

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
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
import com.starpiece.docunote.presentation.layout.FontResolver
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
 * DPI 파생 정책까지 동형이라 가드 형태도 동일하게 유지한다.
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
            logger = NoOpLogger,
            fontResolver = FontResolver(context.assets),
            byteSourceResolver = ImageByteSourceResolver.EMPTY,
        )
    }

    /** 저장 chain = EphemeralPage 0건인 과소 chain 문서 — 한 PermanentPage 안 다량의 문단. */
    private fun underProvisionedDocument(paragraphCount: Int = PARAGRAPH_COUNT): Document {
        val paragraphs = (0 until paragraphCount).map { i ->
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(
                    Run(
                        id = RunId.generate(),
                        text = "문단 $i 오버플로우 검증용 고정 길이 텍스트 내용입니다",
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

        // ⑷ 스택 엔진 질의로 전역 분할 불변식 (서로소+합집합).
        val contentArea = stack.layoutEngine.computeContentArea(outputParent.pageSettings)
        val contentWidthEmu = contentArea.right - contentArea.left
        val allPageIds = listOf(outputParent.id) + outputParent.ephemeralPageIds
        val coveredLines = mutableMapOf<Int, MutableSet<Int>>()

        for (pageId in allPageIds) {
            val slice = stack.layoutEngine.computePageTextSlice(stack.document, pageId)
            assertWithMessage("page=$pageId 의 computePageTextSlice 가 null 을 반환했다")
                .that(slice).isNotNull()
            for (entry in slice!!.entries) {
                if (entry.visibleLines.isEmpty()) continue
                val covered = coveredLines.getOrPut(entry.paraIndex) { mutableSetOf() }
                for (lineIndex in entry.visibleLines) {
                    assertWithMessage(
                        "paraIndex=${entry.paraIndex} line=$lineIndex 이 두 페이지 이상에 " +
                            "중복 배정됐다 — 전역 분할이 서로소가 아니다"
                    ).that(covered.add(lineIndex)).isTrue()
                }
            }
        }

        outputParent.flow.paragraphs.forEachIndexed { paraIndex, paragraph ->
            val lineLayout = stack.layoutEngine.getLineLayout(
                document = stack.document,
                paragraphId = paragraph.id,
                contentWidthEmu = contentWidthEmu
            )
            assertWithMessage("paraIndex=$paraIndex 의 line layout 이 null 을 반환했다")
                .that(lineLayout).isNotNull()
            val expected = (0 until lineLayout!!.lines.size).toSet()
            assertWithMessage(
                "paraIndex=$paraIndex 의 line 배정이 전 페이지 union 과 불일치한다 — 결락 또는 " +
                    "중복이 있다 (expected=$expected, covered=${coveredLines[paraIndex]})"
            ).that(coveredLines[paraIndex] ?: emptySet<Int>()).isEqualTo(expected)
        }
    }

    private companion object {
        /** 46 line/page 개연 추정치의 3배 이상 — 어떤 실 측정에서도 2페이지를 넘는다. */
        private const val PARAGRAPH_COUNT = 150
    }
}
