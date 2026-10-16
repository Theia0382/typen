package com.starpiece.docunote.presentation.util

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import com.starpiece.docunote.presentation.logging.AndroidLogger
import java.io.FileNotFoundException
import java.io.OutputStream

private const val TAG = "SafDocuments"

/**
 * 문서 선택기(SAF)가 돌려준 문서의 표시 이름([OpenableColumns.DISPLAY_NAME])을 조회한다.
 *
 * 확장자를 포함한 원래 이름을 그대로 돌려준다 — 확장자를 떼는 것은 호출처의 정책이다(Import 는
 * `.dnote` 를 떼어 표시명으로 쓰고, 내보내기는 확장자까지 비교해 이름 충돌을 판별한다).
 *
 * # 폴백 정책
 *
 * 조회 결과가 없거나(cursor 없음 · 행 없음) 표시 이름 컬럼이 없거나 값이 비었으면(null · 빈 문자열 ·
 * 공백뿐) `null` 이다.
 *
 * # 예외 정책
 *
 * 예외를 전파하지 않는다 — 제공자가 조회를 거부하거나(`SecurityException`) 인자를 받지 않는 경우
 * (`IllegalArgumentException`) 등은 로그를 남기고 `null` 로 흡수한다. 표시 이름은 부가 정보라 호출처가
 * 이름 없이 진행할 수 있어야 한다.
 *
 * 제공자 IPC 를 하므로 호출처가 스레드를 고른다.
 *
 * @param resolver `context.contentResolver`
 * @param uri 문서 선택기 결과 · 외부 열기 intent 의 문서 Uri
 * @return 표시 이름(확장자 포함), 없으면 `null`
 */
fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
    queryFirstRow(resolver, uri, OpenableColumns.DISPLAY_NAME) { cursor, index -> cursor.getString(index) }
        ?.takeIf { it.isNotBlank() }

/**
 * 문서 선택기(SAF)가 돌려준 문서의 크기([OpenableColumns.SIZE], 바이트)를 조회한다.
 *
 * 조회 결과가 없거나 크기 컬럼이 없거나 값이 null 이면 `null`, 조회 중 예외는 로그 후 `null` 이다 — 크기를 모르는 것과
 * 0 바이트를 구분한다. 제공자 IPC 를 하므로 호출처가 스레드를 고른다.
 *
 * @param resolver `context.contentResolver`
 * @param uri 문서 Uri
 * @return 크기(바이트), 모르면 `null`
 */
fun querySize(resolver: ContentResolver, uri: Uri): Long? =
    queryFirstRow(resolver, uri, OpenableColumns.SIZE) { cursor, index -> cursor.getLong(index) }

/**
 * 내보내기 출력 대상을 여는 모드 — 쓰기 + 잘라 내기.
 *
 * 모드 `"w"` 는 잘라 내기 여부가 제공자 재량이다 — 로컬 저장소 제공자는 `"w"` 를 잘라 내지 않고 연다.
 * 문서 선택기에서 사용자가 기존 파일을 골라 "바꾸기" 하면 그 기존 문서가 출력 대상이 되므로, 잘라 내지
 * 않으면 새 내용이 기존보다 짧을 때 기존 파일의 꼬리 바이트가 뒤에 남는다.
 */
const val EXPORT_OUTPUT_MODE: String = "wt"

/** 잘라 내기 모드를 받지 않는 제공자에서, 비어 있는 대상에 한해 쓰는 모드. */
private const val EMPTY_TARGET_FALLBACK_MODE = "w"

/**
 * 내보내기 출력 대상 [uri] 의 출력 스트림을 연다 — 기존 내용이 남지 않게 연다.
 *
 * 1. [EXPORT_OUTPUT_MODE](`"wt"`)로 연다. 제공자가 `null` 을 돌려주면 그대로 `null` 이다
 * 2. 제공자가 그 모드를 받지 않으면(`FileNotFoundException` · `IllegalArgumentException` ·
 *    `UnsupportedOperationException`) 대상 크기([querySize])를 조회해, **정확히 0 바이트**일 때만
 *    `"w"` 로 다시 연다 — 빈 대상에서는 잘라 내기 유무가 결과를 바꾸지 않는다. 크기를 모르거나 0 이 아니면
 *    1 의 예외를 다시 던진다 — 기존 내용 위에 잘라 내지 않고 쓰지 않는다
 * 3. 그 밖의 예외(`SecurityException` 등)는 그대로 전파한다
 *
 * 스트림을 닫는 것은 호출처다. 제공자 IPC 를 하므로 호출처가 스레드를 고른다.
 *
 * @param resolver `context.contentResolver`
 * @param uri 문서 선택기(문서 생성)가 돌려준 출력 대상
 * @return 출력 스트림, 제공자가 열지 못하면 `null`
 */
fun openExportOutputStream(resolver: ContentResolver, uri: Uri): OutputStream? =
    try {
        resolver.openOutputStream(uri, EXPORT_OUTPUT_MODE)
    } catch (e: Exception) {
        val modeRejected = e is FileNotFoundException ||
            e is IllegalArgumentException ||
            e is UnsupportedOperationException
        if (!modeRejected) throw e
        val size = querySize(resolver, uri)
        if (size != 0L) throw e
        AndroidLogger.warning(TAG, "Provider rejected mode $EXPORT_OUTPUT_MODE for empty target $uri — reopening with $EMPTY_TARGET_FALLBACK_MODE", e)
        resolver.openOutputStream(uri, EMPTY_TARGET_FALLBACK_MODE)
    }

/**
 * [uri] 를 [column] 하나만 투영해 조회하고, 첫 행의 그 컬럼 값을 [read] 로 읽는다.
 *
 * 결과가 없거나(cursor 없음 · 행 없음) 컬럼이 없거나 값이 null 이면 `null`, 조회 중 예외는 로그 후
 * `null` 이다.
 */
private fun <T> queryFirstRow(
    resolver: ContentResolver,
    uri: Uri,
    column: String,
    read: (Cursor, Int) -> T,
): T? = try {
    resolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val index = cursor.getColumnIndex(column)
        if (index < 0 || cursor.isNull(index)) null else read(cursor, index)
    }
} catch (e: Exception) {
    AndroidLogger.warning(TAG, "Failed to query $column from URI: $uri", e)
    null
}
