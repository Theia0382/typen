package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable

/**
 * 폰트 패밀리 (MVP Phase 1)
 *
 * 텍스트의 폰트 종류를 정의합니다.
 * MVP에서는 3가지 기본 폰트만 지원하며, Android 시스템 폰트를 사용합니다.
 *
 * Phase 2+ 추가:
 * - 커스텀 폰트 지원 (.ttf, .otf 파일)
 * - 시스템 폰트 목록 자동 감지
 * - 폰트 Fallback 처리
 *
 * @see TextFormat
 */
@Serializable
enum class FontFamily {
    /**
     * Sans Serif (고딕체)
     *
     * - 본문용 폰트
     * - 화면 가독성 우수
     * - Android 기본 폰트: "sans-serif"
     * - MVP 기본값
     *
     * 예: Arial, Helvetica, Noto Sans KR
     */
    SANS_SERIF,

    /**
     * Serif (명조체)
     *
     * - 공식 문서, 전통적 스타일
     * - 인쇄물 가독성 우수
     * - Android 기본 폰트: "serif"
     *
     * 예: Times New Roman, Georgia, Noto Serif KR
     */
    SERIF,

    /**
     * Monospace (고정폭)
     *
     * - 코드, 데이터 표시용
     * - 모든 문자가 동일한 너비
     * - Android 기본 폰트: "monospace"
     *
     * 예: Courier New, Consolas, Roboto Mono
     */
    MONOSPACE;

    /**
     * Android Typeface 패밀리 이름 반환
     *
     * Typeface.create(familyName, style) 호출 시 사용됩니다.
     *
     * @return Android 시스템 폰트 패밀리 이름
     */
    fun toAndroidFontFamily(): String {
        return when (this) {
            SANS_SERIF -> "sans-serif"
            SERIF -> "serif"
            MONOSPACE -> "monospace"
        }
    }

    /**
     * UI 표시용 한글 이름 반환
     *
     * @return 사용자에게 표시할 폰트 이름
     */
    fun toDisplayName(): String {
        return when (this) {
            SANS_SERIF -> "고딕"
            SERIF -> "명조"
            MONOSPACE -> "고정폭"
        }
    }

    companion object {
        /**
         * Android 폰트 패밀리 이름으로부터 FontFamily 생성
         *
         * 역직렬화 시 호환성을 위해 사용됩니다.
         *
         * @param familyName Android 폰트 패밀리 이름
         * @return 대응하는 FontFamily (없으면 SANS_SERIF)
         */
        fun fromAndroidFontFamily(familyName: String): FontFamily {
            return when (familyName.lowercase()) {
                "sans-serif", "sans serif", "arial", "helvetica" -> SANS_SERIF
                "serif", "times", "times new roman", "georgia" -> SERIF
                "monospace", "mono", "courier", "courier new", "consolas" -> MONOSPACE
                else -> SANS_SERIF // 기본값
            }
        }
    }
}
