package com.starpiece.docunote.data.document.session

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.body.BodyOrigin
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 편집 세션 저장소에서 원본을 읽기만 하는 호출 — `require` 는 상주로 남기지 않고, 남기지 않는 읽기는 같은 페이지 본문
 * 항목을 연달아 읽을 때 그 항목을 한 번만 읽는다.
 *
 * 원본이 축출된 페이지를 저장(획마다 출처를 묻는다)하거나 Editor 에서 PDF 로 내보낼(획마다 `require`) 때, 읽은 원본이
 * 상주로 쌓이거나 획 수만큼 같은 항목을 다시 읽고 검증하면 안 된다.
 */
class SessionBodyStoreRetentionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val fixture = SessionFixture.create(twoStrokesOnA = true)
    private val mediaBytes = byteArrayOf(1, 2, 3)

    @Test
    fun editSession_require_doesNotKeepTheBody() {
        val store = fixture.open(fixture.write(temp.newFile("a.dnote"), mediaBytes), retainLoaded = true)

        runBlocking {
            store.require(fixture.strokeA)
            store.require(fixture.media)
        }

        assertThat(store.peek(fixture.strokeA)).isNull()
        assertThat(store.peek(fixture.media)).isNull()
    }

    @Test
    fun editSession_load_keepsTheBody() {
        val store = fixture.open(fixture.write(temp.newFile("a.dnote"), mediaBytes), retainLoaded = true)

        runBlocking { store.load(listOf(fixture.strokeA, fixture.media)) }

        assertThat(store.peek(fixture.strokeA)).isNotNull()
        assertThat(store.peek(fixture.media)).isNotNull()
    }

    @Test
    fun editSession_originOfTwoStrokesInOneEntry_readsTheEntryOnce() {
        val store = fixture.open(fixture.write(temp.newFile("a.dnote"), mediaBytes), retainLoaded = true)
        val reads = store.containerForTest!!.entryReads

        val first = store.originOf(fixture.strokeA)
        val second = store.originOf(fixture.strokeA2!!)

        assertThat(first).isInstanceOf(BodyOrigin.Stored::class.java)
        assertThat(second).isInstanceOf(BodyOrigin.Stored::class.java)
        assertThat(reads.get()).isEqualTo(1)
    }

    @Test
    fun editSession_requireTwoStrokesInOneEntry_readsTheEntryOnce_andKeepsNeither() {
        val store = fixture.open(fixture.write(temp.newFile("a.dnote"), mediaBytes), retainLoaded = true)
        val reads = store.containerForTest!!.entryReads

        runBlocking {
            store.require(fixture.strokeA)
            store.require(fixture.strokeA2!!)
        }

        assertThat(reads.get()).isEqualTo(1)
        assertThat(store.peek(fixture.strokeA)).isNull()
        assertThat(store.peek(fixture.strokeA2!!)).isNull()
    }

    @Test
    fun singleOperation_requireTwoStrokesInOneEntry_readsTheEntryOnce() {
        val store = fixture.open(fixture.write(temp.newFile("a.dnote"), mediaBytes), retainLoaded = false)
        val reads = store.containerForTest!!.entryReads

        runBlocking {
            store.require(fixture.strokeA)
            store.require(fixture.strokeA2!!)
        }

        assertThat(reads.get()).isEqualTo(1)
    }
}
