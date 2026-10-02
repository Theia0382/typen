package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable

/**
 * 폰트 패밀리.
 *
 * 텍스트의 폰트 종류를 정의합니다. 세 패밀리 모두 앱에 내장한 Noto 폰트로 그리며,
 * 패밀리를 Typeface 로 바꾸는 일은 presentation 계층의 FontResolver 가 맡습니다
 * (내장 폰트에 없는 글자만 시스템 폰트로 대체).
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
     * - 앱 내장 글꼴: Noto Sans KR
     * - MVP 기본값
     */
    SANS_SERIF,

    /**
     * Serif (명조체)
     *
     * - 공식 문서, 전통적 스타일
     * - 인쇄물 가독성 우수
     * - 앱 내장 글꼴: Noto Serif KR
     */
    SERIF,

    /**
     * Monospace (고정폭)
     *
     * - 코드, 데이터 표시용
     * - 모든 문자가 동일한 너비
     * - 앱 내장 글꼴: Noto Sans Mono (한글은 Noto Sans KR 로 대체)
     */
    MONOSPACE;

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
