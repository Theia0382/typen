package com.starpiece.docunote.domain.image.model

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * 이미지 원본의 인코딩 바이트(PNG / JPEG / WebP) — 읽기 전용.
 *
 * 생성할 때 받은 배열을 복사하지 않고 넘겨받으며, 그 배열을 밖으로 내보내지 않는다. 읽기는
 * [openStream] · [writeTo] 로만 한다. 문서 값(현재 문서 · Undo/redo 스냅샷 · 진행 중인 저장 ·
 * 렌더)이 같은 인스턴스를 공유하므로, 내보내지 않는 것이 공유 바이트의 변이를 막는 유일한 방벽이다.
 *
 * 수명은 이 인스턴스를 쥔 값의 도달성과 같다 — 어떤 문서 값도 이 바이트를 가진 [ImageMedia] 를 쥐지
 * 않으면 다음 GC 에서 해제된다.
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

/**
 * 이미지 element 가 가리키는 미디어 — `.dnote` media 항목 이름(참조 키)과 그 원본 바이트.
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement] 가 이 값을 가진다. 그래서 이미지
 * 바이트는 문서 값을 타고 다니며, 저장 · 렌더는 자기가 쥔 문서 값에서 바이트를 읽는다. wire 에는
 * [referenceKey] 문자열만 실리고 바이트는 같은 컨테이너의 media 항목으로 따로 실린다
 * (`.dnote` 형식 Spec §6.6.4 · §7).
 *
 * 같은 컨테이너에서 읽은 같은 참조 키의 element 들은 한 인스턴스를 공유한다. `equals` 를 재정의하지
 * 않는다(정체성).
 *
 * @property referenceKey `.dnote` media 항목 이름 (`media/img-{uuid}.{ext}`).
 * @property bytes 원본 인코딩 바이트.
 */
class ImageMedia(val referenceKey: String, val bytes: MediaBytes)
