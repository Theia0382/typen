package com.starpiece.typen.core.document.geometry

/**
 * 2 차원 계산용 점 · 벡터 (Double).
 *
 * 단위 없는 산식 값이다 — 받는 함수의 KDoc 이 공간을 적는다(예: element 로컬 page-local EMU · source 분율 · 변위 공간).
 * 산식 밖 경계에서는 `RectEMU` · `PointEMU` 같은 단위 있는 타입으로 내린다.
 */
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(other: Vec2): Vec2 = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2): Vec2 = Vec2(x - other.x, y - other.y)
    operator fun times(scale: Double): Vec2 = Vec2(x * scale, y * scale)

    /** 내적. */
    fun dot(other: Vec2): Double = x * other.x + y * other.y

    companion object {
        val ZERO = Vec2(0.0, 0.0)
    }
}
