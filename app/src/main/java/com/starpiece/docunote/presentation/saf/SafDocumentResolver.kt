package com.starpiece.docunote.presentation.saf

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.util.openExportOutputStream
import com.starpiece.docunote.presentation.util.queryDisplayName
import com.starpiece.docunote.presentation.util.querySize
import java.io.InputStream
import java.io.OutputStream

/**
 * 문서 선택기(SAF)가 돌려준 문서에 대한 제공자 호출 경계 — 입력 열기 · 내보내기 출력 열기 · 표시 이름 · 크기 조회 · 삭제.
 *
 * 모든 메서드가 제공자 IPC 를 한다. 호출처([SafDocumentTransfers])가 IO 에서 부른다.
 */
interface SafDocumentResolver {

    /** 입력 스트림을 연다. 제공자가 스트림 없이 응답하면 `null`, 열지 못하면 제공자의 예외를 전파한다. 닫는 것은 호출처다. */
    fun openInput(uri: Uri): InputStream?

    /**
     * 내보내기 출력 스트림을 잘라 내기 모드로 연다([openExportOutputStream]). 제공자가 스트림 없이 응답하면 `null`, 열지 못하면
     * 제공자의 예외를 전파한다. 닫는 것은 호출처다.
     */
    fun openExportOutput(uri: Uri): OutputStream?

    /** 표시 이름(확장자 포함). 없거나 조회하지 못하면 `null` — 예외를 전파하지 않는다([queryDisplayName]). */
    fun queryDisplayName(uri: Uri): String?

    /** 크기(바이트). 모르거나 조회하지 못하면 `null` — 예외를 전파하지 않는다([querySize]). */
    fun querySize(uri: Uri): Long?

    /** 문서를 지운다. 지웠으면 `true`, 제공자가 지우지 못하거나 삭제를 지원하지 않으면 `false`(예외를 전파하지 않는다). */
    fun deleteDocument(uri: Uri): Boolean
}

/**
 * [ContentResolver] 로 제공자를 부르는 [SafDocumentResolver].
 *
 * @param resolver 애플리케이션 문맥의 `contentResolver`
 */
class AndroidSafDocumentResolver(private val resolver: ContentResolver) : SafDocumentResolver {

    override fun openInput(uri: Uri): InputStream? = resolver.openInputStream(uri)

    override fun openExportOutput(uri: Uri): OutputStream? = openExportOutputStream(resolver, uri)

    override fun queryDisplayName(uri: Uri): String? = queryDisplayName(resolver, uri)

    override fun querySize(uri: Uri): Long? = querySize(resolver, uri)

    override fun deleteDocument(uri: Uri): Boolean = try {
        DocumentsContract.deleteDocument(resolver, uri)
    } catch (e: Exception) {
        AndroidLogger.warning(TAG, "Failed to delete document: $uri", e)
        false
    }

    private companion object {
        const val TAG = "SafDocumentResolver"
    }
}
