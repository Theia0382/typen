package com.starpiece.typen.core.document.format

/**
 * `.typen` 파일을 앱 밖에서 식별하는 값 — 확장자와 MIME 타입.
 *
 * 문서 선택기 · 외부 열기 · 내보내기 제안 파일명처럼 앱 바깥과 파일을 주고받는 자리가 쓴다. 파일 안의 구조(ZIP 항목 이름 ·
 * 형식 버전 · 체크섬)는 직렬화 계층의 형식 정의가 소유하며, 그 정의의 확장자 · MIME 상수는 이 값을 가리킨다(값의 정의는
 * 이곳 한 곳). 예외로 이미지 원본(media) 항목의 이름 규칙과 담는 이미지 형식 집합은 원본 키를 발급하는 domain 이 정하므로
 * 원본 키([com.starpiece.typen.core.document.body.BodyKey.MEDIA_DIRECTORY_PREFIX] · [com.starpiece.typen.core.document.body.BodyKey.newMedia])와 이 패키지의 [MediaFormat] 이 소유한다.
 *
 * 상수만 담는 `data object` 다 — 다른 모듈(Library · 문서 선택기)이 쓰는 문서 루트의 값이다.
 */
data object TypenFileType {

    /** 확장자 (dot 제외): "typen" */
    const val EXTENSION: String = "typen"

    /** 확장자 (dot 포함): ".typen" */
    const val EXTENSION_WITH_DOT: String = ".typen"

    /** MIME 타입 — RFC 6838 vendor tree(`vnd.typen`), ZIP 컨테이너라 `+zip` 접미. */
    const val MIME_TYPE: String = "application/vnd.typen.document+zip"
}
