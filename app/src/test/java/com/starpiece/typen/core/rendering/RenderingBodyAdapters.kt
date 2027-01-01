package com.starpiece.typen.core.rendering

import android.graphics.Path
import android.graphics.PointF
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.domain.testing.pointSourceForTest
import com.starpiece.typen.document.Pt

/*
 * 획 path 생성기의 테스트 어댑터 — 점 열을 받는 생산 API 를 획 element 로 부르는 확장. 점 열은 테스트 공용 저장소에서 찾는다
 * ([pointSourceForTest]). 점 열 자체를 단언하는 테스트는 생산 API 를 직접 부른다.
 */

fun StrokePathGenerator.generateOutlinePath(stroke: StrokeElement, reusePath: Path = Path()): Path =
    generateOutlinePath(stroke.pointSourceForTest(), stroke.penType, Pt(stroke.baseWidth.value), reusePath)

fun StrokePathGenerator.generateOutlinePoints(stroke: StrokeElement): Pair<List<PointF>, List<PointF>> =
    generateOutlinePoints(stroke.pointSourceForTest(), stroke.penType, Pt(stroke.baseWidth.value))
