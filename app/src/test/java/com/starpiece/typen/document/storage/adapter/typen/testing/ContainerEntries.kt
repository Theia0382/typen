package com.starpiece.typen.document.storage.adapter.typen.testing

import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenChecksum
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.TypenV3Entries

/*
 * 컨테이너 파일을 직접 고쳐 시험 입력을 만드는 테스트가 쓰는 항목 이름과 체크섬.
 */

/** 페이지 [pageId] 의 획 원본 항목 이름. */
fun strokesEntryName(pageId: PageId): String = TypenV3Entries().pageStrokes(pageId)

/** manifest 에 적는 [bytes] 의 체크섬. */
fun entryChecksum(bytes: ByteArray): String = TypenChecksum().of(bytes)
