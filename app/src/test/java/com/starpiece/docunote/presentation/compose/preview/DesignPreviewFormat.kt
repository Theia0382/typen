package com.starpiece.docunote.presentation.compose.preview

import java.util.Locale

/**
 * 프리뷰 생성기 전반이 공유하는 부동소수 → CSS 리터럴 포맷 primitive.
 *
 * 항상 [Locale.ROOT] 로 소수점을 고정한다 — 실행 환경의 기본 로케일이 comma-decimal
 * 표기(예: 독일어)여도 emit 은 period-decimal 로 결정론적이다. 생성기별 `px()` 는 스케일
 * 적용 여부(토큰 갤러리는 이미 스케일된 값, chrome 목업은 `scaleToPx` 선행)만 다르므로
 * 포맷 자체는 이 단일 지점에서만 정의한다.
 */
internal fun Double.formatPx(): String = "%.2f".format(Locale.ROOT, this) + "px"

/** 부동소수를 [Locale.ROOT] 소수점 고정 CSS `em` 리터럴로 변환합니다. */
internal fun Double.formatEm(): String = "%.4f".format(Locale.ROOT, this) + "em"
