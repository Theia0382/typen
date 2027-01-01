package com.starpiece.typen.presentation.compose.screens.library

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
import org.junit.Test

/**
 * `.typen` 일반 바이너리 MIME([TYPEN_GENERIC_MIME_TYPE]) 값 가드.
 *
 * 내보내기 선택기의 요청 MIME 이 형식 MIME 과 다른 일반 바이너리 MIME 이어야 문서 제공자가 이름 충돌 번호를
 * 확장자 앞에 붙인다(`새 문서 (1).typen`). 값을 독립 리터럴로 고정하고, 형식 MIME 으로 되돌아가지 않았음을
 * 함께 단언한다.
 *
 * | ID | 단언 |
 * |---|---|
 * | T-M1 | 값이 `application/octet-stream` 이고 형식 MIME 과 다르다 |
 */
class TypenGenericMimeTypeTest {

    @Test
    fun TM1_genericMimeIsOctetStreamAndDiffersFromFormatMime() {
        assertThat(TYPEN_GENERIC_MIME_TYPE).isEqualTo("application/octet-stream")
        assertThat(TYPEN_GENERIC_MIME_TYPE).isNotEqualTo(TypenFormat.MIME_TYPE)
    }
}
