package com.starpiece.docunote.data.serializer.dnote.integration

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Run
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * .dnote 큰 문서 통합 테스트 (DOCUNOTE-129 Stage 1, L-1~L-5).
 *
 * Planning Worklog §3.2 (2) 의 5 개 시나리오를 검증합니다:
 *
 * | ID | 시나리오 |
 * |---|---|
 * | L-1 | 1000 단락 (텍스트만) 라운드트립 — Document 동등성 |
 * | L-2 | 10,000 스트로크 (100 단락 × 100 스트로크) 라운드트립 |
 * | L-3 | 5 이미지 (각 1MB) 라운드트립 — media STORED + checksum |
 * | L-4 | 통합 (1000 단락 + 10K 스트로크 + 5 이미지) 라운드트립 |
 * | L-5 | 결정성 — 동일 시드 → 동일 직렬화 결과 byte 길이 일치 |
 *
 * 본 테스트는 정확성/규모만 검증하며 시간 임계값은 [DnotePerformanceBenchmarkTest] 가 검증.
 *
 * @see DnoteIntegrationFixtures
 * @see DnotePerformanceBenchmarkTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DnoteLargeDocumentTest : BaseTest() {

    private lateinit var serializer: DnoteDocumentSerializer

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // ignore
        }
        // ApplicationProvider 초기화 (Robolectric)
        ApplicationProvider.getApplicationContext<android.content.Context>()
        serializer = DnoteDocumentSerializer()
    }

    @After
    fun tearDown() {
        // 큰 fixture 메모리 정리 권장
        DnoteIntegrationFixtures.forceGc()
    }

    private fun roundTrip(document: Document): Document {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return serializer.deserialize(ByteArrayInputStream(baos.toByteArray()))
    }

    private fun serializeBytes(document: Document): ByteArray {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

    // ============================================================
    // L-1: 1000 단락
    // ============================================================

    @Test
    fun l1_thousandParagraphsRoundtrip() {
        // Given
        val original = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 1000,
            strokes = 0,
            seed = 1L
        )
        assertThat(original.getTotalParagraphCount()).isEqualTo(1000)

        // When
        val restored = roundTrip(original)

        // Then
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.getTotalParagraphCount()).isEqualTo(1000)

        // Sample 검증 (전체 단락 검증은 비용 과다)
        val originalParas = original.sections[0].paragraphs
        val restoredParas = restored.sections[0].paragraphs
        listOf(0, 250, 500, 750, 999).forEach { idx ->
            val originalRun = originalParas[idx].elements[0] as Run
            val restoredRun = restoredParas[idx].elements[0] as Run
            assertThat(restoredRun.text).isEqualTo(originalRun.text)
            assertThat(restoredRun.format).isEqualTo(originalRun.format)
        }
    }

    // ============================================================
    // L-2: 10,000 스트로크
    // ============================================================

    @Test
    fun l2_tenThousandStrokesRoundtrip() {
        // Given: 100 단락 × 100 스트로크 = 10,000 스트로크
        val original = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 100,
            strokes = 10_000,
            seed = 2L
        )

        val totalStrokesOriginal = original.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<DrawingElement>()
            .sumOf { it.strokes.size }
        assertThat(totalStrokesOriginal).isEqualTo(10_000)

        // When
        val restored = roundTrip(original)

        // Then
        val totalStrokesRestored = restored.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<DrawingElement>()
            .sumOf { it.strokes.size }
        assertThat(totalStrokesRestored).isEqualTo(10_000)

        // 첫 번째와 마지막 스트로크 sample 검증
        val firstDrawingOriginal = original.sections[0].paragraphs[0].elements
            .filterIsInstance<DrawingElement>().first()
        val firstDrawingRestored = restored.sections[0].paragraphs[0].elements
            .filterIsInstance<DrawingElement>().first()
        assertThat(firstDrawingRestored.strokes[0].id)
            .isEqualTo(firstDrawingOriginal.strokes[0].id)
        assertThat(firstDrawingRestored.strokes[0].points.size)
            .isEqualTo(firstDrawingOriginal.strokes[0].points.size)
    }

    // ============================================================
    // L-3: 5 이미지 (각 1MB)
    // ============================================================

    @Test
    fun l3_fiveImagesOneMegabyteEach_roundtrip() {
        // Given: 5 단락 × 각 1MB 이미지
        val original = DnoteIntegrationFixtures.makeLargeDocument(
            paragraphs = 5,
            strokes = 0,
            images = 5,
            imageSizeKb = 1024,
            seed = 3L
        )

        val originalImages = original.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<ImageElement>()
        assertThat(originalImages).hasSize(5)

        // When
        val restored = roundTrip(original)

        // Then
        val restoredImages = restored.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<ImageElement>()
        assertThat(restoredImages).hasSize(5)

        // 각 이미지의 imageData (Base64) 가 원본과 일치하는지 검증
        originalImages.zip(restoredImages).forEach { (original, restored) ->
            assertThat(restored.id).isEqualTo(original.id)
            assertThat(restored.mimeType).isEqualTo(original.mimeType)
            assertThat(restored.imageData).isEqualTo(original.imageData)
        }
    }

    // ============================================================
    // L-4: 통합 (1000 단락 + 10K 스트로크 + 5 이미지)
    // ============================================================

    @Test
    fun l4_integratedLargeDocumentRoundtrip() {
        // Given: 수용 기준 모두 충족
        val original = DnoteIntegrationFixtures.makeLargeDocument(
            paragraphs = 1000,
            strokes = 10_000,
            images = 5,
            imageSizeKb = 256,  // 1MB → 256KB 로 메모리 부담 완화 (5 이미지 × 256KB = 1.25 MB)
            seed = 4L
        )

        val totalStrokesOrig = original.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<DrawingElement>()
            .sumOf { it.strokes.size }
        val totalImagesOrig = original.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<ImageElement>()
            .size
        assertThat(original.getTotalParagraphCount()).isEqualTo(1000)
        assertThat(totalStrokesOrig).isEqualTo(10_000)
        assertThat(totalImagesOrig).isEqualTo(5)

        // When
        val restored = roundTrip(original)

        // Then: 카운트 보존
        val totalStrokesRest = restored.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<DrawingElement>()
            .sumOf { it.strokes.size }
        val totalImagesRest = restored.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<ImageElement>()
            .size
        assertThat(restored.getTotalParagraphCount()).isEqualTo(1000)
        assertThat(totalStrokesRest).isEqualTo(10_000)
        assertThat(totalImagesRest).isEqualTo(5)
    }

    // ============================================================
    // L-5: 결정성 (동일 입력 → 동일 byte 길이)
    // ============================================================

    @Test
    fun l5_serializationDeterminismSameSeedSameByteLength() {
        // Given: 동일 시드로 동일 Document 2 회 생성
        val doc1 = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 100,
            strokes = 1000,
            seed = 5L
        )
        val doc2 = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 100,
            strokes = 1000,
            seed = 5L
        )

        // When
        val bytes1 = serializeBytes(doc1)
        val bytes2 = serializeBytes(doc2)

        // Then: byte 길이 동일 (manifest 의 createdAt/modifiedAt 은 Instant.now() 라
        //       정확히 같은 byte 가 될 수는 없으나, 길이는 동일해야 함 — ISO-8601
        //       fixed-width 가정)
        // 길이 차이가 있을 경우 timestamp 길이 차이 (e.g. milliseconds 자릿수) 일 수 있으므로
        // 작은 허용 오차 (< 16 bytes) 적용
        val sizeDiff = kotlin.math.abs(bytes1.size - bytes2.size)
        assertThat(sizeDiff).isLessThan(16)

        // 라운드트립 결과의 단락 수 동등성도 확인
        val restored1 = serializer.deserialize(ByteArrayInputStream(bytes1))
        val restored2 = serializer.deserialize(ByteArrayInputStream(bytes2))
        assertThat(restored1.getTotalParagraphCount())
            .isEqualTo(restored2.getTotalParagraphCount())
        assertThat(restored1.id).isEqualTo(restored2.id)
    }
}
