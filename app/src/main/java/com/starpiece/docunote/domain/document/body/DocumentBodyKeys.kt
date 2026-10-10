package com.starpiece.docunote.domain.document.body

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement

/**
 * 이 문서 값이 쥔 원본 키 전부 — 모든 페이지 overlay 의 획 · 이미지 원본 키.
 *
 * 키는 `equals` 를 재정의하지 않으므로 이 집합은 인스턴스 정체성 집합이다. 같은 이미지를 여러 번 배치한 element 들은
 * 키 하나를 공유해 한 번만 들어간다.
 */
fun Document.bodyKeys(): Set<BodyKey> {
    val keys = HashSet<BodyKey>()
    for (page in pages) {
        for (element in page.overlays) {
            when (element) {
                is StrokeElement -> keys += element.body
                is ImageElement -> keys += element.body
                // 원본을 문서 값 밖에 두지 않는 종류.
                is ShapeElement -> Unit
            }
        }
    }
    return keys
}
