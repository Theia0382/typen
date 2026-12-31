package com.starpiece.typen.data.library

import com.starpiece.typen.core.document.body.BodyUnavailableException
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DocumentException
import com.starpiece.typen.core.document.exception.IOException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import com.starpiece.typen.files.StorageFailureClassifier
import java.util.zip.ZipException

/**
 * Import 본문 선검증(열린 문서의 전 원본 읽기)이 던진 [BodyUnavailableException] 을 원인대로 문서 예외로 바꾼다 — 사용자
 * 문면은 문서 예외 타입으로 고르므로(Import 실패 문면 분류), 문서 예외 밖의 예외가 그대로 나가면 손상 파일이 "다시 내려받으라"
 * 로 안내된다.
 *
 * 원인 사슬([StorageFailureClassifier.causeChain])을 보며:
 * 1. [CorruptedContainerException] · [ZipException] 이 있으면 컨테이너 손상 — `ZipException` 은 [java.io.IOException] 의
 *    하위라 입출력 판정보다 먼저 본다
 * 2. 공간 부족([StorageFailureClassifier.isNoSpaceLeft])이면 [InsufficientStorageException]
 * 3. 그 밖의 [java.io.IOException] 이 있으면 도메인 [IOException]
 * 4. 아무것도 없으면 컨테이너 손상 — 원본을 얻을 수 없다는 것은 컨테이너가 약속한 원본이 없다는 뜻이다
 *
 * 모두 [e] 를 원인으로 보존한다.
 *
 * @param failures 원인 사슬과 공간 부족을 판별한다
 */
internal fun importBodyFailure(e: BodyUnavailableException, failures: StorageFailureClassifier): DocumentException {
    val chain = failures.causeChain(e)
    return when {
        chain.any { it is CorruptedContainerException || it is ZipException } ->
            CorruptedContainerException("본문 항목을 검증하지 못했습니다 (key=${e.keyRaw})", e)
        failures.isNoSpaceLeft(e) -> InsufficientStorageException("본문 항목을 읽는 중 저장 공간이 부족합니다 (key=${e.keyRaw})", e)
        chain.any { it is java.io.IOException } -> IOException("본문 항목을 읽지 못했습니다 (key=${e.keyRaw})", e)
        else -> CorruptedContainerException("본문 원본을 얻을 수 없습니다 (key=${e.keyRaw})", e)
    }
}
