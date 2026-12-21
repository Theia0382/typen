package com.starpiece.typen.data.preferences

import androidx.datastore.core.DataStore
import com.starpiece.typen.data.serializer.PageFlowAxisWire
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.preferences.DefaultPageFlowAxisPolicy
import com.starpiece.typen.domain.preferences.DefaultPageFlowAxisRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * [DefaultPageFlowAxisRepository] 를 typed [DataStore] 위에 구현한다 — 레코드의 문자열 필드
 * [UserPreferencesRecord.defaultPageFlowAxis] 를 [PageFlowAxisWire] 로 사상하며, 모르는 값은 [DefaultPageFlowAxisPolicy.INITIAL] 로 읽는다.
 */
class DataStoreDefaultPageFlowAxisRepository(
    private val dataStore: DataStore<UserPreferencesRecord>,
) : DefaultPageFlowAxisRepository {

    override val defaultAxis: Flow<PageFlowAxis> =
        dataStore.data
            .map { PageFlowAxisWire.decode(it.defaultPageFlowAxis) ?: DefaultPageFlowAxisPolicy.INITIAL }
            .distinctUntilChanged()

    override suspend fun set(axis: PageFlowAxis) {
        dataStore.updateData { current -> current.copy(defaultPageFlowAxis = PageFlowAxisWire.encode(axis)) }
    }
}
