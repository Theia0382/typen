package com.starpiece.docunote.data.handwriting.serializer

import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.document.model.DrawingElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

/**
 * Stroke 직렬화 유틸리티
 *
 * Kotlinx Serialization을 사용한 Stroke 및 DrawingElement의
 * JSON 직렬화/역직렬화를 위한 유틸리티 클래스입니다.
 *
 * Phase 5: MVP 기본 기능
 * - Stroke ↔ JSON 변환
 * - DrawingElement ↔ JSON 변환
 * - Pretty print 지원
 *
 * Phase 6+:
 * - .docx DrawingML 변환
 * - 압축 직렬화 (대용량 스트로크 최적화)
 *
 * 사용 예시:
 * ```kotlin
 * val stroke = Stroke(...)
 * val json = StrokeSerializerUtil.serializeStroke(stroke)
 * val restored = StrokeSerializerUtil.deserializeStroke(json)
 *
 * val drawing = DrawingElement(...)
 * val json = StrokeSerializerUtil.serializeDrawingElement(drawing)
 * val restored = StrokeSerializerUtil.deserializeDrawingElement(json)
 * ```
 */
object StrokeSerializerUtil {

    /**
     * JSON 설정 (Pretty Print 지원)
     */
    private val jsonPretty = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    /**
     * JSON 설정 (Compact)
     */
    private val jsonCompact = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
    }

    /**
     * Stroke를 JSON으로 직렬화
     *
     * @param stroke 직렬화할 Stroke
     * @param prettyPrint true: Pretty print, false: Compact (기본값: false)
     * @return JSON 문자열
     */
    fun serializeStroke(stroke: Stroke, prettyPrint: Boolean = false): String {
        val json = if (prettyPrint) jsonPretty else jsonCompact
        return json.encodeToString(stroke)
    }

    /**
     * JSON에서 Stroke 역직렬화
     *
     * @param json JSON 문자열
     * @return Stroke 객체
     * @throws kotlinx.serialization.SerializationException JSON 파싱 실패 시
     */
    fun deserializeStroke(json: String): Stroke {
        return jsonCompact.decodeFromString(json)
    }

    /**
     * DrawingElement를 JSON으로 직렬화
     *
     * @param drawingElement 직렬화할 DrawingElement
     * @param prettyPrint true: Pretty print, false: Compact (기본값: false)
     * @return JSON 문자열
     */
    fun serializeDrawingElement(drawingElement: DrawingElement, prettyPrint: Boolean = false): String {
        val json = if (prettyPrint) jsonPretty else jsonCompact
        return json.encodeToString(drawingElement)
    }

    /**
     * JSON에서 DrawingElement 역직렬화
     *
     * @param json JSON 문자열
     * @return DrawingElement 객체
     * @throws kotlinx.serialization.SerializationException JSON 파싱 실패 시
     */
    fun deserializeDrawingElement(json: String): DrawingElement {
        return jsonCompact.decodeFromString(json)
    }

    /**
     * Stroke 리스트를 JSON으로 직렬화
     *
     * 여러 Stroke를 한 번에 저장할 때 사용합니다.
     *
     * @param strokes Stroke 리스트
     * @param prettyPrint true: Pretty print, false: Compact (기본값: false)
     * @return JSON 문자열
     */
    fun serializeStrokes(strokes: List<Stroke>, prettyPrint: Boolean = false): String {
        val json = if (prettyPrint) jsonPretty else jsonCompact
        return json.encodeToString(strokes)
    }

    /**
     * JSON에서 Stroke 리스트 역직렬화
     *
     * @param json JSON 문자열
     * @return Stroke 리스트
     * @throws kotlinx.serialization.SerializationException JSON 파싱 실패 시
     */
    fun deserializeStrokes(json: String): List<Stroke> {
        return jsonCompact.decodeFromString(json)
    }

    /**
     * Stroke 직렬화 테스트
     *
     * 직렬화 → 역직렬화 후 데이터 일치 여부를 확인합니다.
     * 테스트 및 디버깅 용도입니다.
     *
     * @param stroke 테스트할 Stroke
     * @return true: 직렬화/역직렬화 성공, false: 실패
     */
    fun testStrokeSerialization(stroke: Stroke): Boolean {
        return try {
            val json = serializeStroke(stroke)
            val restored = deserializeStroke(json)

            // 기본 속성 비교
            stroke.id == restored.id &&
            stroke.penType == restored.penType &&
            stroke.color == restored.color &&
            stroke.baseWidth == restored.baseWidth &&
            stroke.points.size == restored.points.size &&
            stroke.points.zip(restored.points).all { (original, restoredPoint) ->
                original.x == restoredPoint.x &&
                original.y == restoredPoint.y &&
                original.pressure == restoredPoint.pressure
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * DrawingElement 직렬화 테스트
     *
     * @param drawingElement 테스트할 DrawingElement
     * @return true: 직렬화/역직렬화 성공, false: 실패
     */
    fun testDrawingElementSerialization(drawingElement: DrawingElement): Boolean {
        return try {
            val json = serializeDrawingElement(drawingElement)
            val restored = deserializeDrawingElement(json)

            // 기본 속성 비교
            drawingElement.id == restored.id &&
            drawingElement.strokes.size == restored.strokes.size &&
            drawingElement.bounds == restored.bounds
        } catch (e: Exception) {
            false
        }
    }
}
