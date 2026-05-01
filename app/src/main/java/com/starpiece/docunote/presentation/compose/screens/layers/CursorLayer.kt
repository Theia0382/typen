package com.starpiece.docunote.presentation.compose.editor.layers

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.presentation.util.PerformanceMonitor

// ─────────────────────────────────────────────────────────────────────────────
// Cursor 시각 SSoT (DOCUNOTE-146 Stage 11, D14)
//
// Cursor indicator (검은색 세로선) 의 Compose 영역 시각 너비를 단일 진실 공급원
// 으로 응집.
//
// # CursorManager.CURSOR_WIDTH_PX 와의 도메인 분리
//
// - CursorManager.CURSOR_WIDTH_PX (= 2f, Domain Layer) — px 단위로 정의
//   * CursorRenderer 등 Canvas 도메인에서 직접 픽셀 너비 사용
// - CURSOR_INDICATOR_WIDTH_DP (= 2.dp, Compose Layer) — dp 단위로 정의
//   * CursorLayer Compose 의 dp.toPx() 변환으로 사용
//
// 두 SSoT 는 동일 시각 결과 (2f px @ 1.0 density = 2dp.toPx()) 를 보장하면서
// 도메인별 단위 정책 분리 (Domain = px / Compose = dp).
//
// # UDQ-4 사용자 결정 (Compose Density 자연 위치)
//
// dp 단위 정의는 file-private val 로 응집하고, 실제 px 변환은 호출 시점
// `dp.toPx()` 패턴 그대로 유지. Compose Density 가 함수 단위 의존성이므로
// file-private 위치가 자연스럽다.
//
// # 정책
//
// - **하드코딩 금지**: 직접 dp 리터럴 사용 시 Code Review 차단
// - **단일 변경점**: cursor 너비 변경 시 본 file-private val + CursorManager.CURSOR_WIDTH_PX
//   양쪽 sync 수정 (Compose 와 Canvas 도메인 동시 반영)
// - **Theme 미참조**: Theme 무관 일정 표시 (Renderer 영역 정책 일관성)
//
// # 호출처
//
// - [CursorLayer] drawBehind 빈 단락 indicator 너비
// - [CursorLayer] drawBehind 일반 커서 strokeWidth
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Cursor indicator 너비 (dp).
 *
 * 검은색 세로선 (커서 깜빡임) 의 Compose 영역 시각 너비.
 *
 * # CursorManager.CURSOR_WIDTH_PX 와의 동등성
 *
 * 1.0 density (mdpi) 에서 `2.dp.toPx() = 2f` 로 CursorManager.CURSOR_WIDTH_PX
 * 와 동일 시각 결과. 변경 시 양쪽 sync 필수.
 *
 * @see com.starpiece.docunote.domain.editor.CursorManager
 */
private val CURSOR_INDICATOR_WIDTH_DP = 2.dp

/**
 * CursorLayer: 깜빡이는 커서를 렌더링하는 독립 레이어
 *
 * 책임:
 * - 커서 위치 렌더링 (검은색 세로선, 2.dp 굵기)
 * - 커서 깜빡임 애니메이션 (500ms 주기, 부드러운 전환)
 * - 조건부 렌더링 (cursorPosition이 null일 때 스킵)
 * - 빈 단락 선택 시각적 피드백 (DOCUNOTE-88 Stage 23)
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 없음
 * - Compose Animation 활용 (rememberInfiniteTransition)
 * - MainEditorView.onDraw() 로직 제거
 *
 * Phase 3.5 교훈 반영:
 * - ✅ State Hoisting 패턴 (파라미터 값 직접 사용)
 * - ✅ SideEffect로 recomposition 추적
 * - ✅ BuildConfig.DEBUG 조건부 로그
 * - ❌ derivedStateOf 사용 금지
 *
 * DOCUNOTE-101 Stage 20: 좌표 변환 수정 (좌표 변환 아키텍처 재설계)
 * - calculateCursorRect()는 zoomLevel=1.0 고정으로 Content 좌표 반환
 * - transformState.contentToScreen()으로 Screen 좌표 변환 필수
 * - 줌/패닝 상태에서 커서가 올바른 위치에 렌더링됨
 *
 * @param cursorPosition 커서 위치 (null이면 렌더링 스킵)
 * @param positionCalculator 좌표 계산기 (DocumentPosition -> Rect 변환, Content 좌표)
 * @param transformState 줌/패닝 변환 상태 (Content -> Screen 변환에 사용)
 * @param modifier Compose Modifier
 */
@Composable
fun CursorLayer(
    cursorPosition: DocumentPosition?,
    positionCalculator: PositionCalculator,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
) {
    // DOCUNOTE-86 Stage 5: 성능 모니터링
    val performanceMonitor = remember { PerformanceMonitor("CursorLayer") }

    // DOCUNOTE-90 임시: 커서 깜빡임 비활성화 (RepeatMode.Reverse 버그 회피)
    // TODO: 깜빡임 애니메이션 수정 필요
    val alpha = 1f  // 항상 보이게 설정

    // 원래 코드 (주석 처리):
    // val infiniteTransition = rememberInfiniteTransition(label = "cursorBlink")
    // val alpha by infiniteTransition.animateFloat(
    //     initialValue = 1f,
    //     targetValue = 0f,
    //     animationSpec = infiniteRepeatable(
    //         animation = tween(durationMillis = 500),
    //         repeatMode = RepeatMode.Reverse
    //     ),
    //     label = "cursorAlpha"
    // )

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // DOCUNOTE-86 Stage 5: 프레임 시작 기록
                performanceMonitor.recordFrame()

                // 조건부 렌더링: cursorPosition이 null이면 스킵
                if (cursorPosition != null) {
                    // DOCUNOTE-101 Stage 20: 좌표 변환 수정
                    // calculateCursorRect()는 zoomLevel=1.0 고정으로 Content 좌표 반환
                    // transformState.contentToScreen()으로 Screen 좌표 변환 필수

                    // DOCUNOTE-86 Stage 1: PositionCalculator.calculateCursorRect() 통합
                    // Content 좌표로 커서 영역 계산
                    val contentCursorRect = positionCalculator.calculateCursorRect(cursorPosition)

                    // DOCUNOTE-101 Stage 20: Content -> Screen 좌표 변환
                    val (screenLeft, screenTop) = transformState.contentToScreen(
                        contentCursorRect.left, contentCursorRect.top
                    )
                    val (_, screenBottom) = transformState.contentToScreen(
                        contentCursorRect.left, contentCursorRect.bottom
                    )

                    // DOCUNOTE-88 Stage 23: 빈 단락 선택 시각적 피드백
                    val paragraph = cursorPosition.paragraph

                    // DOCUNOTE-90: 가설 C 검증 - Compose recomposition 시점의 paragraph.runs 상태
                    if (com.starpiece.docunote.BuildConfig.DEBUG) {
                        android.util.Log.d("CURSOR_LAYER", "[Render] paragraph.id=${paragraph.id}, runs=${paragraph.runs.map { it.text }}, runs.size=${paragraph.runs.size}, isEmpty=${paragraph.isEmpty()}")
                        android.util.Log.d("CURSOR_LAYER", "[Transform] content=(${contentCursorRect.left}, ${contentCursorRect.top}) -> screen=($screenLeft, $screenTop), scale=${transformState.scale}")
                    }

                    val isEmptyParagraph = paragraph.isEmpty()

                    if (isEmptyParagraph) {
                        // 빈 단락: 얇은 선택 영역 표시 (반투명 파란색)
                        if (BuildConfig.DEBUG) {
                            android.util.Log.d(
                                "CursorLayer",
                                "[Stage 23] Empty paragraph cursor, drawing indicator for paragraph=${paragraph.id}"
                            )
                        }

                        // DOCUNOTE-146 Stage 11 (D14 + UDQ-4): Cursor indicator 너비 SSoT 사용.
                        val indicatorWidth = CURSOR_INDICATOR_WIDTH_DP.toPx()
                        drawRect(
                            color = Color.Blue.copy(alpha = 0.3f * alpha), // 애니메이션 적용
                            topLeft = Offset(screenLeft, screenTop),
                            size = androidx.compose.ui.geometry.Size(
                                width = indicatorWidth,
                                height = screenBottom - screenTop
                            )
                        )
                    } else {
                        // 일반 커서: 깜빡이는 검은색 세로선 (CURSOR_INDICATOR_WIDTH_DP 굵기)
                        // DOCUNOTE-146 Stage 11 (D14 + UDQ-4): Cursor indicator 너비 SSoT 사용.
                        drawLine(
                            color = Color.Black.copy(alpha = alpha),
                            start = Offset(screenLeft, screenTop),
                            end = Offset(screenLeft, screenBottom),
                            strokeWidth = CURSOR_INDICATOR_WIDTH_DP.toPx()
                        )
                    }
                }

                // DOCUNOTE-86 Stage 5: FPS 통계 로그 (DEBUG 빌드에서만)
                if (BuildConfig.DEBUG) {
                    performanceMonitor.logStats(enableWarning = true)
                }
            }
    )

    // Recomposition 추적 (디버깅용)
    SideEffect {
        if (BuildConfig.DEBUG) {
            // DOCUNOTE-101 Stage 20: 좌표 변환 정보 포함
            val contentCursorRect = if (cursorPosition != null) {
                positionCalculator.calculateCursorRect(cursorPosition)
            } else {
                null
            }

            val screenCoords = if (contentCursorRect != null) {
                val (screenLeft, screenTop) = transformState.contentToScreen(
                    contentCursorRect.left, contentCursorRect.top
                )
                val (_, screenBottom) = transformState.contentToScreen(
                    contentCursorRect.left, contentCursorRect.bottom
                )
                Triple(screenLeft, screenTop, screenBottom)
            } else {
                null
            }

            android.util.Log.d("CursorDebug", """
                ===== CursorLayer SideEffect =====
                cursorPosition: $cursorPosition
                cursorPosition.run: ${cursorPosition?.run}
                contentRect: left=${contentCursorRect?.left}, top=${contentCursorRect?.top},
                           width=${contentCursorRect?.width}, height=${contentCursorRect?.height}
                screenCoords: left=${screenCoords?.first}, top=${screenCoords?.second}, bottom=${screenCoords?.third}
                transformState: scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})
                visible: ${contentCursorRect != null && contentCursorRect.height > 0}
                alpha: $alpha
                ===================================
            """.trimIndent())
        }
    }
}
