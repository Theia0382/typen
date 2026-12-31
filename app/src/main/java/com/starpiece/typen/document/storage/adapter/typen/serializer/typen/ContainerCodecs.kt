package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.RecordEntryCodec
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.StrokeBodyCodec
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.StrokeLodCodec
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.TypenV3Entries
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.VarInt

/**
 * `.typen` 컨테이너의 부호 부품 한 벌 — 항목 체크섬 · 3.0 항목 이름 · 레코드 항목 · 획 원본 · 획 LOD 부호.
 *
 * 부품은 모두 상태가 없다. 직렬화기가 한 벌을 만들어 읽기 · 쓰기 · 컨테이너 세션 · 세션 본문 저장소에 생성자로 넘기고, 가져오기
 * 검사기는 DI 가 만든 한 벌을 받는다.
 */
internal class ContainerCodecs {

    private val varInt = VarInt()

    /** manifest 항목 체크섬 표기. */
    val checksum = TypenChecksum()

    /** 3.0 컨테이너의 페이지 · 이미지 LOD 항목 이름. */
    val entries = TypenV3Entries()

    /** 레코드 항목의 머리 · 레코드 열 부호. */
    val records = RecordEntryCodec(varInt)

    /** 획 원본 레코드의 payload 부호. */
    val strokeBodies = StrokeBodyCodec(varInt)

    /** 획 LOD 레코드의 payload 부호. */
    val strokeLods = StrokeLodCodec(varInt)
}
