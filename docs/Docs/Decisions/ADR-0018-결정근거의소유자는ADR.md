# ADR-0018: 결정 근거(rationale)의 소유자는 ADR — Spec 은 "관련 ADR" 링크 절만 보유

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-08-09 |
| 이슈 | DOCUNOTE-232 |
| 관련 모듈 | 문서 체계 |
| 대체 | — |

## Context

Spec 문서에는 "자기 완결적으로 현재 상태만 서술하고 메타 표현(이슈 키·변경 이력·'~에서 결정' 등)을 두지 않는다"는 규약이 있다. 이 규약은 Spec 을 깨끗하게 유지했지만 **측정된 부작용**을 낳았다 — 결정 근거가 개정을 거치며 소멸했다.

dnote Spec 계보의 실측:

| 버전 | 채택 근거 | ROI 논거 | Related Issues |
|---|---|---|---|
| v1.0 / v1.1 | 있음 | 있음 | 있음 |
| v2.0 ~ v2.2 | **소멸** | **소멸** | 있음 |
| v2.3 ~ 현행판 | **소멸** | **소멸** | **소멸** |

현행판에 남은 것은 `| Docunote ↔ MS Word/.docx | X |` 한 줄이다 — 결과만 있고 이유가 없다. `.docx` 호환을 왜 폐기했는지(ADR-0004)는 Spec 어디에도 없고 Worklog 고고학으로만 도달 가능했다.

즉 "왜"를 담을 자리가 **설계상 존재하지 않았다**. 규약을 완화하면 Spec 이 다시 변경 이력 문서가 되고, 그대로 두면 근거가 계속 소멸한다.

## Decision Drivers

- Spec 의 메타 표현 금지 규약은 유지 가치가 있다 (현행성·자기 완결성)
- 결정 근거는 소멸하면 재구성 비용이 극단적으로 비싸다 (Worklog 고고학)
- 한 지식은 한 소유자만 가져야 한다 (SSoT) — 근거를 Spec 과 ADR 양쪽에 쓰면 둘이 어긋난다

## Considered Options

- A: ADR 이 rationale 을 소유하고, Spec 은 "관련 ADR" 링크 절만 보유
- B: Spec 에 근거 절을 부활 (메타 표현 금지 규약 완화)
- C: 근거를 Worklog 에만 두는 현상 유지

## Decision Outcome

채택: **A**. Spec 템플릿은 필수 절로 **"관련 ADR"** 을 갖되 그 절은 링크와 한 줄 요약만 담는다. 근거 본문·기각 대안·결과는 ADR 이 소유한다. Spec 본문에는 여전히 메타 표현을 두지 않는다.

## Consequences

- (+) 메타 표현 금지 규약과 근거 보존이 양립한다 — 두 요구가 서로 다른 문서에 배치된다
- (+) 근거의 소유자가 하나뿐이라 Spec 개정이 근거를 훼손하지 않는다
- (−) "왜"를 알려면 반드시 두 문서를 열어야 한다
- (−) Spec 의 "관련 ADR" 절이 비면 근거 도달 경로가 끊긴다 — 갱신 트리거 표가 "사용자 확정 결정" 시 ADR 신설·인덱스 행·**관련 모듈 Spec 의 관련 ADR 절**을 함께 갱신하도록 강제한다

## 근거 기록

- Worklog(근거 소멸 실측): [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측) P3
- Worklog(원안 제시): [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-01-문서체계재설계](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-01-문서체계재설계) UDQ-3
- Worklog(사용자 확정): [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-02-확정결정기록](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-02-확정결정기록) §1 (UDQ-3=A)
