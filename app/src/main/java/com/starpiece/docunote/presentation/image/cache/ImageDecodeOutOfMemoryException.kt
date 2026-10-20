package com.starpiece.docunote.presentation.image.cache

/**
 * 이미지 디코드 · 축소 중 메모리가 모자랐다 — 원본이 손상된 것이 아니라 그 순간의 기기 상태다.
 *
 * 디코드 실패(손상 · 미지원 형식)는 `null` 로 대체 표시가 되지만, 메모리 부족은 이 예외로 따로 알린다. 다시 그리는 화면은
 * 대체 표시로 넘기고 다음 그리기에서 다시 시도하며, 원본으로만 그리는 매체(PDF · 썸네일)는 그 출력을 실패로 돌린다 —
 * 같은 문서의 출력물이 기기 메모리 상태에 따라 달라지지 않게 한다.
 *
 * @param label 디코드 대상 식별자(로그 · 메시지용).
 * @param cause 원인 [OutOfMemoryError].
 */
class ImageDecodeOutOfMemoryException(label: String, cause: OutOfMemoryError) :
    RuntimeException("Out of memory decoding image $label", cause)
