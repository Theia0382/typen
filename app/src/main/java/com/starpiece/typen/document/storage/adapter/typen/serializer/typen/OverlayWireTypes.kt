package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

/**
 * `document.json` 의 overlay element 갈래 이름 — 갈래 키(문서 Json 의 `classDiscriminator`)의 값. 2.x 와 3.x 판 구조 항목이 같은
 * 이름을 쓴다(형식 Spec §6.6).
 */
internal object OverlayWireTypes {
    const val SHAPE = "shape"
    const val STROKE = "stroke"
    const val IMAGE = "image"
}
