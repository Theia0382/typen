package com.starpiece.typen.document.storage.adapter.typen.testing

import com.starpiece.typen.document.BodyStore
import com.starpiece.typen.document.storage.adapter.typen.session.SessionBodyStore
import java.io.File

/**
 * 직렬화기가 연 문서의 본문 저장소([bodies])가 컨테이너를 어떻게 쥐고 읽는지 테스트가 관측하는 창. 읽기만 한다 — 저장 세션의 구현
 * 타입을 다루는 곳을 이 창 하나로 모은다.
 *
 * @param bodies 문서를 연 쪽이나 [BodyStore.share] 로 얻은 보유
 * @throws IllegalArgumentException 저장 세션의 저장소가 아닐 때(메모리 저장소 등)
 */
class SessionProbe(bodies: BodyStore) {

    private val store = requireNotNull(bodies as? SessionBodyStore) { "저장 세션의 본문 저장소가 아니다: ${bodies.javaClass.name}" }

    /** 지금 쥔 컨테이너의 정체 — 같은 컨테이너를 계속 쥐는지 견줄 때만 쓴다. 모든 보유가 닫혔으면 null. */
    val container: Any? get() = store.containerForTest

    /** 컨테이너가 열려 있는가 — 모든 보유가 닫히면 false. */
    val isOpen: Boolean get() = container != null

    /** 지금 쥔 컨테이너의 파일 — 모든 보유가 닫혔으면 null. */
    val file: File? get() = store.containerForTest?.file

    /** 지금 쥔 컨테이너를 연 뒤 원본 항목을 읽은 횟수. */
    val entryReads: Int get() = checkNotNull(store.containerForTest) { "컨테이너가 닫혔다" }.entryReads.get()
}
