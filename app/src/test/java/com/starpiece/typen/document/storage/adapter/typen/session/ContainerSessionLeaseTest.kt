package com.starpiece.typen.document.storage.adapter.typen.session

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.TypenV3Entries
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/**
 * 컨테이너 핸들 대여 — 대여 중에는 닫기 요청이 와도 핸들이 열려 있고, 마지막 대여가 끝날 때 닫힌다. 닫기 요청 뒤의 대여는
 * 거절된다.
 */
class ContainerSessionLeaseTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val fixture = SessionFixture.create()

    private fun session(): ContainerSession =
        fixture.open(fixture.write(temp.newFile("a.typen"), byteArrayOf(4, 5)), retainLoaded = true).containerForTest!!

    private val pageA get() = TypenV3Entries().pageStrokes(fixture.pageA.id)

    @Test
    fun leasedHandle_staysOpenAfterClose_untilTheLeaseEnds() {
        val session = session()
        val lease = session.lease()

        session.close()

        assertThat(session.readEntryVerified(pageA)).isNotEmpty()
        lease.close()
        assertThrows(IOException::class.java) { session.readEntryVerified(pageA) }
    }

    @Test
    fun withoutALease_closeEndsReads() {
        val session = session()

        session.close()

        assertThrows(IOException::class.java) { session.readEntryVerified(pageA) }
    }

    @Test
    fun leaseAfterClose_isRefused() {
        val session = session()

        session.close()

        assertThrows(IOException::class.java) { session.lease() }
    }

    @Test
    fun closingALeaseTwice_countsOnce() {
        val session = session()
        val first = session.lease()
        val second = session.lease()

        first.close()
        first.close()
        session.close()

        // 둘째 대여가 남아 있으므로 아직 열려 있다.
        assertThat(session.readEntryVerified(pageA)).isNotEmpty()
        second.close()
        assertThrows(IOException::class.java) { session.readEntryVerified(pageA) }
    }
}
