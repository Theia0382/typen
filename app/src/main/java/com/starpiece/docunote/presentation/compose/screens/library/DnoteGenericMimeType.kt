package com.starpiece.docunote.presentation.compose.screens.library

/**
 * 시스템이 `.dnote` 파일에 매기는 일반 바이너리 MIME.
 *
 * `.dnote` 확장자는 시스템 MIME 표에 없어서, 문서 제공자는 `.dnote` 파일을 이 MIME 으로 보고하고 문서를 만들
 * 때도 이 MIME 을 요청받아야 `.dnote` 를 확장자로 인정한다. 그래서 두 곳이 이 값을 쓴다.
 *
 * - **내보내기 선택기의 요청 MIME** — 문서 제공자는 같은 이름의 파일이 있으면 이름부와 확장자 사이에
 *   `" (n)"` 을 붙여 고유 이름을 만드는데, 제안 이름의 확장자가 요청 MIME 과 맞을 때만 그 확장자를
 *   확장자로 본다. 형식 MIME(`DnoteFileType.MIME_TYPE`)은 시스템에 등록돼 있지 않아 `.dnote` 가 이름의 일부로
 *   취급되고 번호가 확장자 뒤에 붙는다(`새 문서.dnote (1)`). 이 MIME 을 요청하면 `새 문서 (1).dnote` 가
 *   되고, 저장 화면에서 기존 `.dnote` 파일(이 MIME 으로 보고됨)을 골라 덮어쓸 수도 있다(ADR-0213)
 * - **Import 선택기 허용 목록의 한 항목**([DNOTE_IMPORT_MIME_TYPES]) — 제공자가 이 MIME 으로 보고하는
 *   `.dnote` 파일을 고를 수 있게 한다
 *
 * 파일 안의 형식 식별자(ZIP `mimetype` 엔트리)와 외부 열기의 MIME 필터는 형식 MIME 을 그대로 쓴다 — 이 상수와
 * 섞지 않는다.
 */
internal const val DNOTE_GENERIC_MIME_TYPE: String = "application/octet-stream"
