package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.model.ImageStyle

/**
 * insert 탭 Image 스타일 패널 emit 의 라우팅 대상.
 *
 * - SELECTED_ELEMENT : 이미지가 선택됨 → ImageViewModel.updateSelectedImageStyle 위임
 *                      (ReplaceOverlay 단일 dispatch — 선택 element 의 style 교체).
 * - NONE             : 이미지 선택 없음 → 적용 대상 없음 (drop). Image 는 다음-그리기
 *                      스타일 상태가 없으므로 Shape 의 NEXT_DRAW 등가물이 존재하지 않는다 —
 *                      패널의 Image 섹션 자체가 비선택 시 노출되지 않아 정상 흐름에서
 *                      도달하지 않는 방어 분기다 (emit↔deselect race 방어).
 */
enum class ImageStyleTarget { SELECTED_ELEMENT, NONE }

/** Image 스타일 emit 의 라우팅 대상 판정 — Compose 무의존 순수 함수. */
fun resolveImageStyleTarget(
    selectedImageElement: ImageElement?
): ImageStyleTarget =
    if (selectedImageElement != null) ImageStyleTarget.SELECTED_ELEMENT
    else ImageStyleTarget.NONE

/**
 * 패널 표시값 + with* builder base 로 쓸 Image 스타일 derive.
 *
 * non-null = Image 선택 중 (InsertTab 의 Image 스타일 섹션 전환 게이트를 겸한다),
 * null = Image 비선택 (패널은 Shape 섹션 표시).
 */
fun resolvePanelImageStyle(
    selectedImageElement: ImageElement?
): ImageStyle? = selectedImageElement?.style
