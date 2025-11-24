package com.starpiece.docunote.domain.model

import kotlin.math.abs

/**
 * 폰트 크기 프리셋 및 유틸리티 (DOCUNOTE-39)
 *
 * MS Word 스타일의 폰트 크기 프리셋을 제공합니다.
 * Float 타입의 포인트 값을 사용하여 세밀한 폰트 크기 조절이 가능합니다.
 *
 * 주요 기능:
 * - 15개 표준 프리셋 (8pt ~ 72pt)
 * - 포인트 ↔ Half-points 변환 (ISO/IEC 29500 .docx 표준)
 * - 유효성 검증 및 가장 가까운 프리셋 찾기
 *
 * Half-points 변환:
 * - .docx 표준에서 fontSize는 half-points (1/2 pt) 단위로 저장됩니다.
 * - 예: 12pt = 24 half-points, 14pt = 28 half-points
 *
 * 사용 예시:
 * ```kotlin
 * // 프리셋 선택
 * val fontSize = FontSizePresets.values[4]  // 12f
 *
 * // half-points 변환 (저장 시)
 * val halfPoints = FontSizePresets.toHalfPoints(12f)  // 24
 *
 * // 포인트 복원 (로딩 시)
 * val points = FontSizePresets.fromHalfPoints(24)  // 12f
 *
 * // 유효성 검증
 * val isValid = FontSizePresets.isValid(150f)  // false (MAX=96 초과)
 *
 * // 가장 가까운 프리셋 찾기
 * val nearest = FontSizePresets.findNearest(15f)  // 14f 또는 16f
 * ```
 *
 * @see com.starpiece.docunote.domain.document.model.TextFormat
 */
object FontSizePresets {
    /**
     * 표준 폰트 크기 프리셋 (MS Word 스타일)
     *
     * 15개 표준 크기를 포인트 단위로 제공합니다.
     * UI의 폰트 크기 선택 드롭다운에 표시됩니다.
     */
    val values: List<Float> = listOf(
        8f, 9f, 10f, 11f, 12f,   // 작은 크기
        14f, 16f, 18f, 20f,      // 중간 크기
        24f, 28f, 32f, 36f,      // 큰 크기
        48f, 72f                 // 제목/헤드라인
    )

    /**
     * 기본 폰트 크기 (12pt)
     *
     * 새 문서 또는 기본 서식의 폰트 크기입니다.
     */
    const val DEFAULT: Float = 12f

    /**
     * 최소 허용 폰트 크기 (1pt)
     *
     * 이 값 미만의 폰트 크기는 유효하지 않습니다.
     */
    const val MIN: Float = 1f

    /**
     * 최대 허용 폰트 크기 (96pt)
     *
     * 이 값 초과의 폰트 크기는 유효하지 않습니다.
     * MS Word의 일반적인 최대값과 동일합니다.
     */
    const val MAX: Float = 96f

    /**
     * 포인트를 half-points로 변환
     *
     * .docx 표준 (ISO/IEC 29500)에서 fontSize는 half-points 단위입니다.
     * 저장 시 호출됩니다.
     *
     * @param pt 포인트 값 (예: 12f)
     * @return half-points 값 (예: 24)
     */
    fun toHalfPoints(pt: Float): Int = (pt * 2).toInt()

    /**
     * half-points를 포인트로 변환
     *
     * .docx 파일 로딩 시 호출됩니다.
     *
     * @param halfPoints half-points 값 (예: 24)
     * @return 포인트 값 (예: 12f)
     */
    fun fromHalfPoints(halfPoints: Int): Float = halfPoints / 2f

    /**
     * 가장 가까운 프리셋 찾기
     *
     * 입력값에 가장 가까운 표준 프리셋을 반환합니다.
     * UI에서 사용자 지정 크기를 프리셋으로 반올림할 때 사용합니다.
     *
     * @param pt 포인트 값
     * @return 가장 가까운 프리셋 값
     */
    fun findNearest(pt: Float): Float = values.minByOrNull { abs(it - pt) } ?: DEFAULT

    /**
     * 폰트 크기 유효성 검증
     *
     * 폰트 크기가 허용 범위 (MIN ~ MAX) 내에 있는지 확인합니다.
     *
     * @param pt 포인트 값
     * @return 유효하면 true
     */
    fun isValid(pt: Float): Boolean = pt in MIN..MAX

    /**
     * 폰트 크기 값 클램핑
     *
     * 폰트 크기를 허용 범위 내로 제한합니다.
     *
     * @param pt 포인트 값
     * @return MIN과 MAX 사이로 제한된 값
     */
    fun clamp(pt: Float): Float = pt.coerceIn(MIN, MAX)
}
