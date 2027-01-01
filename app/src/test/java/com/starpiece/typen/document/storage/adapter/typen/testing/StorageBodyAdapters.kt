package com.starpiece.typen.document.storage.adapter.typen.testing

import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.adoptForTest
import com.starpiece.typen.document.model.domain.testing.loadAllForTest
import com.starpiece.typen.document.model.domain.testing.testFileOf
import com.starpiece.typen.document.storage.adapter.typen.serializer.DocumentSerializer
import com.starpiece.typen.document.OpenMode
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import java.io.InputStream
import java.io.OutputStream

/*
 * `.typen` 직렬화기의 테스트 어댑터 — 원본 본문 저장소를 받는 생산 API 를 테스트 공용 저장소([TestBodies.store])로 부르는 확장.
 *
 * 생산 API 는 문서 값과 그 저장소를 한 쌍으로 받는다. 단언이 원본 출처를 다루지 않는 테스트는 이 어댑터로 문서만 넘기고,
 * 읽기 결과는 문서 값을 돌려받으며 그 저장소를 [TestBodies.store] 의 조회 대상에 더한다. 원본 출처 자체를 단언하는
 * 테스트는 생산 API 를 직접 부른다.
 */

fun DocumentSerializer.serialize(document: Document, output: OutputStream) =
    serialize(document, TestBodies.store, output)

/**
 * 스트림 바이트를 임시 파일에 써서 연다(편집 세션 모드) — 생산 열기는 파일 기반(임의 접근)이다. 열린 문서의 원본을 모두 올려
 * 두어 메모리 원본으로 단언 · 재직렬화하는 테스트가 그대로 돈다. 원본 지연 읽기 자체를 보는
 * 테스트는 [DocumentSerializer.open] 을 직접 부른다.
 */
fun DocumentSerializer.deserialize(input: InputStream): OpenedDocument =
    open(testFileOf(input), OpenMode.EDIT).also { it.loadAllForTest() }

/** [deserialize] 와 같되 복구 전용 읽기(관계 불변식 검증 생략). */
fun TypenDocumentSerializer.deserializeForRecovery(input: InputStream): OpenedDocument =
    openForRecovery(testFileOf(input)).also { it.loadAllForTest() }

fun DocumentSerializer.deserializeDocument(input: InputStream): Document = deserialize(input).adoptForTest()

fun TypenDocumentSerializer.deserializeForRecoveryDocument(input: InputStream): Document =
    deserializeForRecovery(input).adoptForTest()
