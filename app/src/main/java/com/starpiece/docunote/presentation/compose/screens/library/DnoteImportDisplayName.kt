package com.starpiece.docunote.presentation.compose.screens.library

import android.content.ContentResolver
import android.net.Uri
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.presentation.util.queryDisplayName

/**
 * 가져올 `.dnote` 문서의 표시명 — 문서 선택기 표시 이름에서 끝의 `.dnote` 를 뗀 값.
 *
 * 표시 이름을 얻지 못했거나([queryDisplayName] 이 `null`) `.dnote` 를 떼고 나니 비었으면 `null` 이다.
 * `null` 이면 [com.starpiece.docunote.domain.library.repository.LibraryRepository.importFromStream]
 * 이 자기 표시명 폴백(문서 안의 표시명, 그것도 비면 기본 표시명)을 쓴다. 접미 비교는 대소문자를 가린다
 * (`보고서.DNOTE` 는 그대로 남는다).
 *
 * 소비처는 Library 화면의 Import 결선과 외부 열기(ACTION_VIEW) 결선 두 곳이다.
 *
 * @param resolver `context.contentResolver`
 * @param uri 문서 선택기 결과 · 외부 열기 intent 의 문서 Uri
 * @return `.dnote` 를 뗀 표시명, 없으면 `null`
 */
internal fun dnoteImportDisplayName(resolver: ContentResolver, uri: Uri): String? =
    queryDisplayName(resolver, uri)
        ?.removeSuffix(DnoteFormat.EXTENSION_WITH_DOT)
        ?.takeIf { it.isNotBlank() }
