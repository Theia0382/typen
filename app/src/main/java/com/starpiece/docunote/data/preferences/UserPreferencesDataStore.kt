package com.starpiece.docunote.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 사용자 설정 파일의 `filesDir` 기준 상대 경로 — `filesDir/library/` 밖, 문서 저장 경계 밖의
 * 앱 전역 설정 파일이다. 이 값이 그 경로의 유일한 정의처다.
 */
internal const val USER_PREFERENCES_RELATIVE_PATH = "datastore/user_preferences.json"

/**
 * 사용자 설정 [DataStore] 를 만든다. 같은 파일에 동시에 활성인 인스턴스는 하나뿐이어야 한다 —
 * 같은 [filesDir] 로 다시 만든 인스턴스는 앞 인스턴스의 [scope] 가 취소된 뒤에만 그 파일을 읽고
 * 쓸 수 있고, 그 전에 읽거나 쓰면 DataStore 자체가 `IllegalStateException` 을 던진다.
 *
 * Koin 없이도 호출할 수 있는 테스트 진입점이다(임시 디렉터리를 [filesDir] 로 넘기면 그대로
 * 동작).
 *
 * @param filesDir 앱 전용 내부 저장소 루트. [USER_PREFERENCES_RELATIVE_PATH] 를 그 아래에서
 * 해석한다.
 * @param json 레코드 직렬화에 쓰는 `Json` — 호출자가 주입한다(재사용 원칙).
 * @param scope DataStore 의 읽기·쓰기 실행 스코프이자 파일 연결의 수명. 이 스코프가 취소돼야
 * 연결이 닫혀 같은 파일을 새 인스턴스가 열 수 있다.
 */
fun createUserPreferencesDataStore(
    filesDir: File,
    json: Json,
    scope: CoroutineScope,
): DataStore<UserPreferencesRecord> {
    return DataStoreFactory.create(
        serializer = UserPreferencesSerializer(json),
        corruptionHandler = ReplaceFileCorruptionHandler { UserPreferencesRecord() },
        scope = scope,
    ) {
        File(filesDir, USER_PREFERENCES_RELATIVE_PATH)
    }
}
