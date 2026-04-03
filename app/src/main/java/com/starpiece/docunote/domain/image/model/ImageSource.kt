package com.starpiece.docunote.domain.image.model

/**
 * 이미지 삽입 소스
 *
 * 이미지가 어디서 삽입되었는지 기록합니다.
 * 직렬화에는 포함하지 않으며, 삽입 흐름에서 UI 분기 용도로만 사용합니다.
 *
 * Phase 1에서는 GALLERY만 지원합니다.
 */
enum class ImageSource {
    /** SAF(Storage Access Framework) 갤러리에서 선택 */
    GALLERY
}
