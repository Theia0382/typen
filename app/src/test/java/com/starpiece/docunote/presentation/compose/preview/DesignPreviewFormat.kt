package com.starpiece.docunote.presentation.compose.preview

import java.util.Locale

/**
 * 프리뷰 생성기 전반이 공유하는 부동소수 → CSS 리터럴 포맷 primitive.
 *
 * 항상 [Locale.ROOT] 로 소수점을 고정한다 — 실행 환경의 기본 로케일이 comma-decimal
 * 표기(예: 독일어)여도 emit 은 period-decimal 로 결정론적이다. 생성기별 `px()` 는 스케일
 * 적용 여부(토큰 갤러리는 이미 스케일 파생이 끝난 값, chrome 목업은 `DesignPreviewProfile`
 * 기본점 배율 선행)만 다르므로 포맷 자체는 이 단일 지점에서만 정의한다.
 */
internal fun Double.formatPx(): String = formatDecimal(2) + "px"

/** 부동소수를 [Locale.ROOT] 소수점 고정 CSS `em` 리터럴로 변환합니다. */
internal fun Double.formatEm(): String = formatDecimal(4) + "em"

/**
 * 부동소수를 [Locale.ROOT] 소수점 고정 [digits] 자리 리터럴로 변환합니다(단위 접미사 없음).
 *
 * [formatPx]/[formatEm] 이 위임하는 공용 하부 primitive — `rgba(...)` alpha 값처럼 px/em
 * 접미사가 붙지 않는 수치 emit 도 이 단일 지점을 경유한다(신규 `%.Nf` 직접 사용 금지).
 */
internal fun Double.formatDecimal(digits: Int): String = "%.${digits}f".format(Locale.ROOT, this)

/**
 * 지원 매트릭스 폰트 스케일 값을 body 클래스·CSS 셀렉터·뷰어 버튼 id 가 공유하는 정수 percent
 * 토큰으로 변환합니다(예: 1.08 → 108). [DesignPreviewHtmlGenerator]의 (fs,ds) 블록 셀렉터와
 * [DesignPreviewViewerGenerator]의 뷰어 버튼 id·body 클래스가 이 단일 지점에서 파생해 두 emit
 * 지점의 토큰 표기가 항상 일치한다.
 */
internal fun Double.toFontScaleToken(): Int = Math.round(this * 100).toInt()
