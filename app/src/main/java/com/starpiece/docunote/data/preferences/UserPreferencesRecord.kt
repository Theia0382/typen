package com.starpiece.docunote.data.preferences

import com.starpiece.docunote.data.serializer.PageFlowAxisWire
import com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisPolicy
import com.starpiece.docunote.domain.preferences.RotationSnapPolicy
import kotlinx.serialization.Serializable

/**
 * 사용자 설정 파일(`user_preferences.json`)의 wire 레코드다.
 *
 * 이 문서(.dnote)의 저장 경계 밖에서 앱 전역으로 유지되는 설정을 담는다 — 문서 하나가 아니라
 * 앱 프로세스가 소유하는 값이라는 뜻이다. 후속 설정은 이 레코드에 필드를 추가하는 방식으로
 * 확장한다. 더 새 앱 버전이 필드를 더해 쓴 파일은 [UserPreferencesSerializer] 가 쓰는 `Json` 의
 * `ignoreUnknownKeys` 가 모르는 필드를 무시해 읽히고, 더 오래된 앱 버전이 쓴 파일에 없는 필드는
 * 프로퍼티 기본값으로 채워진다.
 *
 * @property recentColors 최신 사용 우선 RGB 목록(24bit, 알파 없음). 최대 개수는
 * [com.starpiece.docunote.domain.preferences.RecentColorPolicy.CAPACITY] 다.
 * @property defaultPageFlowAxis 앱 기본 페이지 배열 축의 저장 문자열([PageFlowAxisWire]) — 문서별 값이 없는
 *   문서를 여는 축. enum 이 아니라 문자열인 이유와 모르는 값의 처분은 [PageFlowAxisWire] 참조. 기본값은
 *   [DefaultPageFlowAxisPolicy.INITIAL] 의 저장 문자열이다.
 * @property rotationSnapEnabled 도형 · 이미지 회전 스냅이 켜져 있는가. 기본값은 [RotationSnapPolicy.INITIAL] 이다.
 */
@Serializable
data class UserPreferencesRecord(
    val recentColors: List<Int> = emptyList(),
    val defaultPageFlowAxis: String = PageFlowAxisWire.encode(DefaultPageFlowAxisPolicy.INITIAL),
    val rotationSnapEnabled: Boolean = RotationSnapPolicy.INITIAL,
)
