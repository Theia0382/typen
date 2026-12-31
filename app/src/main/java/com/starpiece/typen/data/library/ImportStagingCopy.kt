package com.starpiece.typen.data.library

import com.starpiece.typen.core.document.exception.DocumentException
import com.starpiece.typen.core.storage.serializer.typen.FormatDetector
import com.starpiece.typen.files.StorageFailureClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/** 스테이징 복사 버퍼 크기. */
private const val STAGING_COPY_BUFFER_SIZE = 64 * 1024

/**
 * Import 의 스테이징 복사 — 외부 [input] 을 끝까지 [output] 으로 옮긴다. 블로킹 읽기 · 쓰기라 [Dispatchers.IO] 에서 돈다.
 *
 * - **앞부분 판정**: 앞 [FormatDetector.headProbeSize] 바이트(ZIP 로컬 헤더 고정부 + 첫 항목 이름)를 모을 때까지
 *   [FormatDetector.verifyHead] 로 서명 · 첫 이름을 본다 — `.typen` 이 아닌 입력은 그 자리에서 거부하고 나머지를 읽지 않는다
 *   (ZIP 이 아닌 거대 파일을 끝까지 복사하지 않는다). 첫 항목 내용 판정은 복사 뒤 Import 게이트가 한다
 * - **도중 취소**: 버퍼마다 취소를 관측한다
 * - **쓰기 실패 분류**: [output] 쪽 입출력 실패는 [failures] 로 공간 부족 · 입출력 실패로 가르고 문서 예외로 바꾼다
 *   ([DocumentException.fromFileFailure]). [input] 쪽
 *   입출력 실패는 그대로 둔다(문서 제공자 스트림 실패 — 파일 형식과 무관)
 *
 * 스트림을 닫지 않는다 — 여닫는 것은 호출자다.
 *
 * @param targetPath [output] 이 쓰는 파일 경로 — 쓰기 실패 분류 메시지용.
 * @param failures 쓰기 실패를 공간 부족과 입출력 실패로 가른다
 * @param formatDetector 앞부분의 서명 · 첫 항목 이름 판정
 * @throws com.starpiece.typen.core.document.exception.InvalidTypenFormatException 앞부분이 `.typen` 이 아님
 * @throws com.starpiece.typen.core.document.exception.InsufficientStorageException 쓰기가 공간 부족으로 실패
 * @throws com.starpiece.typen.core.document.exception.IOException 그 밖의 쓰기 실패
 * @throws java.io.IOException 읽기 실패
 */
internal suspend fun copyToStaging(
    input: InputStream,
    output: OutputStream,
    targetPath: String,
    failures: StorageFailureClassifier,
    formatDetector: FormatDetector,
) =
    withContext(Dispatchers.IO) {
        val buffer = ByteArray(STAGING_COPY_BUFFER_SIZE)
        val head = ByteArray(formatDetector.headProbeSize)
        var headLength = 0
        var headDone = false
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) {
                if (!headDone) formatDetector.verifyHead(head, headLength, ended = true)
                break
            }
            if (!headDone) {
                val take = minOf(read, head.size - headLength)
                System.arraycopy(buffer, 0, head, headLength, take)
                headLength += take
                formatDetector.verifyHead(head, headLength, ended = false)
                headDone = headLength == head.size
            }
            try {
                output.write(buffer, 0, read)
            } catch (e: java.io.IOException) {
                throw DocumentException.fromFileFailure(failures.classifyWrite(targetPath, e))
            }
        }
        try {
            output.flush()
        } catch (e: java.io.IOException) {
            throw DocumentException.fromFileFailure(failures.classifyWrite(targetPath, e))
        }
    }
