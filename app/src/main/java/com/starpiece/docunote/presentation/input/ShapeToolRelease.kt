package com.starpiece.docunote.presentation.input

/**
 * 도형 도구의 1회성 무장을 풀지 판단하는 순수 정책.
 *
 * 도형 도구([InputMode.ShapeDrawing])는 도형 하나를 그리면 풀려 텍스트 입력([InputMode.TextInput])으로 돌아간다. 풀리는
 * 계기는 **그리기 완결**(손을 떼어 마침 — 확정 · 너무 작음 폐기 · 확정 실패 복귀)뿐이다. 취소(두 번째 손가락으로 viewport
 * 조작에 양보 · 시스템 터치 취소 · 입력 코루틴 취소)는 그리지 않은 것이라 무장을 소비하지 않는다 — 확대해 정밀하게 그리려고
 * 두 손가락을 대도 도구가 무장된 채 남는다.
 *
 * 완결은 도형 ViewModel 의 완결 횟수(`ShapeViewModel.completedDrawings`)의 증가로 관찰한다. 실제 모드 전환은 호출처(Editor
 * 화면의 효과)가 한다.
 */
object ShapeToolRelease {

    /**
     * 도형 도구를 풀어야 하는지.
     *
     * @param previousCompleted 직전에 관찰한 완결 횟수
     * @param completed 지금 완결 횟수
     * @param mode 현재 입력 모드 — 이미 다른 모드로 나갔으면 덮어쓰지 않는다
     * @return 완결 횟수가 늘었고 도형 도구가 무장돼 있으면 `true`
     */
    fun shouldRelease(previousCompleted: Long, completed: Long, mode: InputMode): Boolean =
        completed > previousCompleted && mode is InputMode.ShapeDrawing
}
