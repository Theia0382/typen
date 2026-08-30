package com.starpiece.docunote.presentation.compose.screens.library

import com.starpiece.docunote.data.serializer.dnote.DnoteFormat

/**
 * SAF Import picker(`ActivityResultContracts.OpenDocument`)에 전달하는 MIME 필터 allowlist.
 *
 * 이 목록은 picker 노출 단계의 **안내**일 뿐 최종 판정이 아니다 — 실제 수용/거부 판정은
 * [com.starpiece.docunote.domain.library.repository.LibraryRepository.importFromStream]
 * 구현부의 사후 검증(magic → manifest → 본문)이 담당한다.
 */
internal val DNOTE_IMPORT_MIME_TYPES: List<String> = listOf(
    DnoteFormat.MIME_TYPE,
    "application/octet-stream",
    "application/zip",
)
