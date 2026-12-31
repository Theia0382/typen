package com.starpiece.typen

import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.domain.testing.ImageLodForTest
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.TestMedia
import com.starpiece.typen.document.model.domain.testing.adoptForTest
import com.starpiece.typen.document.model.domain.testing.loadAllForTest
import com.starpiece.typen.document.model.domain.testing.saveDocument
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.image.ImageEngine
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import java.io.File
import java.io.OutputStream

/*
 * Library · 내보내기 · 편집 ViewModel 의 테스트 어댑터 — 원본 본문 저장소를 받는 생산 API 를 테스트 공용 저장소([TestBodies.store])로 부르는 확장.
 *
 * 생산 API 는 문서 값과 그 저장소를 한 쌍으로 받는다. 단언이 원본 출처를 다루지 않는 테스트는 이 어댑터로 문서만 넘기고,
 * 읽기 결과는 문서 값을 돌려받으며 그 저장소를 [TestBodies.store] 의 조회 대상에 더한다. 원본 출처 자체를 단언하는
 * 테스트는 생산 API 를 직접 부른다.
 */

suspend fun LibraryRepository.saveDocument(itemId: String, document: Document): SaveDocumentOutcome =
    saveDocument(itemId, document, TestBodies.store)

suspend fun RecoverySnapshotStore.record(itemId: String, document: Document, failedAt: Long, reason: SaveFailureReason) =
    record(itemId, document, TestBodies.store, failedAt, reason)

suspend fun RecoverySnapshotStore.readDocumentForTest(itemId: String): Document? =
    readDocument(itemId)?.loadAllForTest()?.adoptForTest()

suspend fun PdfExporter.export(document: Document, output: OutputStream): Result<Unit> =
    export(document, TestBodies.store, output)

suspend fun ThumbnailGenerator.generate(document: Document, outputFile: File): Boolean =
    generate(document, TestBodies.store, outputFile)

fun EditorViewModel.installDocument(sourceKey: String, document: Document, cursor: Cursor, selection: Selection): Boolean =
    installDocument(sourceKey, document, TestBodies.store, cursor, selection)

fun EditorViewModel.installRecoveredDocument(sourceKey: String, document: Document, cursor: Cursor, selection: Selection): Boolean =
    installRecoveredDocument(sourceKey, document, TestBodies.store, cursor, selection)

fun ImageEngine.buildImage(media: TestMedia, mimeType: String, bounds: RectEMU): ImageElement =
    buildImage(media.key, ImageLodForTest, mimeType, bounds)
