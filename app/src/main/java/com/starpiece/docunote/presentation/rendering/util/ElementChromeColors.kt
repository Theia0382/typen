package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Color

/**
 * element 선택 chrome 의 색 SSoT — 테마 역할이 아닌 고정색이다. 용지는 테마와 무관하게 흰색이라, 고정색이면 어두운 테마에서도
 * 흰 용지 위 대비가 같다.
 */
object ElementChromeColors {

    /**
     * 선택 테두리 · 핸들 테두리([HandleRenderer]) · 올가미 선과 묶음 경계 점선, 그리고 밝은 테마의 경계 막힘 하이라이트가 함께 쓰는 파랑(#0000FF).
     */
    const val CHROME_ARGB: Int = Color.BLUE
}
