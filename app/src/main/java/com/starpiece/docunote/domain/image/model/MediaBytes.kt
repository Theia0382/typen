package com.starpiece.docunote.domain.image.model

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * 이미지 원본의 인코딩 바이트(PNG / JPEG / WebP) — 읽기 전용.
 *
 * 생성할 때 받은 배열을 복사하지 않고 넘겨받으며, 그 배열을 밖으로 내보내지 않는다. 읽기는
 * [openStream] · [writeTo] 로만 한다. 본문 저장소 · 진행 중인 저장 · 렌더가 같은 인스턴스를 공유하므로,
 * 내보내지 않는 것이 공유 바이트의 변이를 막는 유일한 방벽이다.
 *
 * 이미지 원본([com.starpiece.docunote.domain.document.body.MediaBody])의 바이트는 본문 저장소가 그 원본 키로
 * 쥔다 — 키를 쥔 값(문서 값 · Undo/redo 스냅샷 · 진행 중인 저장)이 모두 사라지면 함께 해제된다.
 *
 * `equals` 를 재정의하지 않는다(정체성). 내용 비교는 [contentEquals] 다.
 *
 * @param bytes 인코딩 바이트. 소유권이 이 인스턴스로 넘어온다 — 호출자는 넘긴 뒤 이 배열을 변이하지 않는다.
 */
class MediaBytes(bytes: ByteArray) {

    private val raw: ByteArray = bytes

    /** 바이트 수. */
    val size: Int get() = raw.size

    /** 바이트를 처음부터 읽는 새 스트림 — 복사 없이 같은 배열을 읽는다. */
    fun openStream(): InputStream = ByteArrayInputStream(raw)

    /** 바이트 전체를 [output] 에 쓴다. [output] 은 닫지 않는다. */
    fun writeTo(output: OutputStream) {
        output.write(raw)
    }

    /** [other] 와 바이트 내용이 같은가. */
    fun contentEquals(other: MediaBytes): Boolean = raw.contentEquals(other.raw)
}
