package com.starpiece.typen

import com.starpiece.typen.core.document.body.ImageLod
import com.starpiece.typen.core.document.body.StrokePoints
import com.starpiece.typen.core.document.body.bodyKeys
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.repository.DocumentRepository
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.testing.TestBodies
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.runBlocking

/*
 * 열린 문서와 문서 저장소 포트의 테스트 어댑터 — 원본 본문 저장소를 받는 생산 API 를 테스트 공용 저장소([TestBodies.store])로 부르는 확장.
 *
 * 생산 API 는 문서 값과 그 저장소를 한 쌍으로 받는다. 단언이 원본 출처를 다루지 않는 테스트는 이 어댑터로 문서만 넘기고,
 * 읽기 결과는 문서 값을 돌려받으며 그 저장소를 [TestBodies.store] 의 조회 대상에 더한다. 원본 출처 자체를 단언하는
 * 테스트는 생산 API 를 직접 부른다.
 */

/** 열린 문서의 저장소를 [TestBodies.store] 에 더하고 문서 값을 돌려준다. */
fun OpenedDocument.adoptForTest(): Document {
    TestBodies.adopt(bodies)
    return document
}

/** 열린 문서의 모든 원본을 메모리에 올린다 — 실패하면 연 문서를 닫고 던진다. */
fun OpenedDocument.loadAllForTest(): OpenedDocument {
    try {
        runBlocking { bodies.load(document.bodyKeys()) }
    } catch (e: Throwable) {
        close()
        throw e
    }
    return this
}

/** 스트림 바이트를 JVM 종료 때 지워지는 임시 파일에 쓴다. */
fun testFileOf(input: InputStream): File =
    File.createTempFile("test-", ".typen").apply {
        deleteOnExit()
        outputStream().use { input.copyTo(it) }
    }

suspend fun DocumentRepository.openDocumentForTest(path: String): Document = openDocument(path).loadAllForTest().adoptForTest()

suspend fun DocumentRepository.saveDocument(document: Document, path: String) =
    saveDocument(document, TestBodies.store, path)

/** 테스트 이미지의 LOD — 테스트 바이트는 디코딩되지 않는다. */
val ImageLodForTest = ImageLod.Undecodable

/** 획 element 의 원본 점 열(절대 EMU) — [TestBodies.store] 에서. */
fun StrokeElement.pointSourceForTest() =
    StrokePoints.of(TestBodies.store.peek(body) ?: throw IllegalStateException("원본 없음: ${body.raw}"), origin)
