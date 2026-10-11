package com.starpiece.docunote.presentation.compose.screens.library

import com.starpiece.docunote.domain.document.format.DnoteFileType

/**
 * 가져올 `.dnote` 문서의 표시명 — 문서 선택기 표시 이름에서 끝의 `.dnote` 를 뗀 값.
 *
 * 표시 이름이 없거나(`null`) `.dnote` 를 떼고 나니 비었으면 `null` 이다. `null` 이면
 * [com.starpiece.docunote.domain.library.repository.LibraryRepository.importFromStream]
 * 이 자기 표시명 폴백(문서 안의 표시명, 그것도 비면 기본 표시명)을 쓴다. 접미 비교는 대소문자를 가린다
 * (`보고서.DNOTE` 는 그대로 남는다).
 *
 * 소비처는 SAF 결선 컴포넌트([com.starpiece.docunote.presentation.saf.SafDocumentTransfers])의 가져오기 — Library
 * 가져오기와 외부 열기가 함께 쓴다.
 *
 * @param displayName 문서 선택기 · 외부 열기 문서의 표시 이름(확장자 포함), 조회하지 못했으면 `null`
 * @return `.dnote` 를 뗀 표시명, 없으면 `null`
 */
internal fun dnoteImportDisplayName(displayName: String?): String? =
    displayName
        ?.removeSuffix(DnoteFileType.EXTENSION_WITH_DOT)
        ?.takeIf { it.isNotBlank() }
