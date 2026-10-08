package com.starpiece.docunote.presentation.util

/** 이름 충돌로 번호가 붙어 저장되었을 때의 안내 문면 — `%s` 자리에 실제 저장 이름. */
private const val COLLISION_MESSAGE_FORMAT = "같은 이름의 파일이 있어 '%s'(으)로 저장했습니다"

/**
 * 내보내기 성공 알림.
 *
 * @property message 알림 문면
 * @property isCollision 이름 충돌 안내인지 — 실제 파일 이름이 들어가 문면이 길어 호출처가 긴 Toast 로 띄운다
 */
data class ExportNotice(val message: String, val isCollision: Boolean)

/**
 * 제안 이름 [suggestedName] 으로 만든 문서가 실제로 [actualName] 이 되었을 때, 문서 제공자가 이름 충돌로
 * 번호를 붙인 결과면 그 이름을, 아니면 `null` 을 돌려준다.
 *
 * 시스템 문서 제공자는 같은 이름의 파일이 있으면 이름부와 확장자 사이에 `" (n)"` 을 붙인다(`새 문서.dnote`
 * → `새 문서 (1).dnote`, n 은 1 부터). 판별은 그 꼴만 본다:
 *
 * - 제안 이름을 마지막 `.` 에서 이름부와 `.확장자` 로 나눈다(`.` 이 없으면 확장자는 빈 값)
 * - 실제 이름이 정확히 `이름부 (n).확장자` 이고 n 이 앞자리 0 없는 1 이상의 10 진 정수면 충돌이다
 *   (이름부 · 확장자는 문자 그대로 비교한다 — 괄호 · 점 · `+` 같은 문자도 그 문자 자체다)
 *
 * 실제 이름이 없거나(조회 실패) 제안 이름과 같거나 꼴이 다르면(사용자가 저장 화면에서 이름을 바꾼 경우 포함)
 * `null` 이다. 제공자가 이름의 문자를 바꾸거나 잘라 내 꼴이 달라지면 충돌이었어도 `null` 이다 — 이때
 * 안내가 빠질 뿐 거짓 안내는 나가지 않는다.
 */
fun collisionRenamedName(suggestedName: String, actualName: String?): String? {
    if (actualName == null || actualName == suggestedName) return null
    val dot = suggestedName.lastIndexOf('.')
    val stem = if (dot >= 0) suggestedName.substring(0, dot) else suggestedName
    val extension = if (dot >= 0) suggestedName.substring(dot) else ""
    val renamed = Regex(Regex.escape(stem) + """ \([1-9][0-9]*\)""" + Regex.escape(extension))
    return actualName.takeIf { renamed.matches(it) }
}

/**
 * 내보내기가 성공했을 때 띄울 알림.
 *
 * 실제 저장 이름이 제안 이름에 충돌 번호가 붙은 꼴이면([collisionRenamedName]) 충돌 안내 — "같은 이름의
 * 파일이 있어 '{실제 이름}'(으)로 저장했습니다" — 이고, 아니면 [completedMessage] 다.
 *
 * @param completedMessage 충돌이 아닐 때의 완료 문면(예: "내보내기 완료")
 * @param suggestedName 문서 선택기에 넘긴 제안 파일 이름(확장자 포함)
 * @param actualName 결과 문서의 실제 표시 이름, 조회하지 못했으면 `null`
 */
fun exportResultNotice(completedMessage: String, suggestedName: String, actualName: String?): ExportNotice =
    collisionRenamedName(suggestedName, actualName)
        ?.let { ExportNotice(COLLISION_MESSAGE_FORMAT.format(it), isCollision = true) }
        ?: ExportNotice(completedMessage, isCollision = false)
