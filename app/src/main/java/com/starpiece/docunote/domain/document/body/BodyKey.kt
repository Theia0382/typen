package com.starpiece.docunote.domain.document.body

import java.util.UUID

/**
 * 원본 본문 하나를 가리키는 키 — 획 · 이미지 element 의 문서 값은 원본 대신 이 키를 가진다.
 *
 * 같음의 근거는 **인스턴스 정체성**이다. `equals` · `hashCode` 를 재정의하지 않는다 — 본문 저장소는 키를 약한
 * 정체성 맵으로 쥐어(키 인스턴스를 쥔 값이 모두 사라지면 원본이 풀린다) 이 성질에 기댄다. 같은 키 인스턴스는 한
 * 저장소 안에서 언제나 같은 원본을 가리키고, 원본이 바뀌면 새 키를 발급한다.
 *
 * 키 인스턴스는 [BodyKeys] 로만 얻는다.
 */
sealed class BodyKey {

    /**
     * `.dnote` 항목 이름 · 로그용 문자열. 같음의 근거가 아니다 — 다른 열기에서 같은 문자열을 가진 키는 다른
     * 원본을 가리킬 수 있다(외부 파일이 같은 항목 이름에 다른 바이트를 실을 수 있다).
     */
    abstract val raw: String

    override fun toString(): String = "${this::class.simpleName}($raw)"
}

/** 획 원본([StrokeBody]) 의 키. */
class StrokeBodyKey internal constructor(override val raw: String) : BodyKey()

/** 이미지 원본([MediaBody]) 의 키 — [raw] 는 `.dnote` media 항목 이름(`media/img-{UUID}.{ext}`)이다. */
class MediaBodyKey internal constructor(override val raw: String) : BodyKey()

/** 본문 키 발급의 유일한 자리. */
object BodyKeys {

    /** 새 획 원본의 키 — `raw` = `stroke-{UUID}`. */
    fun newStroke(): StrokeBodyKey = StrokeBodyKey("stroke-${UUID.randomUUID()}")

    /**
     * 새 이미지 원본의 키 — `raw` = `media/img-{UUID}.{ext}`(`.dnote` 형식 Spec §6.6.4 명명 규칙).
     *
     * 확장자는 [mimeType] 의 포함 판정이다: `jpeg` · `jpg` → `jpg`, `webp` → `webp`, 그 밖 → `png`.
     */
    fun newMedia(mimeType: String): MediaBodyKey {
        val ext = when {
            mimeType.contains("jpeg") || mimeType.contains("jpg") -> "jpg"
            mimeType.contains("webp") -> "webp"
            else -> "png"
        }
        return MediaBodyKey("media/img-${UUID.randomUUID()}.$ext")
    }

    /**
     * 컨테이너를 한 번 읽는 동안 같은 `raw` 를 한 키 인스턴스로 모으는 표 — 같은 이미지를 여러 번 배치한
     * element 들이 키 하나(= 원본 하나)를 공유한다. 읽기 호출의 지역 값으로만 쓴다 — 읽기 사이에 공유하면 다른
     * 열기의 원본이 같은 키로 묶인다.
     */
    fun interner(): BodyKeyInterner = BodyKeyInterner()
}

/** [BodyKeys.interner] 가 만드는 읽기 지역 표. 스레드 안전하지 않다 — 한 읽기 호출 안에서만 쓴다. */
class BodyKeyInterner internal constructor() {

    private val media = HashMap<String, MediaBodyKey>()
    private val strokes = HashMap<String, StrokeBodyKey>()

    /** [raw] 의 키 — 이 표에서 처음 보면 새로 만들고, 다시 보면 같은 인스턴스를 돌려준다. */
    fun media(raw: String): MediaBodyKey = media.getOrPut(raw) { MediaBodyKey(raw) }

    /**
     * 획 원본 키 [raw] 의 키 — 이 표에서 처음 보면 새로 만들고, 다시 보면 같은 인스턴스를 돌려준다. 컨테이너가 파일에
     * 남긴 획 키 이름을 읽을 때 쓴다(앱은 획 키를 획마다 새로 발급하므로 한 컨테이너에서 같은 이름은 한 번만 나온다).
     */
    fun stroke(raw: String): StrokeBodyKey = strokes.getOrPut(raw) { StrokeBodyKey(raw) }
}
