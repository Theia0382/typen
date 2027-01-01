package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.DocumentMetadata
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipInputStream
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.model.domain.testing.absolutePoints

/**
 * .typen round-trip 통합 시나리오 단위 테스트
 *
 *
 * # 본 테스트의 위치 (~7 와 중복 회피)
 *
 * ~7 의 신규 단위 테스트들은 wire format / 단일 component 단위 검증에 집중합니다:
 *
 * | Stage | 신규 테스트 | 검증 단위 |
 * |-------|------------|-----------|
 * | 2 | [PolymorphicPageSerializationTest] | sealed `Page` JSON wire format (Json only) |
 * | 2 | [PolymorphicPageElementSerializationTest] | sealed `PageElement` JSON wire format (Json only) |
 * | 2 | [IdentifierInlineSerializationTest] | value class 5종 JSON inline (Json only) |
 * | 3 | [DocumentMetadataSerializationTest] | DocumentMetadata Instant ISO-8601 (Json only) |
 * | 4 | [TypenDisplayNameSsotTest] | manifest.json.displayName ↔ Document.metadata.displayName 단순 SSoT |
 * | 5 | (Library / Repository 영역, 별 이슈) | createDocument / rename 흐름 |
 * | 6 | [SchemaVersionLooseTest] | manifest.formatVersion Loose (Major) |
 * | 6 | [ForwardCompatTest] | document.json `ignoreUnknownKeys` + sealed unknown strict-fail |
 * | 6 | [DocumentValidatorAutoInvocationTest] | deserialize 시 DocumentValidator 자동 호출 |
 *
 * 본 테스트는 위 *단일 component* 단위 검증을 결합한 **wire 2.x end-to-end ZIP 외피
 * round-trip** 시나리오를 봉인합니다 — 2.7 테스트 writer([Typen27TestWriter]) → ZIP byte → 앱의 2.x 읽기 경로
 * (`TypenDocumentSerializer.open` 의 Major 2 갈래)의 모델 동등성을 검증합니다. 앱은 2.x 를 쓰지 않으므로(쓰기는 현행 형식 하나)
 * 쓰기 쪽은 테스트 writer 이고, 검증 대상은 2.x 문서를 여는 생산 reader 다. 3.x 판 왕복은 `v3` 패키지 테스트 몫이다.
 *
 * # 검증 매트릭스
 *
 * | 시나리오 | 검증 | AC |
 * |---------|------|----|
 * | 1. createEmpty (PermanentPage 1 + 빈 paragraph) | ZIP round-trip 모델 동등 | #1 |
 * | 2. PermanentPage 1 + 자식 EphemeralPage 1 + flowRange | flowRange / ephemeralPageIds 보존 | #1 |
 * | 3. PermanentPage 1 + overlays (Stroke + Shape + Image) + zOrder | 다형 + zOrder 순서 보존 | #1 |
 * | 4. 다중 PermanentPage (흐름 분리, ephemeral 자식 혼재) | pages 시퀀스 + 흐름 owner 보존 | #1 |
 * | 5. paragraph 1 개를 두 EphemeralPage 의 char range 로 분할 () | char-level FlowRange 4 필드 wire format 보존 | #1 |
 * | 6. manifest.formatVersion = "2.7" wire format | 2.7 테스트 writer 가 "2.7" 출력 + 2.x reader 정상 round-trip | #1 |
 * | 7. RectEMU / PointEMU Long 좌표 round-trip () | v2.4 wire format Long 좌표 보존 | #1 |
 * | 5종 Identifier round-trip | 5종 value class id 모두 raw String round-trip | #1 |
 * | DocumentMetadata round-trip (Instant + displayName) | metadata 3 필드 보존 | #1, #2 |
 *
 * # 비검증 영역 (다른 Stage 영역)
 *
 * - JSON wire format (discriminator / inline) — 두 테스트
 * - Instant ISO-8601 자체 — [DocumentMetadataSerializationTest]
 * - manifest.formatVersion Loose / forward compat — 두 테스트
 * - DocumentValidator 호출 — [DocumentValidatorAutoInvocationTest]
 * - Library / Repository 흐름 (createDocument / rename / saveDocument) — 별 영역
 *
 * # 테스트 정책
 *
 * 2.7 테스트 writer 와 production [TypenDocumentSerializer] 의 읽기를 짝지어
 * 실 ZIP 외피 (mimetype + manifest + document.json + media) round-trip 을 봉인합니다.
 * 본 정책으로 wire format 단위 검증과 ZIP 외피 / SHA-256 / DocumentValidator 호출
 * 흐름의 결합부 회귀 안전망이 성립합니다.
 *
 * 본 테스트의 모든 시나리오는 media 항목이 없는 .typen 만 다룹니다 — 이미지 element 의 ZIP round-trip 은
 * [ShapeImageElementRoundTripTest], media 항목 누락 시 거부(CorruptedContainerException)는
 * [ImageMediaContainerGuardTest] 가 검증합니다.
 *
 * @see TypenDocumentSerializer
 * @see Document
 * @see DocumentMetadata
 */
/**
 * — fixture 가 Domain Invariant (I-PP3 char-level cover,
 * I-PP4 sort/gap, I-EP4 char-level 부모 paragraphs 안 유효) 와 정합. UDQ-17 = β (자식 2 개
 * 분배 + 시나리오 의미 보존) 적용.
 *
 * - 시나리오 1 / 3 / 6 / Metadata 2종 / 5종 Identifier nested: 자식 0 → I-PP3 자연 만족
 * (cover 만족 — `validatePP3` 안 자식 0 path)
 * - 시나리오 2: 자식 1 → 자식 2 분배 (eph-s2-A: P0, eph-s2-1: P1+P2 — cover [(0,0), (3,0)))
 * - 시나리오 4: perm1 자식 1 → 자식 2 분배 (eph-s4-A: pA, eph-s4-B: pB — cover [(0,0), (2,0)))
 * - 시나리오 5: 자식 2 cover (paragraph 0 char-level [0,5) + [(0,5), (2,0)) — 이미 정합)
 */
class TypenV2RoundtripTest : BaseTest() {

 private val serializer = testTypenSerializer()

 // ============================================================
 // 시나리오 1 — 빈 Document (createEmpty)
 // ============================================================

 @Test
 fun `시나리오 1 - createEmpty Document 가 ZIP round-trip 후 모델 동등하다`() {
 // Given: createEmpty 의 최소 valid 구조 (PermanentPage 1 + 빈 Paragraph 1 + 빈 Run 1)
 val original = Document.createEmpty()

 // When: serialize → ZIP byte → deserialize
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: pages 시퀀스 + DocumentId 보존
 assertThat(restored.id.raw).isEqualTo(original.id.raw)
 assertThat(restored.pages).hasSize(1)
 assertThat(restored.pages.first()).isInstanceOf(PermanentPage::class.java)

 val restoredPage = restored.pages.first() as PermanentPage
 val originalPage = original.pages.first() as PermanentPage
 assertThat(restoredPage.id.raw).isEqualTo(originalPage.id.raw)
 assertThat(restoredPage.flow.paragraphs).hasSize(1)
 assertThat(restoredPage.flow.paragraphs.first().runs).hasSize(1)
 assertThat(restoredPage.flow.paragraphs.first().runs.first().text).isEqualTo("")
 assertThat(restoredPage.ephemeralPageIds).isEmpty()
 assertThat(restoredPage.overlays).isEmpty()

 // metadata 는 createEmpty 가 null 로 생성하나 displayName 동기화 정책에 따라
 // serialize 시 metadata 가 자동 생성될 수 있음 — 본 시나리오에서 metadata 는 검증 대상 아님.
 }

 // ============================================================
 // 시나리오 2 — PermanentPage 1 + 자식 EphemeralPage 1 + flowRange
 // ============================================================

 @Test
 fun `시나리오 2 - 부모 PermanentPage + 자식 EphemeralPage 가 ZIP round-trip 후 flowRange 보존된다`() {
 // Given (UDQ-17=β — 자식 2 분배 / Plan §3.5.2):
 // PermanentPage.flow = paragraph 3 개 (P0=First, P1=Second, P2=Third)
 // 자식 EphemeralPage 2 개:
 // - eph-s2-A: flowRange [(0,0), (1,0)) → P0 만 (cover {P0})
 // - eph-s2-1: flowRange [(1,0), (3,0)) → P1 + P2 (cover {P1, P2})
 // I-PP3 ✓ (lastEnd=(3,0)=parent.size — 부모 표시 구간 ∪ 자식 union 이 flow 전체를 cover)
 // I-PP4 ✓ (eph-s2-A.end == eph-s2-1.start)
 // I-EP4 ✓ (모든 char range 가 부모 paragraphs 안 유효)
 // I-D4 ✓ (자식 EphemeralPage 들이 부모 PermanentPage 다음 — pages 시퀀스 정합)
 val perm = PermanentPage(
 id = PageId("perm-s2-1"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(
 paragraphs = listOf(
 paragraph("para-s2-1", "First"),
 paragraph("para-s2-2", "Second"),
 paragraph("para-s2-3", "Third")
 )
 ),
 ephemeralPageIds = listOf(PageId("eph-s2-A"), PageId("eph-s2-1"))
 )
 val ephA = EphemeralPage(
 id = PageId("eph-s2-A"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 // [(0,0), (1,0)) — P0 (First) 만
 flowRange = FlowRange(
 startParaIndex = 0,
 startCharInPara = 0,
 endParaIndex = 1,
 endCharInPara = 0
 )
 )
 val eph = EphemeralPage(
 id = PageId("eph-s2-1"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 // [(1,0), (3,0)) — P1 (Second) + P2 (Third)
 flowRange = FlowRange(
 startParaIndex = 1,
 startCharInPara = 0,
 endParaIndex = 3,
 endCharInPara = 0
 )
 )
 val original = Document(
 id = DocumentId("doc-s2"),
 pages = listOf(perm, ephA, eph),
 metadata = null
 )

 // When
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: 페이지 시퀀스 (perm + 자식 2) + 부모-자식 PageId 매칭 + 두 자식 flowRange 보존
 assertThat(restored.pages).hasSize(3)
 assertThat(restored.pages[0]).isInstanceOf(PermanentPage::class.java)
 assertThat(restored.pages[1]).isInstanceOf(EphemeralPage::class.java)
 assertThat(restored.pages[2]).isInstanceOf(EphemeralPage::class.java)

 val restoredPerm = restored.pages[0] as PermanentPage
 val restoredEphA = restored.pages[1] as EphemeralPage
 val restoredEph = restored.pages[2] as EphemeralPage

 assertThat(restoredPerm.id.raw).isEqualTo("perm-s2-1")
 assertThat(restoredPerm.flow.paragraphs).hasSize(3)
 assertThat(restoredPerm.flow.paragraphs.map { it.runs.first().text })
 .containsExactly("First", "Second", "Third").inOrder()
 // ephemeralPageIds 순서 = 자식 EphemeralPage flowRange 순서 (I-D4)
 assertThat(restoredPerm.ephemeralPageIds)
 .containsExactly(PageId("eph-s2-A"), PageId("eph-s2-1")).inOrder()

 // 자식 2 의 flowRange 모두 raw round-trip 보존
 assertThat(restoredEphA.id.raw).isEqualTo("eph-s2-A")
 assertThat(restoredEphA.flowRange).isEqualTo(FlowRange(0, 0, 1, 0))
 assertThat(restoredEphA.overlays).isEmpty() // I-EP1

 assertThat(restoredEph.id.raw).isEqualTo("eph-s2-1")
 assertThat(restoredEph.flowRange).isEqualTo(FlowRange(1, 0, 3, 0))
 assertThat(restoredEph.overlays).isEmpty() // I-EP1
 }

 // ============================================================
 // 시나리오 3 — PermanentPage + overlays (Stroke / Shape / Image) + zOrder
 // ============================================================

 @Test
 fun `시나리오 3 - overlays (Stroke + Shape + Image 각 1) 가 ZIP round-trip 후 zOrder 순서 보존된다`() {
 // Given: 하나의 PermanentPage 에 3 종 overlay 혼재 + zOrder 명시
 val stroke = testStroke(
 id = ElementId("elem-stroke-s3"),
 bounds = RectEMU(left = Emu(100), top = Emu(100), right = Emu(1100), bottom = Emu(1100)),
 zOrder = 10,
 penType = PenType.PRESSURE_PEN,
 color = 0xFF112233.toInt(),
 baseWidth = 2.5f,
 points = listOf(
 StrokePoint(x = Emu(100L), y = Emu(100L), pressure = 0.3f, timestamp = 1000L),
 StrokePoint(x = Emu(600L), y = Emu(600L), pressure = 0.7f, timestamp = 1100L),
 StrokePoint(x = Emu(1100L), y = Emu(1100L), pressure = 1.0f, timestamp = 1200L)
 )
 )
 val shape = ShapeElement(
 id = ElementId("elem-shape-s3"),
 bounds = RectEMU(left = Emu(200), top = Emu(200), right = Emu(1200), bottom = Emu(1200)),
 zOrder = 20,
 shapeType = ShapeType.RECTANGLE,
 geometry = ShapeGeometry(
 vertices = listOf(PointEMU(Emu(200), Emu(200)), PointEMU(Emu(1200), Emu(1200)))
 ),
 style = ShapeStyle.DEFAULT,
 transform = ElementTransform.IDENTITY
 )
 // 본 시나리오는 ImageElement 가 *없는* 형태로 검증한다 (ImageElement round-trip 은
 // ShapeImageElementRoundTripTest · PolymorphicPageElementSerializationTest 가 봉인 — 중복 회피).
 // 시나리오 3 의 핵심은 *다형 List + 구 실효 순서 보존*(zOrder 값은 로드 시 겹침 층 값으로
 // 재배정) 이며 image 는 다음 시나리오에서 제외.
 val perm = PermanentPage(
 id = PageId("perm-s3-1"),
 pageSettings = PageSettings.DEFAULT,
 overlays = listOf(stroke, shape),
 flow = TextFlow(
 paragraphs = listOf(paragraph("para-s3-1", "Overlay-bearing page"))
 ),
 ephemeralPageIds = emptyList()
 )
 val original = Document(
 id = DocumentId("doc-s3"),
 pages = listOf(perm),
 metadata = null
 )

 // When
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: 다형 overlays 가 type 보존 + zOrder 정렬 보존
 val restoredPage = restored.pages.first() as PermanentPage
 assertThat(restoredPage.overlays).hasSize(2)
 assertThat(restoredPage.overlays[0]).isInstanceOf(StrokeElement::class.java)
 assertThat(restoredPage.overlays[1]).isInstanceOf(ShapeElement::class.java)

 val restoredStroke = restoredPage.overlays[0] as StrokeElement
 assertThat(restoredStroke.id).isEqualTo(ElementId("elem-stroke-s3"))
 // 정규화: 옛 zOrder(10)가 아니라 StackingTier.HANDWRITING 값(1)으로 재배정된다.
 assertThat(restoredStroke.zOrder).isEqualTo(1)
 assertThat(restoredStroke.penType).isEqualTo(PenType.PRESSURE_PEN)
 assertThat(restoredStroke.color).isEqualTo(0xFF112233.toInt())
 assertThat(restoredStroke.baseWidth.value).isEqualTo(2.5f)
 assertThat(restoredStroke.absolutePoints).hasSize(3)
 assertThat(restoredStroke.absolutePoints[1].pressure).isEqualTo(0.7f)

 val restoredShape = restoredPage.overlays[1] as ShapeElement
 assertThat(restoredShape.id).isEqualTo(ElementId("elem-shape-s3"))
 // 정규화: 옛 zOrder(20)가 아니라 StackingTier.GRAPHICS 값(0)으로 재배정된다.
 assertThat(restoredShape.zOrder).isEqualTo(0)
 assertThat(restoredShape.shapeType).isEqualTo(ShapeType.RECTANGLE)
 assertThat(restoredShape.geometry.vertices).hasSize(2)
 }

 // ============================================================
 // 시나리오 4 — 중첩 Document (다중 PermanentPage + 흐름 분리)
 // ============================================================

 @Test
 fun `시나리오 4 - 다중 PermanentPage (흐름 분리) 가 ZIP round-trip 후 페이지 시퀀스 보존된다`() {
 // Given (UDQ-17=β — 자식 2 분배 / Plan §3.5.3):
 // PermanentPage 2 개 (각각 자기 흐름 owner)
 // - perm1: paragraphs=[pA, pB] (size=2), 자식 2 (eph-s4-A: pA, eph-s4-B: pB) — cover
 // - perm2: paragraphs=[p2A] (size=1), 자식 0 → I-PP3 cover 자연 만족
 // I-D4 ✓ (perm1 의 자식들이 perm1 다음 + perm2 가 그 뒤)
 val perm1 = PermanentPage(
 id = PageId("perm-s4-1"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(
 paragraphs = listOf(
 paragraph("p-s4-1-1", "Doc1-P1"),
 paragraph("p-s4-1-2", "Doc1-P2")
 )
 ),
 ephemeralPageIds = listOf(PageId("eph-s4-A"), PageId("eph-s4-B"))
 )
 val ephA = EphemeralPage(
 id = PageId("eph-s4-A"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 // [(0,0), (1,0)) — pA (Doc1-P1)
 flowRange = FlowRange(
 startParaIndex = 0,
 startCharInPara = 0,
 endParaIndex = 1,
 endCharInPara = 0
 )
 )
 val ephB = EphemeralPage(
 id = PageId("eph-s4-B"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 // [(1,0), (2,0)) — pB (Doc1-P2)
 flowRange = FlowRange(
 startParaIndex = 1,
 startCharInPara = 0,
 endParaIndex = 2,
 endCharInPara = 0
 )
 )
 val perm2 = PermanentPage(
 id = PageId("perm-s4-2"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(
 paragraphs = listOf(
 paragraph("p-s4-2-1", "Doc2-P1")
 )
 ),
 ephemeralPageIds = emptyList()
 )
 val original = Document(
 id = DocumentId("doc-s4"),
 // pages 시퀀스: I-D4 (perm1 의 자식 2 가 perm1 다음, 그 뒤 perm2)
 pages = listOf(perm1, ephA, ephB, perm2),
 metadata = null
 )

 // When
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: 4-page 시퀀스 + 흐름 owner 분리 보존
 assertThat(restored.pages).hasSize(4)
 assertThat(restored.pages[0]).isInstanceOf(PermanentPage::class.java)
 assertThat(restored.pages[1]).isInstanceOf(EphemeralPage::class.java)
 assertThat(restored.pages[2]).isInstanceOf(EphemeralPage::class.java)
 assertThat(restored.pages[3]).isInstanceOf(PermanentPage::class.java)

 val restoredPerm1 = restored.pages[0] as PermanentPage
 val restoredEphA = restored.pages[1] as EphemeralPage
 val restoredEphB = restored.pages[2] as EphemeralPage
 val restoredPerm2 = restored.pages[3] as PermanentPage

 // 흐름 owner 분리 검증 — 각 PermanentPage 가 자기 흐름 보유 (instance identity)
 assertThat(restoredPerm1.flow).isNotSameInstanceAs(restoredPerm2.flow)
 assertThat(restoredPerm1.flow.paragraphs).hasSize(2)
 assertThat(restoredPerm2.flow.paragraphs).hasSize(1)
 assertThat(restoredPerm1.flow.paragraphs.map { it.runs.first().text })
 .containsExactly("Doc1-P1", "Doc1-P2").inOrder()
 assertThat(restoredPerm2.flow.paragraphs.first().runs.first().text).isEqualTo("Doc2-P1")

 // I-D4 — perm1 의 자식 EphemeralPage 의 등장 순서 = ephemeralPageIds 순서
 assertThat(restoredPerm1.ephemeralPageIds)
 .containsExactly(PageId("eph-s4-A"), PageId("eph-s4-B")).inOrder()
 // perm2 는 자식 0 (cover 자연 만족)
 assertThat(restoredPerm2.ephemeralPageIds).isEmpty()

 // 자식 2 flowRange 보존
 assertThat(restoredEphA.flowRange).isEqualTo(FlowRange(0, 0, 1, 0))
 assertThat(restoredEphB.flowRange).isEqualTo(FlowRange(1, 0, 2, 0))
 }

 // ============================================================
 // value class Identifier 5종 — Document 안 nested round-trip
 // ============================================================

 @Test
 fun `5종 Identifier 는 Document 안 nested 시 모두 raw String round-trip 보존된다`() {
 // Given: 5종 식별자 모두 명시적 raw String 으로 생성 → Document 트리 구성
 val docId = DocumentId("doc-id-rt-1")
 val pageId = PageId("page-id-rt-1")
 val elementId = ElementId("elem-id-rt-1")
 val paragraphId = ParagraphId("para-id-rt-1")
 val runId = RunId("run-id-rt-1")

 val original = Document(
 id = docId,
 pages = listOf(
 PermanentPage(
 id = pageId,
 pageSettings = PageSettings.DEFAULT,
 overlays = listOf(
 ShapeElement(
 id = elementId,
 bounds = RectEMU(Emu(0), Emu(0), Emu(500), Emu(500)),
 zOrder = 0,
 shapeType = ShapeType.LINE,
 geometry = ShapeGeometry(
 vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(500), Emu(500)))
 )
 )
 ),
 flow = TextFlow(
 paragraphs = listOf(
 Paragraph(
 id = paragraphId,
 format = ParagraphFormat(),
 runs = listOf(
 Run(
 id = runId,
 text = "5-id round-trip",
 format = TextFormat()
 )
 )
 )
 )
 ),
 ephemeralPageIds = emptyList()
 )
 ),
 metadata = null
 )

 // When
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: 5종 식별자 모두 raw 동등
 assertThat(restored.id).isEqualTo(docId)
 val restoredPage = restored.pages.first() as PermanentPage
 assertThat(restoredPage.id).isEqualTo(pageId)
 assertThat(restoredPage.overlays.first().id).isEqualTo(elementId)
 val restoredPara = restoredPage.flow.paragraphs.first()
 assertThat(restoredPara.id).isEqualTo(paragraphId)
 assertThat(restoredPara.runs.first().id).isEqualTo(runId)
 }

 // ============================================================
 // DocumentMetadata round-trip — Document 안 metadata 포함 ZIP 외피 검증
 // ============================================================

 @Test
 fun `DocumentMetadata (Instant + displayName) 가 ZIP round-trip 후 보존된다`() {
 // Given: 메타데이터 3 필드 모두 명시 — Json 단위 검증과 다른 측면 (ZIP 외피 통합)
 val createdAt = Instant.parse("2026-05-01T00:00:00Z")
 val modifiedAt = Instant.parse("2026-05-03T12:34:56Z")
 val baseDoc = Document.createEmpty()
 val original = Document(
 id = baseDoc.id,
 pages = baseDoc.pages,
 metadata = DocumentMetadata(
 displayName = "Round-trip Meta",
 createdAt = createdAt,
 modifiedAt = modifiedAt
 )
 )

 // When
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: metadata 3 필드 보존 (Instant 정밀도 포함)
 assertThat(restored.metadata).isNotNull()
 assertThat(restored.metadata!!.displayName).isEqualTo("Round-trip Meta")
 assertThat(restored.metadata!!.createdAt).isEqualTo(createdAt)
 assertThat(restored.metadata!!.modifiedAt).isEqualTo(modifiedAt)
 }

 @Test
 fun `DocumentMetadata 가 null 인 Document 도 ZIP round-trip 후 정상 로드된다`() {
 // Given: createEmpty 는 metadata = null 로 시작하지만 displayName SSoT 동기화에
 // 따라 serialize 시 manifest.displayName fallback ("") 만 발생하고 Document.metadata
 // 는 그대로 null 유지 (재구성 시 document.json 안 metadata 가 없으므로 null 자연 복원).
 val original = Document.createEmpty()
 assertThat(original.metadata).isNull() // sanity

 // When
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: metadata 가 null 그대로 (encodeDefaults=true + 모든 metadata 필드 nullable 자동 처리)
 // 단, kotlinx.serialization 의 encodeDefaults 정책상 null 디폴트가 명시 인코딩될 수 있어
 // round-trip 후 metadata != null 일 수 있음 (DocumentMetadata 객체는 존재하나 모든 필드 null).
 // 어느 경우든 displayName 은 null 또는 빈 — 본 테스트는 *deserialize 가 정상 통과* 만 검증.
 // (metadata == null 인지 vs 모든 필드 null 인지는 implementation detail — 본 시나리오 비검증)
 // 다만, 모델이 잘못 구성되면 deserialize 자체가 throw 하므로 "정상 통과 + 1개 페이지" 만 봉인.
 assertThat(restored.pages).hasSize(1)
 }

 // ============================================================
 // 시나리오 5 — char-level FlowRange (paragraph 1 개를 두 EphemeralPage 의 char range 로 분할)
 //
 // ============================================================

 @Test
 fun `시나리오 5 - paragraph 1 개를 두 EphemeralPage 의 char range 로 분할한 round-trip 시 4 필드 보존된다`() {
 // Given: PermanentPage 의 flow 가 paragraph 2 개 ("Hello World" + "Second")
 // 자식 EphemeralPage 2 개:
 // - eph-A: paragraph 0 의 [0, 5) char range ("Hello") → 단일 paragraph 내 char-level slice
 // - eph-B: paragraph 0 의 [5, end) ~ paragraph 2 (TextFlow 끝) 까지 ("World" + "Second")
 // — char-level 4 필드 wire format 의 핵심: startCharInPara=0,5 / endCharInPara=5,0
 // — I-PP4 (char-level 정렬 + gap / overlap 없음) + I-EP4 (부모 paragraphs 안 유효) 모두 PASS
 val paraHello = Paragraph(
 id = ParagraphId("para-s5-hello"),
 format = ParagraphFormat(),
 runs = listOf(
 Run(
 id = RunId("run-s5-hello"),
 text = "Hello World", // textLength = 11
 format = TextFormat()
 )
 )
 )
 val paraSecond = paragraph("para-s5-second", "Second")

 val perm = PermanentPage(
 id = PageId("perm-s5-1"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(paraHello, paraSecond)),
 ephemeralPageIds = listOf(PageId("eph-s5-A"), PageId("eph-s5-B"))
 )
 val ephA = EphemeralPage(
 id = PageId("eph-s5-A"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 // [0:0, 0:5) — "Hello" 만 (single-paragraph char slice)
 flowRange = FlowRange(
 startParaIndex = 0,
 startCharInPara = 0,
 endParaIndex = 0,
 endCharInPara = 5
 )
 )
 val ephB = EphemeralPage(
 id = PageId("eph-s5-B"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 // [0:5, 2:0) — "World" 부터 TextFlow 끝까지 — gap / overlap 없음 (I-PP4)
 flowRange = FlowRange(
 startParaIndex = 0,
 startCharInPara = 5,
 endParaIndex = 2,
 endCharInPara = 0
 )
 )
 // I-D4 — 자식 EphemeralPage 들이 부모 PermanentPage 다음에 배치 + ephemeralPageIds 순서 일치
 val original = Document(
 id = DocumentId("doc-s5"),
 pages = listOf(perm, ephA, ephB),
 metadata = null
 )

 // When: serialize → ZIP byte → deserialize (DocumentValidator.validate 자동 호출 — 신규 invariant 통과)
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: 4 필드 wire format 보존 + 사전적 비교 invariant 통과
 assertThat(restored.pages).hasSize(3)
 val restoredPerm = restored.pages[0] as PermanentPage
 val restoredEphA = restored.pages[1] as EphemeralPage
 val restoredEphB = restored.pages[2] as EphemeralPage

 assertThat(restoredPerm.flow.paragraphs).hasSize(2)
 assertThat(restoredPerm.flow.paragraphs[0].runs.first().text).isEqualTo("Hello World")
 assertThat(restoredPerm.flow.paragraphs[1].runs.first().text).isEqualTo("Second")

 // FlowRange 4 필드 모두 round-trip 보존 (kotlinx.serialization 자동 처리 — TypenDocumentSerializer 변경 0)
 assertThat(restoredEphA.flowRange).isEqualTo(FlowRange(0, 0, 0, 5))
 assertThat(restoredEphA.flowRange.startCharInPara).isEqualTo(0)
 assertThat(restoredEphA.flowRange.endCharInPara).isEqualTo(5)

 assertThat(restoredEphB.flowRange).isEqualTo(FlowRange(0, 5, 2, 0))
 assertThat(restoredEphB.flowRange.startCharInPara).isEqualTo(5)
 assertThat(restoredEphB.flowRange.endCharInPara).isEqualTo(0)
 }

 // ============================================================
 // 시나리오 6 — manifest.formatVersion = "2.7" wire format 검증
 // (2.7 테스트 writer 의 manifest 와 2.x reader 의 2.7 처리)
 // ============================================================

 @Test
 fun `시나리오 6 - writer 가 manifest_formatVersion = 2_7 출력하고 reader 가 2_7 정상 처리`() {
 // Given: createEmpty Document
 val original = Document.createEmpty()

 // When: serialize → manifest.formatVersion 추출 (2.7 테스트 writer 는 "2.7" 을 쓴다)
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val zipBytes = out.toByteArray()

 // manifest.json entry 만 추출하여 raw JSON 검증 (writer 의 wire format 봉인)
 val manifestJson = ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
 var found: String? = null
 var entry = zin.nextEntry
 while (entry != null) {
 if (entry.name == TypenFormat.MANIFEST_ENTRY_NAME) {
 found = zin.readBytes().toString(Charsets.UTF_8)
 break
 }
 zin.closeEntry()
 entry = zin.nextEntry
 }
 found
 }

 // Then: manifest.json 안 formatVersion 이 "2.7" (minor bump 후 wire format)
 assertThat(manifestJson).isNotNull()
 assertThat(manifestJson!!).contains("\"formatVersion\":\"2.7\"")

 // reader 가 동일 file 정상 round-trip (Loose Major 정책 — 같은 major)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(zipBytes))
 assertThat(restored.pages).hasSize(1)
 assertThat(restored.pages.first()).isInstanceOf(PermanentPage::class.java)
 }

 // ============================================================
 // 시나리오 7 — RectEMU / PointEMU Long 좌표 round-trip
 // (— RectEMU/PointEMU Int → Long 격상의
 // wire format 차원 minor bump (v2.3 → v2.4) round-trip 봉인)
 // ============================================================

 @Test
 fun `시나리오 7 - RectEMU와 PointEMU Long 좌표 (v2_4 wire format) 가 ZIP round-trip 후 보존된다`() {
 // Given: ShapeElement.bounds + ShapeGeometry.vertices 가 Long 좌표 (v2.4 wire format).
 // Int 범위 안 좌표 (실사용 영역) — kotlinx-serialization 의 JSON number 자연 호환
 // 으로 v2.3 reader 도 동일 wire format 을 정상 디코딩.
 //
 // 검증 대상:
 // - RectEMU.bounds (left/top/right/bottom: Long) round-trip
 // - PointEMU.vertices (x/y: Long) round-trip
 // - ElementTransform.translateXEmu / translateYEmu (Long) round-trip
 val shape = ShapeElement(
 id = ElementId("elem-shape-s7"),
 bounds = RectEMU(
 left = Emu(100_000L),
 top = Emu(200_000L),
 right = Emu(1_500_000L),
 bottom = Emu(2_300_000L)
 ),
 zOrder = 0,
 shapeType = ShapeType.POLYGON,
 geometry = ShapeGeometry(
 vertices = listOf(
 PointEMU(x = Emu(100_000L), y = Emu(200_000L)),
 PointEMU(x = Emu(800_000L), y = Emu(200_000L)),
 PointEMU(x = Emu(1_500_000L), y = Emu(2_300_000L))
 )
 ),
 style = ShapeStyle.DEFAULT,
 transform = ElementTransform(
 offsetX = Emu(50_000L),
 offsetY = Emu(75_000L),
 rotation = 0f,
 scaleX = 1f,
 scaleY = 1f
 )
 )
 val perm = PermanentPage(
 id = PageId("perm-s7-1"),
 pageSettings = PageSettings.DEFAULT,
 overlays = listOf(shape),
 flow = TextFlow(
 paragraphs = listOf(paragraph("para-s7-1", "Long-coord page"))
 ),
 ephemeralPageIds = emptyList()
 )
 val original = Document(
 id = DocumentId("doc-s7"),
 pages = listOf(perm),
 metadata = null
 )

 // When: serialize → ZIP byte → deserialize
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: Long 좌표가 모두 raw 동등 round-trip
 val restoredPage = restored.pages.first() as PermanentPage
 assertThat(restoredPage.overlays).hasSize(1)
 val restoredShape = restoredPage.overlays.first() as ShapeElement

 // RectEMU.bounds round-trip (Long 4 필드)
 assertThat(restoredShape.bounds.left).isEqualTo(Emu(100_000L))
 assertThat(restoredShape.bounds.top).isEqualTo(Emu(200_000L))
 assertThat(restoredShape.bounds.right).isEqualTo(Emu(1_500_000L))
 assertThat(restoredShape.bounds.bottom).isEqualTo(Emu(2_300_000L))

 // PointEMU.vertices round-trip (Long 2 필드 × 3 정점)
 assertThat(restoredShape.geometry.vertices).hasSize(3)
 assertThat(restoredShape.geometry.vertices[0].x).isEqualTo(Emu(100_000L))
 assertThat(restoredShape.geometry.vertices[0].y).isEqualTo(Emu(200_000L))
 assertThat(restoredShape.geometry.vertices[2].x).isEqualTo(Emu(1_500_000L))
 assertThat(restoredShape.geometry.vertices[2].y).isEqualTo(Emu(2_300_000L))

 // ElementTransform Long 필드 round-trip
 assertThat(restoredShape.transform.offsetX.value).isEqualTo(50_000L)
 assertThat(restoredShape.transform.offsetY.value).isEqualTo(75_000L)
 }

 // ============================================================
 // 시나리오 8 — StrokePoint Long boundary round-trip
 // (— D-164-1=A + D-164-2=B + D-164-7=B
 // 회귀 testcase 신규 — StrokePoint x/y Int → Long 격상 후 Long boundary 영역 안
 // RoundTrip 정합 보존 검증)
 // ============================================================

 /**
 * **— Long boundary RoundTrip 회귀 검증**.
 *
 * StrokePoint x/y 가 Long 격상 (D-164-1=A) 후, Int 영역을 초과하는 좌표
 * (`Long.MAX_VALUE / 4` 영역) 안 ZIP round-trip 정합 보존을 검증한다.
 *
 * **검증 의도**:
 * - `Long.MAX_VALUE / 4 = 2_305_843_009_213_693_951L` (Int.MAX_VALUE = 2_147_483_647 의
 * 약 10^9 배 초과 영역)
 * - kotlinx-serialization JSON 안 Long 직렬 표현 정합 (수치 literal 그대로) 보장
 * - overflow 안 안전성 — JSON encode/decode 양방향에서 wider Long 영역 보존
 *
 * 본 testcase 는 .typen ZIP 외피 round-trip 안 Long boundary 영역 wire format 보존 검증.
 */
 @Test
 fun `시나리오 8 - StrokePoint Long boundary 좌표가 ZIP round-trip 후 보존된다`() {
 // Given: StrokePoint x/y 가 Long.MAX_VALUE / 4 영역 (Int 영역 초과)
 val boundaryX1: Long = Long.MAX_VALUE / 4
 val boundaryY1: Long = Long.MAX_VALUE / 4
 val boundaryX2: Long = Long.MAX_VALUE / 4 + 1_000_000L
 val boundaryY2: Long = Long.MAX_VALUE / 4 - 2_000_000L

 val stroke = testStroke(
 id = ElementId("elem-stroke-s8"),
 // bounds Long 영역 — RectEMU 도 Long 정합 (163 )
 bounds = RectEMU(
 left = Emu(boundaryX1 - 100L),
 top = Emu(boundaryY2 - 100L),
 right = Emu(boundaryX2 + 100L),
 bottom = Emu(boundaryY1 + 100L)
 ),
 zOrder = 0,
 penType = PenType.PEN,
 color = 0xFF000000.toInt(),
 baseWidth = 2.0f,
 points = listOf(
 StrokePoint(x = Emu(boundaryX1), y = Emu(boundaryY1), pressure = 0.5f, timestamp = 1_000L),
 StrokePoint(x = Emu(boundaryX2), y = Emu(boundaryY2), pressure = 0.9f, timestamp = 1_100L)
 )
 )
 val perm = PermanentPage(
 id = PageId("perm-s8-1"),
 pageSettings = PageSettings.DEFAULT,
 overlays = listOf(stroke),
 flow = TextFlow(
 paragraphs = listOf(paragraph("para-s8-1", "Long-boundary stroke page"))
 ),
 ephemeralPageIds = emptyList()
 )
 val original = Document(
 id = DocumentId("doc-s8"),
 pages = listOf(perm),
 metadata = null
 )

 // When: serialize → ZIP byte → deserialize
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

 // Then: Long boundary 좌표 모두 raw 동등 round-trip (Int narrow truncation 회피 검증)
 val restoredPage = restored.pages.first() as PermanentPage
 val restoredStroke = restoredPage.overlays.first() as StrokeElement
 assertThat(restoredStroke.absolutePoints).hasSize(2)
 // 본질적 회귀 검증 — Long.MAX_VALUE / 4 영역 안 raw 동등 (Int 격상 후 영역 회귀 발생 시 fail)
 assertThat(restoredStroke.absolutePoints[0].x).isEqualTo(Emu(boundaryX1))
 assertThat(restoredStroke.absolutePoints[0].y).isEqualTo(Emu(boundaryY1))
 assertThat(restoredStroke.absolutePoints[1].x).isEqualTo(Emu(boundaryX2))
 assertThat(restoredStroke.absolutePoints[1].y).isEqualTo(Emu(boundaryY2))
 // bounds Long 영역 동반 검증
 assertThat(restoredStroke.bounds.left).isEqualTo(Emu(boundaryX1 - 100L))
 assertThat(restoredStroke.bounds.right).isEqualTo(Emu(boundaryX2 + 100L))
 }

 // ============================================================
 // 시나리오 9 — backward compatibility (pre-164 Int-encoded `.typen` → Long decode)
 // (— D-164-2=B + D-164-7=B
 // 회귀 testcase 신규 — wire format bump 회피 (v2.4 보존) 안
 // kotlinx-serialization Int↔Long JSON 자연 호환 검증)
 // ============================================================

 /**
 * **— backward compatibility 회귀 검증**.
 *
 * D-164-2=B / D-164-7=B 결정 — wire format bump 회피 (v2.4 보존). 사유: kotlinx-serialization
 * JSON 안 `Int(1000)` 와 `Long(1000)` 은 동일 직렬 표현 (`1000`). 본 testcase 는 pre-164
 * 영역 안 Int-encoded `.typen` 이 164 격상 (StrokePoint Long) 후에도 정상 decode 됨을
 * 검증한다.
 *
 * **검증 의도**:
 * - 본 코드는 164 격상 후 영역이므로 직접 Int-encoded `.typen` 을 생성할 수 없으나,
 * serialize/deserialize 가 모두 동일 wire format (`"x": 1000`) 위에서 동작함을 검증한다.
 * - 일반적인 Int 영역 좌표 (`x: 100, y: 200` 등 Int.MAX_VALUE 이내) 가 Long 격상 후에도
 * 동일 wire format 으로 정상 round-trip 됨 — 즉 wire format 회귀 0.
 * - 본질적 회귀 검증 path: kotlinx-serialization 의 deserialization 안 expected type
 * Long 안 Int literal 자동 widening 정합.
 */
 @Test
 fun `시나리오 9 - pre-164 Int 영역 좌표 typen 이 Long decode 시 정상 round-trip 된다`() {
 // Given: pre-164 영역 안 Int 영역 좌표 (`x: 100, y: 200` 영역 — Int.MAX_VALUE 이내).
 // 본 좌표는 pre-164 안 Int 직렬 표현 (`"x": 100`) 과 동일한 wire format 으로 인코딩되며,
 // kotlinx-serialization 안 Long target 안 자연 widening 으로 정상 decode 보장.
 val intRangeX1: Long = 100L
 val intRangeY1: Long = 200L
 val intRangeX2: Long = 1_000L
 val intRangeY2: Long = 2_000L

 val stroke = testStroke(
 id = ElementId("elem-stroke-s9"),
 bounds = RectEMU(left = Emu(100), top = Emu(200), right = Emu(1_000), bottom = Emu(2_000)),
 zOrder = 0,
 penType = PenType.PRESSURE_PEN,
 color = 0xFF112233.toInt(),
 baseWidth = 1.5f,
 points = listOf(
 StrokePoint(x = Emu(intRangeX1), y = Emu(intRangeY1), pressure = 0.3f, timestamp = 1_000L),
 StrokePoint(x = Emu(intRangeX2), y = Emu(intRangeY2), pressure = 0.7f, timestamp = 1_100L)
 )
 )
 val perm = PermanentPage(
 id = PageId("perm-s9-1"),
 pageSettings = PageSettings.DEFAULT,
 overlays = listOf(stroke),
 flow = TextFlow(
 paragraphs = listOf(paragraph("para-s9-1", "Int-range stroke page"))
 ),
 ephemeralPageIds = emptyList()
 )
 val original = Document(
 id = DocumentId("doc-s9"),
 pages = listOf(perm),
 metadata = null
 )

 // When: serialize → ZIP byte → deserialize
 val out = ByteArrayOutputStream()
 Typen27TestWriter.write(original, TestBodies.store, out)
 val zipBytes = out.toByteArray()

 // manifest.json formatVersion 검증 — writer 는 CURRENT 를 주입한다 (본 시나리오의 좌표
 // 격상은 자체 bump 를 유발하지 않았다 — D-164-7=B)
 val manifestJson = ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
 var found: String? = null
 var entry = zin.nextEntry
 while (entry != null) {
 if (entry.name == TypenFormat.MANIFEST_ENTRY_NAME) {
 found = zin.readBytes().toString(Charsets.UTF_8)
 break
 }
 zin.closeEntry()
 entry = zin.nextEntry
 }
 found
 }
 assertThat(manifestJson).isNotNull()
 // v2.7 wire format — 2.7 테스트 writer 는 "2.7" 을 출력
 assertThat(manifestJson!!).contains("\"formatVersion\":\"2.7\"")

 // document.json 안 StrokePoint x/y 가 Int 영역 number literal 로 인코딩됨 (kotlinx-serialization
 // 의 Long JSON 표현은 Int 와 동일 — backward compat 핵심 영역).
 // pre-164 안 Int 영역 직렬 표현 (`"x": 100`) 정합 검증.
 val documentJson = ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
 var found: String? = null
 var entry = zin.nextEntry
 while (entry != null) {
 if (entry.name == TypenFormat.DOCUMENT_ENTRY_NAME) {
 found = zin.readBytes().toString(Charsets.UTF_8)
 break
 }
 zin.closeEntry()
 entry = zin.nextEntry
 }
 found
 }
 assertThat(documentJson).isNotNull()
 // Long JSON 표현 안 Int 영역 number literal — pre-164 wire format 정합 (`"x":100`)
 assertThat(documentJson!!).contains("\"x\":100")
 assertThat(documentJson).contains("\"y\":200")

 // Then: Long decode 안 정상 round-trip 보장 (kotlinx-serialization Int↔Long JSON 호환)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(zipBytes))
 val restoredPage = restored.pages.first() as PermanentPage
 val restoredStroke = restoredPage.overlays.first() as StrokeElement
 assertThat(restoredStroke.absolutePoints).hasSize(2)
 assertThat(restoredStroke.absolutePoints[0].x).isEqualTo(Emu(intRangeX1))
 assertThat(restoredStroke.absolutePoints[0].y).isEqualTo(Emu(intRangeY1))
 assertThat(restoredStroke.absolutePoints[1].x).isEqualTo(Emu(intRangeX2))
 assertThat(restoredStroke.absolutePoints[1].y).isEqualTo(Emu(intRangeY2))
 }

 // ============================================================
 // private helpers
 // ============================================================

 /**
 * 단순 Paragraph 생성 — RunId 1 + 명시 text. invariant I-PA2 자연 만족.
 */
 private fun paragraph(paraId: String, text: String): Paragraph =
 Paragraph(
 id = ParagraphId(paraId),
 format = ParagraphFormat(),
 runs = listOf(
 Run(
 id = RunId("run-$paraId"),
 text = text,
 format = TextFormat()
 )
 )
 )
}
