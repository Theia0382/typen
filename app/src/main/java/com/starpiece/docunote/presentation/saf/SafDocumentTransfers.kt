package com.starpiece.docunote.presentation.saf

import android.net.Uri
import com.starpiece.docunote.application.notice.ExportKind
import com.starpiece.docunote.application.notice.UserNotice
import com.starpiece.docunote.application.notice.UserNotifier
import com.starpiece.docunote.application.operation.CompletingOperations
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.presentation.logging.AndroidLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream

/**
 * 문서 선택기(SAF) · 외부 열기로 받은 문서의 가져오기 · 내보내기 결선 — 진입점(Library 가져오기 · .dnote 내보내기 · PDF
 * 내보내기, 외부 열기, Editor PDF 내보내기)이 모두 이 컴포넌트를 부른다.
 *
 * - **수명**: 모든 연산은 [CompletingOperations] 로 앱 수명에서 끝까지 돈다(ADR-0241). 연산을 시작한 화면이 사라져도 결과가
 *   같고, 결과는 [UserNotifier] 로 그때 보이는 화면 위에 뜬다. 화면은 돌려받은 [Job] 을 기다리지 않는다
 * - **스레드**: 제공자 호출(표시 이름 · 크기 조회, 스트림 열기 · 닫기, 삭제)은 전부 [ioDispatcher] 에서 한다
 * - **취소 · 프로세스 종료**: 취소는 실패로 알리지 않고 다시 던진다. 앱 프로세스가 끝나면 연산도 함께 끝난다 — 실패 처분이
 *   돌지 못해, 출력을 열기 전이면 선택기가 새로 만든 빈 대상이, 출력을 쓰던 중이면 비었거나 일부만 쓰인 대상이 남을 수 있다
 * - **실패한 내보내기의 대상**: 사용자가 선택기에서 고른 대상은 내용이 이미 비워진 것만 지운다(ADR-0244). 출력을 연 뒤의
 *   실패는 잘라 내기 모드로 열 때 내용이 비워졌으므로 삭제를 시도하고, 출력을 열지 않은 대상(열기 실패 · 대기 칸 없이 결과만
 *   온 경우 · 읽을 본문 없음)은 "바꾸기" 로 고른 기존 파일의 원본일 수 있어 크기가 정확히 0 일 때만 지운다
 *
 * @param saf 제공자 호출 경계
 * @param libraryRepository 가져오기 · Library 항목 내보내기 포트
 * @param pdfExporter Editor 의 현재 문서를 PDF 로 내보내는 포트
 * @param operations 앱 수명 실행기
 * @param notifier 결과 알림 포트
 * @param ioDispatcher 제공자 호출을 실행할 디스패처 — 기본값이 프로덕션 값이다
 */
class SafDocumentTransfers(
    private val saf: SafDocumentResolver,
    private val libraryRepository: LibraryRepository,
    private val pdfExporter: PdfExporter,
    private val operations: CompletingOperations,
    private val notifier: UserNotifier,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /**
     * Library 가져오기 — 등재되면 가져오기 완료를, 실패하면 분류 문면을 알린다.
     *
     * @param source 문서 선택기가 돌려준 문서
     */
    fun importDocument(source: Uri): Job = operations.launch {
        val item = importOrNotify(source) ?: return@launch
        notifier.notify(UserNotice.ImportCompleted(item.displayName))
    }

    /**
     * 외부 열기의 가져오기 — 실패만 알린다. 등재된 항목을 돌려주고, 그 항목을 여는 것은 호출처다.
     *
     * 호출처가 취소돼도 가져오기는 끝까지 간다(등재는 남는다).
     *
     * @param source 외부 열기 intent 의 문서
     * @return 등재된 항목, 실패면 `null`
     */
    suspend fun importForOpen(source: Uri): LibraryItem? = operations.complete { importOrNotify(source) }

    /**
     * Library 항목 내보내기 — 저장된 본문 파일을 [kind] 형식으로 [target] 에 쓴다.
     *
     * @param target 문서 생성 선택기가 돌려준 대상
     * @param suggestedName 선택기에 넘긴 제안 파일 이름 — 실제 저장 이름과 견줘 이름 충돌을 알린다. 없으면 완료 문면만
     */
    fun exportLibraryItem(kind: ExportKind, itemId: String, target: Uri, suggestedName: String?): Job = operations.launch {
        exportTo(kind, target, suggestedName) { output ->
            when (kind) {
                ExportKind.DNOTE -> libraryRepository.exportToStream(itemId, output)
                ExportKind.PDF -> libraryRepository.exportToPdfStream(itemId, output)
            }
        }
    }

    /**
     * Editor 의 현재 문서를 PDF 로 내보낸다 — 미저장 편집을 포함한 메모리의 문서와, 같은 시점에 얻은 본문 저장소 보유를 받는다.
     *
     * 내보내기가 끝나면 [bodies] 를 닫는다(성공 · 실패 모두). 편집 화면을 떠나 Editor 의 ViewModel 이 정리돼도 이 보유가 원본을
     * 붙들어 내보내기가 끝까지 간다. 보유가 없으면(편집 세션이 이미 정리됨) 내보내지 않고 실패를 알린다.
     *
     * @param bodies 본문 저장소 보유 — 이 함수가 닫는다. `null` 이면 읽을 원본이 없다
     */
    fun exportDocumentPdf(document: Document, bodies: BodyStore?, target: Uri, suggestedName: String?): Job =
        operations.launch {
            if (bodies == null) {
                notifier.notify(unopenedFailureNotice(ExportKind.PDF, target))
                return@launch
            }
            try {
                exportTo(ExportKind.PDF, target, suggestedName) { output ->
                    pdfExporter.export(document, bodies, output).isSuccess
                }
            } finally {
                bodies.close()
            }
        }

    /**
     * 내보낼 항목을 모른 채 선택기 결과만 온 대상을 정리하고 실패를 알린다 — 대상은 출력을 열지 않은 것으로 다룬다.
     */
    fun discardTarget(kind: ExportKind, target: Uri): Job = operations.launch {
        notifier.notify(unopenedFailureNotice(kind, target))
    }

    /** 가져오기 — 성공이면 등재 항목, 실패면 실패를 알리고 `null`. */
    private suspend fun importOrNotify(source: Uri): LibraryItem? = try {
        withContext(ioDispatcher) {
            // 끝의 `.dnote` 를 뗀 표시명 — 없으면 저장소가 문서 안의 표시명으로 폴백한다
            val displayName = dnoteImportDisplayName(saf.queryDisplayName(source))
            val input = saf.openInput(source) ?: throw IOException("Cannot open input stream for URI: $source")
            input.use { stream -> libraryRepository.importFromStream(stream, displayName) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        // 메모리 부족 같은 Error 도 분류 문면("파일이 너무 커서")으로 알린다
        AndroidLogger.warning(TAG, "Import failed: $source", t)
        notifier.notify(UserNotice.ImportFailed(t))
        null
    }

    /**
     * [target] 에 출력을 열어 [write] 로 쓰고 결과를 알린다.
     *
     * 출력을 연 뒤의 실패(쓰기 `false` · 예외 · 닫기 예외)는 대상 삭제를 시도한다. 출력을 열지 못한 실패는
     * [unopenedFailureNotice] 규칙을 따른다.
     */
    private suspend fun exportTo(
        kind: ExportKind,
        target: Uri,
        suggestedName: String?,
        write: suspend (OutputStream) -> Boolean,
    ) {
        val notice = try {
            withContext(ioDispatcher) {
                val output = try {
                    saf.openExportOutput(target)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AndroidLogger.warning(TAG, "Cannot open export output: $target", e)
                    null
                }
                if (output == null) return@withContext unopenedFailureNotice(kind, target)
                val written = try {
                    output.use { stream -> write(stream) }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    AndroidLogger.warning(TAG, "Export failed: $target", t)
                    false
                }
                if (written) {
                    // 실제 저장 이름은 스트림을 닫은 뒤 조회한다 — 이름 충돌로 번호가 붙었으면 알린다
                    UserNotice.ExportCompleted(kind, suggestedName, suggestedName?.let { saf.queryDisplayName(target) })
                } else {
                    UserNotice.ExportFailed(kind, targetMayRemain = !saf.deleteDocument(target))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AndroidLogger.warning(TAG, "Export result handling failed: $target", t)
            UserNotice.ExportFailed(kind, targetMayRemain = true)
        }
        notifier.notify(notice)
    }

    /**
     * 출력을 열지 않은 대상의 실패 알림 — 크기가 정확히 0 일 때만 지운다. 크기가 0 이 아니면 손대지 않은 원본이라 지우지 않고,
     * 크기를 모르면 지우지 않고 남았을 수 있다고 알린다.
     */
    private suspend fun unopenedFailureNotice(kind: ExportKind, target: Uri): UserNotice.ExportFailed = try {
        withContext(ioDispatcher) {
            when (saf.querySize(target)) {
                0L -> UserNotice.ExportFailed(kind, targetMayRemain = !saf.deleteDocument(target))
                null -> UserNotice.ExportFailed(kind, targetMayRemain = true)
                else -> UserNotice.ExportFailed(kind, targetMayRemain = false)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AndroidLogger.warning(TAG, "Failed to inspect export target: $target", t)
        UserNotice.ExportFailed(kind, targetMayRemain = true)
    }

    private companion object {
        const val TAG = "SafDocumentTransfers"
    }
}
