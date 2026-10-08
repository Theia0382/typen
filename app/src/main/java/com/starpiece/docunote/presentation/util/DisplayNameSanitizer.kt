package com.starpiece.docunote.presentation.util

/**
 * `displayName` 을 OS file system 안전 파일명으로 변환한다.
 *
 * # 정책
 *
 * - invalid char (`/`, `\`, `:`, `*`, `?`, `"`, `<`, `>`, `|`, NUL `\u0000`) → `_` 치환
 * - leading / trailing whitespace 제거
 * - 결과가 빈 문자열이면 fallback `"untitled"` 반환
 *
 * # 사용처
 *
 * SAF [androidx.activity.result.contract.ActivityResultContracts.CreateDocument] 의
 * suggestedName 입력 전처리. SAF UI 가 자체 sanitize 도 수행하지만, 결과가 사용자 의도와
 * 다를 수 있어 사전 명시적 변환을 수행한다.
 *
 * # 위치
 *
 * UI 표시 전용 (도메인 정책 아님) → `presentation/util`. 본 함수는 확장자를 다루지
 * 않는다 — SAF launcher 측에서 형식 확장자 상수(`.dnote` · `.pdf`)를 붙여 합성한다.
 *
 * @param name 사용자 displayName 입력
 * @return 파일명 안전 문자열 (확장자 제외). 빈 입력 시 `"untitled"`.
 */
fun sanitizeForFileName(name: String): String {
    val sanitized = name.replace(Regex("[/\\\\:*?\"<>|\\x00]"), "_").trim()
    return sanitized.ifBlank { "untitled" }
}
