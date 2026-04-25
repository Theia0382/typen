package com.starpiece.docunote.presentation.rendering

import android.graphics.Paint
import android.graphics.Path

/**
 * 실시간 스트로크 렌더링 상태
 *
 * EditorCanvas에서 liveStroke를 관리하고 InkLayer에 전달하기 위한
 * Presentation 레이어 데이터 클래스입니다.
 *
 * Path와 Paint를 함께 캡슐화하여 InkLayer가 별도의 렌더링 설정 없이
 * 바로 canvas.drawPath(path, paint)를 호출할 수 있도록 합니다.
 *
 * Ink API의 InkStroke를 대체하는 커스텀 타입으로,
 * Stage 3에서 InkLayer 파라미터로, Stage 4에서 EditorCanvas 상태로 사용됩니다.
 *
 * @property path 렌더링할 Path (Pixel 좌표, Outline 또는 Center Path)
 * @property paint 렌더링에 사용할 Paint (FILL 또는 STROKE)
 */
data class LiveStrokeState(
    val path: Path,
    val paint: Paint
)
