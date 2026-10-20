package com.starpiece.docunote.application.notice

/**
 * 연산 결과를 사용자에게 알리는 포트 — 어느 화면이 떠 있든 그 위에 뜬다.
 *
 * 어느 스레드에서 불러도 된다(구현이 표시 스레드로 넘긴다).
 */
fun interface UserNotifier {

    /** [notice] 를 알린다. */
    fun notify(notice: UserNotice)
}
