package com.starpiece.docunote.domain.handwriting.model

import com.starpiece.docunote.domain.document.model.ParagraphElement
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Paragraph 내 손글씨 요소
 *
 * ParagraphElement sealed interface를 구현합니다.
 * 하나의 DrawingElement는 여러 Stroke를 포함할 수 있습니다.
 *
 * MVP Phase 2:
 * - 기본 구조 (스트로크 리스트, 바운딩 박스)
 * - JSON 직렬화 지원
 * - Paragraph 통합
 *
 * Phase 3+:
 * - .docx DrawingML 변환
 * - 그룹화/언그룹화 (여러 DrawingElement 병합/분리)
 * - 변형 연산 (이동, 회전, 크기 조정)
 *
 * @property id 요소 고유 ID
 * @property _strokes 스트로크 리스트 (private mutable, public immutable)
 * @property bounds 바운딩 박스 (EMU 좌표계)
 */
@Serializable
data class DrawingElement(
    override val id: String = UUID.randomUUID().toString(),
    @kotlinx.serialization.SerialName("strokes")
    private val _strokes: MutableList<Stroke> = mutableListOf(),
    var bounds: RectEMU = RectEMU(0, 0, 0, 0)
) : ParagraphElement {

    /**
     * 스트로크 리스트 (읽기 전용)
     *
     * 외부에서 스트로크 리스트를 직접 수정할 수 없도록 불변 리스트로 노출합니다.
     */
    val strokes: List<Stroke> get() = _strokes.toList()

    /**
     * 스트로크 추가
     *
     * 새 스트로크를 DrawingElement에 추가하고, 바운딩 박스를 업데이트합니다.
     *
     * @param stroke 추가할 Stroke
     */
    fun addStroke(stroke: Stroke) {
        require(stroke.validate()) { "Invalid Stroke: must have at least 2 points" }
        _strokes.add(stroke)
        updateBounds()
    }

    /**
     * 스트로크 제거
     *
     * 지정된 스트로크를 제거하고, 바운딩 박스를 업데이트합니다.
     *
     * @param stroke 제거할 Stroke
     * @return true: 제거됨, false: 찾을 수 없음
     */
    fun removeStroke(stroke: Stroke): Boolean {
        val removed = _strokes.remove(stroke)
        if (removed) {
            updateBounds()
        }
        return removed
    }

    /**
     * 모든 스트로크 제거
     *
     * DrawingElement의 모든 스트로크를 제거합니다.
     */
    fun clearStrokes() {
        _strokes.clear()
        bounds = RectEMU(0, 0, 0, 0)
    }

    /**
     * 바운딩 박스 업데이트
     *
     * 모든 스트로크의 바운딩 박스를 포함하는 최소 사각형 영역을 계산합니다.
     * 스트로크 추가/제거 시 자동으로 호출됩니다.
     */
    private fun updateBounds() {
        if (_strokes.isEmpty()) {
            bounds = RectEMU(0, 0, 0, 0)
            return
        }

        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE

        for (stroke in _strokes) {
            val strokeBounds = stroke.getBounds()
            if (strokeBounds.x < minX) minX = strokeBounds.x
            if (strokeBounds.y < minY) minY = strokeBounds.y
            if (strokeBounds.x + strokeBounds.width > maxX) {
                maxX = strokeBounds.x + strokeBounds.width
            }
            if (strokeBounds.y + strokeBounds.height > maxY) {
                maxY = strokeBounds.y + strokeBounds.height
            }
        }

        bounds = RectEMU(minX, minY, maxX - minX, maxY - minY)
    }

    /**
     * 유효성 검증
     *
     * ParagraphElement 인터페이스 구현
     *
     * @return 유효하면 true
     */
    override fun validate(): Boolean {
        return _strokes.isNotEmpty() && _strokes.all { it.validate() }
    }

    /**
     * JSON 직렬화
     *
     * DrawingElement를 JSON 문자열로 변환합니다.
     *
     * @return JSON 문자열
     */
    fun toJson(): String {
        return Json.encodeToString(serializer(), this)
    }

    /**
     * 스트로크 개수
     *
     * @return DrawingElement에 포함된 스트로크 개수
     */
    fun getStrokeCount(): Int = _strokes.size

    /**
     * 포인트 총 개수
     *
     * 모든 스트로크의 포인트 개수 합계를 반환합니다.
     *
     * @return 총 포인트 개수
     */
    fun getTotalPointCount(): Int {
        return _strokes.sumOf { it.getPointCount() }
    }

    /**
     * 빈 DrawingElement 여부
     *
     * @return 스트로크가 없으면 true
     */
    fun isEmpty(): Boolean = _strokes.isEmpty()

    companion object {
        /**
         * JSON 역직렬화
         *
         * JSON 문자열로부터 DrawingElement를 생성합니다.
         *
         * @param json JSON 문자열
         * @return DrawingElement 객체
         */
        fun fromJson(json: String): DrawingElement {
            return Json.decodeFromString(serializer(), json)
        }
    }
}
