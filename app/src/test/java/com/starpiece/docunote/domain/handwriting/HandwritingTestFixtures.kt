package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType

/**
 * 손글씨 모듈 통합 테스트 픽스처
 *
 * 테스트에서 공통으로 사용하는 데이터와 설정을 제공합니다.
 */
object HandwritingTestFixtures {

    /**
     * 기본 DPI (Android 기본값)
     */
    const val DEFAULT_DPI = 160f

    /**
     * 기본 화면 밀도 (2.5x = 400 DPI)
     */
    const val DEFAULT_SCREEN_DENSITY = 2.5f

    /**
     * 기본 펜 설정 (일반 펜, 검정색, 2.0pt)
     */
    val DEFAULT_PEN_CONFIG = PenConfig(
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        minWidth = 1.0f,
        maxWidth = 3.0f,
        alpha = 255
    )

    /**
     * 압력 펜 설정 (검정색, 2.0pt, 가변 굵기)
     */
    val PRESSURE_PEN_CONFIG = PenConfig(
        penType = PenType.PRESSURE_PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        minWidth = 1.0f,
        maxWidth = 3.0f,
        alpha = 255
    )

    /**
     * 형광펜 설정 (노란색, 10.0pt, 반투명)
     */
    val HIGHLIGHTER_CONFIG = PenConfig(
        penType = PenType.HIGHLIGHTER,
        color = 0xFFFFFF00.toInt(),
        baseWidth = 10.0f,
        minWidth = 10.0f,
        maxWidth = 10.0f,
        alpha = 128
    )

    /**
     * 테스트용 빈 Document 생성
     *
     * Section 1개, Paragraph 1개를 포함한 빈 Document를 생성합니다.
     *
     * @return Document 객체
     */
    fun createEmptyDocument(): Document {
        val document = Document.createEmpty()

        // Section이 없으면 추가
        if (document.sections.isEmpty()) {
            val section = Section()
            document.addSection(section)
        }

        // Paragraph가 없으면 추가
        val section = document.sections[0]
        if (section.paragraphs.isEmpty()) {
            val paragraph = Paragraph()
            section.addParagraph(paragraph)
        }

        return document
    }

    /**
     * 테스트용 Document 생성 (여러 Paragraph 포함)
     *
     * @param paragraphCount Paragraph 개수
     * @return Document 객체
     */
    fun createDocumentWithParagraphs(paragraphCount: Int): Document {
        val document = Document.createEmpty()
        val section = Section()

        repeat(paragraphCount) {
            section.addParagraph(Paragraph())
        }

        document.addSection(section)
        return document
    }

    /**
     * 테스트용 스트로크 시퀀스 생성
     *
     * @param count 스트로크 개수
     * @param pointsPerStroke 각 스트로크당 포인트 개수
     * @return List<Stroke>
     */
    fun createStrokeSequence(
        count: Int,
        pointsPerStroke: Int = 5
    ): List<com.starpiece.docunote.domain.handwriting.model.Stroke> {
        return HandwritingTestUtils.createStrokeSequence(count, pointsPerStroke)
    }

    /**
     * 테스트용 DrawingElement 생성
     *
     * @param strokeCount DrawingElement에 포함할 스트로크 개수
     * @return DrawingElement 객체
     */
    fun createDrawingElement(
        strokeCount: Int = 1
    ): com.starpiece.docunote.domain.document.model.DrawingElement {
        val strokes = createStrokeSequence(strokeCount)
        return com.starpiece.docunote.domain.document.model.DrawingElement(
            id = "test-drawing-${System.currentTimeMillis()}",
            _strokes = strokes.toMutableList()
        )
    }

    /**
     * 샘플 좌표 시퀀스 (화면 좌표, 픽셀 단위)
     *
     * 간단한 대각선 선을 그리는 좌표 시퀀스입니다.
     */
    val SAMPLE_SCREEN_COORDINATES = listOf(
        Triple(100f, 100f, 0.8f),
        Triple(150f, 150f, 0.9f),
        Triple(200f, 200f, 0.85f),
        Triple(250f, 250f, 0.9f),
        Triple(300f, 300f, 0.8f)
    )

    /**
     * 복잡한 스트로크 시퀀스 (지그재그 패턴)
     */
    val ZIGZAG_SCREEN_COORDINATES = listOf(
        Triple(100f, 100f, 0.8f),
        Triple(200f, 150f, 0.9f),
        Triple(100f, 200f, 0.85f),
        Triple(200f, 250f, 0.9f),
        Triple(100f, 300f, 0.8f)
    )

    /**
     * 압력 변화가 큰 스트로크 시퀀스
     */
    val PRESSURE_VARYING_COORDINATES = listOf(
        Triple(100f, 100f, 0.2f),  // 약한 필압
        Triple(150f, 150f, 0.5f),
        Triple(200f, 200f, 0.9f),  // 강한 필압
        Triple(250f, 250f, 0.5f),
        Triple(300f, 300f, 0.2f)   // 약한 필압
    )
}
