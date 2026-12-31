package com.starpiece.typen.core.storage.serializer

/** 열린 문서의 원본 저장소가 읽은 원본을 남길지. */
enum class OpenMode {

    /** 편집 세션 — 본문 저장소의 `load` 가 읽은 원본을 메모리에 상주로 남긴다(그 밖의 읽기는 남기지 않는다). */
    EDIT,

    /** Library 단발 연산(PDF · 썸네일 · 이름 변경 · Import 검증) — 읽은 원본을 돌려주기만 하고 남기지 않는다. */
    SINGLE_OPERATION,
}
