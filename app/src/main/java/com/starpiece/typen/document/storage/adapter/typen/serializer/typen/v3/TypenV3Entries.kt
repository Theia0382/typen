package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3

import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
import com.starpiece.typen.document.BodyKey

/**
 * `.typen` 3.x 판(Major 3 · 4)의 항목 이름 — 조립 · 해석의 유일한 자리.
 *
 * | 항목 | 이름 |
 * |---|---|
 * | 페이지 획 원본 | `pages/{pageId}/strokes` |
 * | 페이지 획 LOD | `pages/{pageId}/lod` |
 * | 이미지 원본 | `media/img-{UUID}.{ext}` (2.x 와 같음 — 원본 키 이름. 규칙의 정의 · 발급은 domain 의 `BodyKey.newMedia`) |
 * | 이미지 LOD | `lod/img-{UUID}.{ext}.webp` — media 이름의 파일 부분에 `.webp` 를 붙인다(원래 확장자를 남겨 media 이름과 1:1) |
 */
internal class TypenV3Entries {

    /** 페이지 [pageId] 의 획 원본 항목 이름. */
    fun pageStrokes(pageId: PageId): String = "$PAGES_PREFIX${pageId.raw}$STROKES_SUFFIX"

    /** 페이지 [pageId] 의 획 LOD 항목 이름. */
    fun pageLod(pageId: PageId): String = "$PAGES_PREFIX${pageId.raw}$LOD_SUFFIX"

    /** [name] 이 페이지 획 LOD 항목 이름인가. */
    fun isPageLod(name: String): Boolean = name.startsWith(PAGES_PREFIX) && name.endsWith(LOD_SUFFIX)

    /** [name] 이 이미지 LOD 항목 이름인가. */
    fun isImageLod(name: String): Boolean = name.startsWith(IMAGE_LOD_PREFIX) && name.endsWith(IMAGE_LOD_SUFFIX)

    /**
     * 이미지 원본 [referenceKey](`media/…`)의 LOD 항목 이름.
     *
     * @throws IllegalArgumentException [referenceKey] 가 media 디렉터리 이름이 아닌 경우.
     */
    fun imageLod(referenceKey: String): String {
        require(referenceKey.startsWith(TypenFormat.MEDIA_DIRECTORY_PREFIX)) {
            "image reference key must start with ${TypenFormat.MEDIA_DIRECTORY_PREFIX}: $referenceKey"
        }
        return IMAGE_LOD_PREFIX + referenceKey.removePrefix(TypenFormat.MEDIA_DIRECTORY_PREFIX) + IMAGE_LOD_SUFFIX
    }

    private companion object {
        const val PAGES_PREFIX = "pages/"

        const val STROKES_SUFFIX = "/strokes"

        const val LOD_SUFFIX = "/lod"

        const val IMAGE_LOD_PREFIX = "lod/"

        const val IMAGE_LOD_SUFFIX = ".webp"
    }
}
