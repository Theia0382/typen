package com.starpiece.docunote.domain.document.body

/**
 * 이미지 원본에서 [ImageLod] 를 만드는 포트 — 디코드 · 인코드에 플랫폼 코덱이 필요해 구현은 Presentation 에 둔다.
 *
 * 같은 원본이어도 기기 코덱에 따라 결과 바이트가 다를 수 있다 — 결정론은 입력(원본 · 긴 변 상한)에만 걸린다.
 */
fun interface ImageLodEncoder {

    /**
     * [body] 를 긴 변 [ImageLod.MAX_DIMENSION] 이하로 줄여 인코딩한다. 디코드할 수 없으면(손상 · 미지원 형식 ·
     * 메모리 부족) [ImageLod.Undecodable] 을 돌려준다 — 예외를 던지지 않는다. 디코드 · 인코드를 하므로 IO
     * 디스패처에서 부른다.
     */
    fun encode(body: MediaBody): ImageLod
}
