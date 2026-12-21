package com.starpiece.typen.presentation.compose.screens.library

import com.starpiece.typen.domain.document.format.TypenFileType

/**
 * SAF Import picker(`OpenableOpenDocument`)에 전달하는 MIME allowlist.
 *
 * 이 목록은 picker 노출 단계의 **안내**일 뿐 최종 판정이 아니다 — 실제 수용/거부 판정은
 * [com.starpiece.typen.domain.library.repository.LibraryRepository.importFromStream]
 * 구현부의 사후 검증(magic → manifest → 본문)이 담당한다.
 */
internal val TYPEN_IMPORT_MIME_TYPES: List<String> = listOf(
    TypenFileType.MIME_TYPE,
    TYPEN_GENERIC_MIME_TYPE,
    "application/zip",
)
