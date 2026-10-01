package com.starpiece.docunote.presentation.compose.toolbar

import android.graphics.Bitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect

/**
 * 색상 팔레트 스포이드가 색을 고르는 원천 — 효과 없는 문서 그림 한 장.
 *
 * 스포이드에 들어가는 순간의 편집 캔버스 viewport(배율 · 위치)로 문서만 다시 그린 그림이다.
 * 선택 하이라이트 · 핸들 · caret · 되돌림 강조처럼 문서에 저장되지 않는 화면 효과는 렌더
 * 파이프라인 밖의 레이어라 이 그림에 들어가지 않는다 — 사용자가 고르는 색은 "문서에 아무 효과가
 * 없을 때 보이는 색" 이다.
 *
 * 스포이드 모드에서는 문서 제스처가 모두 막혀 viewport 가 움직이지 않으므로, 진입 순간 한 장을
 * 모드 내내 쓴다. 그림은 모드를 나갈 때(고르기 · 취소 · 팔레트 닫힘) [Bitmap.recycle] 한다.
 *
 * 툴바 패키지에 두는 이유: 이 값을 만드는 편집 캔버스(screens)가 툴바를 import 하고, 툴바는
 * screens 를 import 하지 않는 한 방향을 지킨다. 공개 컴포저블(편집 캔버스 · 툴바 탭)의 파라미터
 * 타입으로 쓰이므로 가시성은 public 이다.
 *
 * @property bitmap viewport 크기의 ARGB_8888 그림. 페이지 밖은 투명이다.
 * @property originOnScreen [bitmap] 의 `(0, 0)` 화소가 놓이는 화면 좌표 — 편집 캔버스 viewport 의
 *   화면 좌상단.
 * @property pickableRects [bitmap] 좌표계의 고를 영역 — 가시 페이지 사각형을 안쪽으로 정수화해
 *   viewport 와 교집합한 것. 영역 안 화소는 모두 불투명(용지 위)이다.
 */
class DocumentColorSnapshot(
    val bitmap: Bitmap,
    val originOnScreen: IntOffset,
    val pickableRects: List<IntRect>
)
