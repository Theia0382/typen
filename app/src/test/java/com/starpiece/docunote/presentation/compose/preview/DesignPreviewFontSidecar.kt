package com.starpiece.docunote.presentation.compose.preview

import java.security.MessageDigest

/**
 * design-preview 폰트 사이드카(`docs/design-preview/fonts` 아래 텍스트 파일)가 공유하는 시설.
 *
 * 사이드카는 서브셋 재생성 절차의 산출물이며, 커밋 woff2 실 바이트와의 결속을 SHA-256 으로
 * 유지한다. 그 해시 산출을 게이트마다 따로 구현하면 같은 결속 규약이 이원화되므로 여기 한
 * 곳에서만 보유한다.
 */
internal object DesignPreviewFontSidecar {

    /** [bytes] 의 SHA-256 을 소문자 16진 문자열로 반환한다 — 사이드카 `sha256=` 필드 형식. */
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
