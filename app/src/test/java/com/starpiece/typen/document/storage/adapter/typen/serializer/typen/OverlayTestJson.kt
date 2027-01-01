package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.TestImageLodEncoder
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter
import kotlinx.serialization.ContextualSerializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import com.starpiece.typen.document.BodyKeyInterner
import com.starpiece.typen.document.model.StrokeLodFactory

/*
 * overlay element 하나의 `document.json` 형상을 테스트에서 쓰고 읽는 도우미 — 생산 `document.json` 쓰기 · 읽기 Json
 * ([Typen27TestWriter.documentWriteJson] — 2.7 테스트 writer · [TypenDocumentSerializer.documentReadJson] — 2.x reader)에 결선된 overlay 직렬화기를
 * `PageElement` contextual 로 부른다.
 */

/** `PageElement` 의 contextual 직렬화기 — 생산 Json 에 결선된 overlay 직렬화기로 풀린다. */
internal val PageElementSerializer: KSerializer<PageElement> = ContextualSerializer(PageElement::class)

/** 생산 쓰기 Json — 획 · 이미지 원본은 [bodies] 에서 찾는다. */
internal fun testOverlayWriteJson(bodies: BodyLookup = TestBodies.store): Json =
    Typen27TestWriter.documentWriteJson(bodies)

/** 생산 읽기 Json — 읽은 원본은 [TestBodies.store] 에 고정한다. 이미지 LOD 는 [TestImageLodEncoder]. */
internal fun testOverlayReadJson(entries: Map<String, ByteArray> = emptyMap()): Json =
    TypenDocumentSerializer.documentReadJson(
        TypenDocumentSerializer.createDefaultJson(),
        entries,
        BodyKeyInterner.create(),
        TestBodies.store,
        TestImageLodEncoder,
        StrokeLodFactory.create(),
    )
