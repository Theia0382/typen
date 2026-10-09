package com.starpiece.docunote

import android.graphics.Path
import android.graphics.PointF
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.body.StrokePoints
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.compose.screens.layers.BrushPathBuilder
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/*
 * 테스트 어댑터 — 원본 본문 저장소를 받는 생산 API 를 테스트 공용 저장소([TestBodies.store])로 부르는 확장.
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

fun DocumentSerializer.serialize(document: Document, output: OutputStream) =
    serialize(document, TestBodies.store, output)

fun DocumentSerializer.deserializeDocument(input: InputStream): Document = deserialize(input).adoptForTest()

fun DnoteDocumentSerializer.deserializeForRecoveryDocument(input: InputStream): Document =
    deserializeForRecovery(input).adoptForTest()

suspend fun DocumentRepository.openDocumentForTest(path: String): Document = openDocument(path).adoptForTest()

suspend fun DocumentRepository.saveDocument(document: Document, path: String) =
    saveDocument(document, TestBodies.store, path)

suspend fun LibraryRepository.saveDocument(itemId: String, document: Document): SaveDocumentOutcome =
    saveDocument(itemId, document, TestBodies.store)

suspend fun RecoverySnapshotStore.record(itemId: String, document: Document, failedAt: Long, reason: SaveFailureReason) =
    record(itemId, document, TestBodies.store, failedAt, reason)

suspend fun RecoverySnapshotStore.readDocumentForTest(itemId: String): Document? = readDocument(itemId)?.adoptForTest()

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

/** 테스트 이미지의 LOD — 테스트 바이트는 디코딩되지 않는다. */
val ImageLodForTest = com.starpiece.docunote.domain.document.body.ImageLod.Undecodable

/** 획 element 의 원본 점 열(절대 EMU) — [TestBodies.store] 에서. */
fun StrokeElement.pointSourceForTest() =
    StrokePoints.of(TestBodies.store.peek(body) ?: throw IllegalStateException("원본 없음: ${body.raw}"), origin)

fun StrokePathGenerator.generateOutlinePath(stroke: StrokeElement, reusePath: Path = Path()): Path =
    generateOutlinePath(stroke.pointSourceForTest(), stroke.penType, stroke.baseWidth, reusePath)

fun StrokePathGenerator.generateCenterPath(stroke: StrokeElement, reusePath: Path? = null): Path =
    generateCenterPath(stroke.pointSourceForTest(), stroke.penType, stroke.baseWidth, reusePath)

fun StrokePathGenerator.generateOutlinePoints(stroke: StrokeElement): Pair<List<PointF>, List<PointF>> =
    generateOutlinePoints(stroke.pointSourceForTest(), stroke.penType, stroke.baseWidth)

internal fun BrushPathBuilder.buildPath(strokeElement: StrokeElement, strokePathGenerator: StrokePathGenerator, reusePath: Path): Path? =
    buildPath(strokeElement.pointSourceForTest(), strokeElement.penType, strokeElement.baseWidth, strokePathGenerator, reusePath)
