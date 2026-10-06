# ADR-0060: 코드 KDoc 의 Spec 인용 무버전화 (ADR-0016 Decision Outcome 3항 코드 KDoc 부분 대체)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 2항·3항 — [ADR-0065](/Docs/Decisions/ADR-0065-세대표지와Spec버전자칭식별자무버전화) 로 부분 대체) |
| 결정일 | 2026-09-02 |
| 이슈 | DOCUNOTE-234 |
| 관련 모듈 | 전 모듈 (코드 KDoc), 문서 체계 |
| 대체 | — ([ADR-0016](/Docs/Decisions/ADR-0016-설계문서무버전단일파일체제) Decision Outcome 3항 중 **코드 KDoc 의 버전 파일 참조** 부분만 부분 대체 — supersede 아님, Worklog 파손 수용은 유지) |

## Context

[ADR-0016](/Docs/Decisions/ADR-0016-설계문서무버전단일파일체제) 은 설계 문서를 무버전 단일 파일 + git 이력 체제로 전환하면서, 구버전 파일을 동결 사료로 옮기고 "이동으로 깨지는 링크(Worklog · 코드 KDoc 의 버전 파일 참조)는 리라이트 없이 수용한다" 를 부수 확정 3항으로 두었다. 그 수용은 Worklog 에는 타당하다 — Worklog 는 시점 기록이라 당시 링크가 당시 문서를 가리키는 것이 오히려 정확하다. 그러나 코드 KDoc 은 시점 기록이 아니라 **3층 정본**이며, 현재 코드를 읽는 사람이 지금 유효한 명세를 찾아가는 경로다.

재기점 시점 worktree 실측: `@see …-spec-vN.N` 형태의 href 29 occurrence(23 파일), 산문 `spec vN.N` 180(89 파일), 역순 `vN.N spec` 13, `Domain Model vN.N` 3, `Editor vN.N` 14 — 합쳐 96 파일의 주석이 현행에 존재하지 않는 버전을 지목한다. 문서 쪽의 버전 자칭(제목 · 메타 행 · 상호참조 라벨)을 같은 이슈에서 지우면, 코드의 버전 지목은 대응물이 아예 없는 dangling 이 된다. 더 나쁜 사례도 확인됐다 — 식별자 모델의 KDoc 이 유일 범위를 좁은 범위로만 적어, 문서 쪽 오도를 3층에서 복제하고 있었다.

한편 `.dnote` wire 버전 지목(`v2.3`~`v2.6` 계열 44 occurrence)은 문서 버전 자칭이 아니라 파일 형식의 호환성 규약 서술이므로 성격이 다르다.

## Decision Drivers

- 3층 정본의 정확성 — 코드 주석이 존재하지 않는 문서를 가리키면 안 된다.
- 무버전 체제의 완결 — 문서 머리와 코드 인용이 같은 규약을 따른다.
- "작은 위생 정리를 후속 이슈로 이연하지 않는다" 는 운영 원칙.
- 동작 불변 — KDoc 을 소비하는 빌드 도구가 없음을 실측했다(Dokka / KSP / kapt 0).
- 절 번호 보존 — `§N` 은 손대지 않아 오지목 위험을 새로 만들지 않는다.

## Considered Options

- **A**: 코드 무수정 (ADR-0016 3항 유지).
- **B**: 오도를 복제한 파일만 정정한다.
- **C**: B + 버전 자칭 인용 · `@see` 버전 링크 전량 무버전화 (주석 한정 기계 치환).

## Decision Outcome

채택: **C**.

코드 KDoc 의 Spec 인용은 `{모듈} Spec §N` + 무버전 경로만 허용하며, 기존 버전 인용은 주석 라인 어드레싱 치환으로 일괄 무버전화한다. `§N` 절 번호는 손대지 않는다.

테스트의 assertion 메시지 문자열 4행도 명시 화이트리스트로 함께 무버전화한다 — 주석이 아니어서 컴파일 산출물은 바뀌지만 동작과 판정은 불변이며, 이 예외를 두지 않으면 잔여 0 판정이 특례 조항으로 오염된다.

`.dnote` wire 버전 지목은 보존한다. 판별자는 "`reader` / `file` / `wire` / `formatVersion` 문맥이 인접하고 `§` 가 인접하지 않음" 이며, 보존은 치환 전후의 **동수 단언**으로 검증한다(잔여 계산에서 제외만 하면 과잉 치환으로 줄어드는 경로를 막지 못한다).

## Consequences

- (+) 코드가 현행 문서를 지목하고 dangling 이 0 이 된다.
- (+) 3층의 오도 복제(식별자 유일 범위)가 종결된다.
- (−) 코드 KDoc 의 무버전 절 인용이 367 → 538 occurrence 로 늘어, 절 번호 보존 규약(ADR-0016 Consequences)의 부하가 약 1.47배가 된다.
- (−) 버전 표지를 잃은 dangling `§N` 인용은 별도 재지목이 필요하다 — 버전이 붙어 있을 때는 "구버전이라 그렇다" 는 표지가 있었지만 무버전화가 그 표지를 지운다.
- (−) 주석 한정 불변식에 화이트리스트 예외 4행이 생긴다.
- ADR-0016 의 Worklog 링크 파손 수용은 그대로 유효하다 — 이 결정이 대체하는 것은 3항 중 코드 KDoc 부분뿐이다.

## 근거 기록

- Worklog: [Investigation](/Worklogs/2xx/23x/DOCUNOTE-234/Iter01-Investigation-01-legacySpec신템플릿개정조사) §6 D5, [Planning](/Worklogs/2xx/23x/DOCUNOTE-234/Iter01-Planning-01-legacySpec7종신템플릿개정설계) §2.6 · §4 D11
- 코드: worktree `chore/DOCUNOTE-234-legacy-spec-template-revision @ 342c7b4f` 실측 (R1~R6 union 96 파일 · wire 보존 44 occurrence)
