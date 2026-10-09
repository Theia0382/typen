# ADR-0065: 제품·모델 세대 표지와 Spec 버전 자칭 식별자의 무버전화 — wire 세대 표기 보존 (ADR-0060 Decision Outcome 2항·3항 부분 대체)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-02 |
| 이슈 | DOCUNOTE-234 |
| 관련 모듈 | 전 모듈 (코드 KDoc · 테스트 명명), 문서 체계 |
| 대체 | — ([ADR-0060](/Decisions/ADR-0060-코드KDoc의Spec인용무버전화) Decision Outcome **2항·3항** 부분 대체 — supersede 아님. 1항(주석 한정 기계 치환 · `§N` 불변)과 wire 를 보존한다는 원칙 자체는 유지) |

## Context

설계 문서는 무버전 단일 파일 체제이고, 코드 KDoc 의 Spec 인용도 [ADR-0060](/Decisions/ADR-0060-코드KDoc의Spec인용무버전화) 으로 무버전화됐다. 그 결정은 무버전화 범위를 **Spec 버전 자칭 인용**(`spec vN.N` · `@see …-spec-vN.N` 형태)으로 한정했고, 비주석 예외는 테스트 assertion 메시지 4행으로 고정했다. 그 범위 밖에 두 부류가 남았다.

첫째, **제품·모델 세대 표지** — `v0.x 에서는 single permanent flow 모델`, `재설계 v2.0`, `v0.1 sRGB 만 지원` 처럼 문서 버전이 아니라 제품·모델의 세대를 가리키는 주석 11 occurrence(주 5 · 테스트 6). 표지 자체는 Spec 버전 자칭이 아니지만, 그중 일부는 표지가 가리키던 세대 정보를 잃으면 거짓 단정으로 굳거나(현행 모델은 Permanent-scoped TextFlow 이며 PermanentPage 는 1..n 이다 — "보통 1 개" 서술은 새 페이지 삽입 명령으로 반증된다), 현행 Spec 원문과 다른 문장을 축자 인용으로 제시한다(`"v0.x 에서는 위 3 개 필드만 정의합니다"` 는 현행 Domain Model Spec §3.11 의 원문이 아니다). 무버전 체제에서 이런 표지는 "구버전이라 그렇다" 는 면책 표지를 잃고 3층 정본의 오도가 된다.

둘째, **식별자형 버전 자칭** — 테스트 함수명 3건(`` `default policy holds spec v0_3 standard values` `` · `` `LayoutCacheConfig default values match spec v0_3 section 13_2` `` · `` `PSP-1 A4 and A5 must NOT use legacy v0_x EMU` ``). 밑줄 표기(`v0_3`)는 ADR-0060 이 다룬 점 표기 가족 어디에도 속하지 않아 잔여 0 판정을 통과했고, 같은 파일의 assertion 문자열은 이미 무버전화된 상태라 **함수명만 구버전을 자칭하는 비대칭**이 생겼다. 선행 규칙("테스트 함수명은 바꾸지 않는다")은 `.dnote` wire 세대를 이름에 담은 함수명을 지키려는 규칙이지, Spec 버전·제품 세대 자칭까지 보존하라는 규칙이 아니었다.

한편 `.dnote` wire 세대 표기는 파일 형식 호환성 규약의 서술이라 보존 대상이다. ADR-0060 이 세운 판별자("`reader` / `file` / `wire` / `formatVersion` 문맥이 인접하고 `§` 가 인접하지 않음")는 `v[0-9]+\.[0-9x]` 가족 전체 58 중 32 만 포착했다 — 제외 조건으로는 보존을 증명하지 못한다.

## Decision Drivers

- 3층 정본의 정확성 — 세대 표지를 지우는 것으로 끝나면 거짓 단정·허위 인용이 남으므로 사실 정정을 동반해야 한다.
- 무버전 체제의 완결 — 주석과 식별자가 같은 규약을 따른다(assertion 문자열만 예외로 두는 비대칭의 해소).
- `.dnote` wire 세대 표기의 보존 — 호환성 규약의 서술은 버전 자칭이 아니다.
- 동작 불변 — 식별자 개명은 컴파일 산출물을 바꾸지만 pass/fail 은 불변이며 동명 함수가 없다.
- 오라클의 정직성 — 제외 판별자가 아니라 양성 정의 + 동수 단언으로 보존을 증명한다.

## Considered Options

- **A**: 보존 — ADR-0060 의 범위와 선행 함수명 규칙을 그대로 두고, 세대 표지·식별자형 자칭은 Worklog 공시만 한다.
- **B**: 주석의 세대 표지 11 occurrence 만 무버전화(사실 정정 동반), 식별자 3건은 보존한다.
- **C**: B + 식별자형 버전 자칭 3건 개명(비주석 화이트리스트 4행 → 7행).

## Decision Outcome

채택: **C**.

무버전화 대상은 (1) Spec 버전 자칭 인용(ADR-0060 의 범위) (2) 제품·모델 세대 표지 (3) Spec 버전·제품 세대를 자칭하는 식별자 — 주석이든 식별자든 같은 규약을 따른다.

세대 표지를 지울 때는 그 표지가 가리키던 사실을 현행 Spec 용어(`Permanent-scoped TextFlow` · `외부 state 주입`)로 다시 적으며, **폐기된 설계보고서에서만 정의되는 고유 ID**([Archives](/Archives) 소재 문서의 `ESC-1` 류)를 재사용하지 않는다. 살아 있는 이슈 결정의 "옵션 A / 옵션 B" 서술은 이 규범의 대상이 아니다 — 현행 결정의 선택지를 가리키는 정상 서술이며, 규범을 그쪽까지 넓히면 채택 당일 위반이 남는다.

보존 대상은 `.dnote` wire 세대 표기 — 주석 55 occurrence 와 wire 세대를 이름에 담은 테스트 함수 9건이다. 판별은 제외 조건이 아니라 **양성 정의 + 동수 단언**으로 한다: 무버전화 대상은 `v0\.[0-9x]` 가족(같은 줄에 버전 토큰이 2개 나타나는 꼭짓점 필드 접근은 배제) ∪ wire 어휘(`dnote` / `formatVersion` / `wire format`)가 없는 파일의 `v[0-9]+\.[0-9x]` 가족이고, 전체 가족은 치환 전 69 → 후 58(= wire 55 + 꼭짓점 3), wire 함수명은 전후 9 로 불변이어야 한다. stale 한 wire 세대 표기는 삭제가 아니라 현행 세대로 갱신한다 — 삭제는 동수 단언을 깨뜨린다.

비주석 화이트리스트는 assertion 문자열 4행 + 테스트 함수명 3행 = **7행**이며, 그 밖의 비주석 diff 는 0 이어야 한다.

## Consequences

- (+) 주석과 식별자가 같은 무버전 규약을 따르고, 세대 표지가 가리키던 사실이 현행 용어로 정본화된다.
- (+) 보존 판별이 제외 조건에서 양성 정의로 바뀌어 과잉 치환 경로가 동수 단언으로 닫힌다.
- (−) 주석 한정 불변식의 예외가 4행에서 7행으로 늘고, 테스트 함수명 3건의 컴파일 산출물이 바뀐다(pass/fail 불변).
- (−) 선행 "테스트 함수명 변경 금지" 규칙은 "wire 세대 함수명 9건 보존" 으로 좁혀진다 — Spec 버전·제품 세대 자칭 식별자는 규칙 밖이다.
- ADR-0060 의 **1항**(주석 한정 기계 치환 · `§N` 불변 · Worklog 링크 파손 수용 유지)은 그대로 유효하다. 이 결정이 대체하는 것은 **2항의 화이트리스트 범위**(assertion 4행 → assertion 4행 + 테스트 함수명 3행 = 7행)와 **3항의 wire 보존 판별자 형태**(제외 조건 → 양성 정의 + 동수 단언) 둘뿐이며, wire 를 보존한다는 원칙 자체는 유지된다. ADR-0060 의 Decision Outcome 은 무번호 3문단이므로 여기서 "1항 · 2항 · 3항" 은 **문단 순서**를 가리킨다.
- [ADR 인덱스](/Decisions)의 ADR-0060 행 상태 셀에 부분 대체를 부기한다 — ADR-0060 **파일 본문은 무접촉**이며, 불변 원칙의 명시 예외는 인덱스의 상태·대체 표기뿐이다.

## 근거 기록

- Worklog: [Iter01 Implementation Finalize](https://starpiecenet.atlassian.net/browse/DOCUNOTE-234) §6.3 · §8.2, [Iter02 Investigation](https://starpiecenet.atlassian.net/browse/DOCUNOTE-234) §2.6 · §2.7 · §5 · §6, [Iter02 Planning](https://starpiecenet.atlassian.net/browse/DOCUNOTE-234) §2.2
- 코드: worktree `chore/DOCUNOTE-234-legacy-spec-template-revision @ ca88f759` 실측 — 세대 표지 11 · 식별자형 3 · 전체 가족 69 · wire 함수명 9
