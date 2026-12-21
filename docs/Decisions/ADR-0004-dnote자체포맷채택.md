# ADR-0004: 자체 `.dnote` 포맷 채택 (.docx 호환 폐기)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 의 확장자 · vendor MIME — [ADR-0312](ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) 로 부분 대체) |
| 결정일 | 2026-04-26 |
| 이슈 | DOCUNOTE-120 |
| 관련 모듈 | Document Management, Library, Export |
| 대체 | — |

## Context

Docunote 는 원래 ISO/IEC 29500 (.docx) 완전 준수를 목표로 한 이슈(DOCUNOTE-24)를 갖고 있었다. 이 방향은 **같은 날 26분 만에 역전됐다**.

- 2026-04-26 **19:52** — DOCUNOTE-24 의 도메인 모델 ↔ OOXML 호환성 조사가 결론을 낸다: "현재 도메인 모델을 거의 그대로 두고 **.docx 직렬화 계층만 추가하는 것이 바람직**"(`:403`). 즉 .docx 호환 유지가 권고안이었다.
- 2026-04-26 **20:18** — 26분 뒤, 독자 파일 형식 `.dnote` 를 정의하는 DOCUNOTE-120 (Epic) 의 코드베이스 조사가 시작된다.

두 문서는 서로를 언급하지 않는다. 최신 문서만 읽으면 이 전환이 존재했다는 사실 자체가 보이지 않으며, 현행 dnote Spec 에는 `| Docunote ↔ MS Word/.docx | X |` 한 줄만 남아 결과만 있고 이유가 없다.

## Decision Drivers

- 자유 손글씨 레이어와 결정론적 시각 일관성은 WordprocessingML 스키마로 표현되지 않는다
- ISO/IEC 29500 완전 준수 비용이 노트 앱이 얻는 가치 대비 과도하다
- 앱 정체성 — 향후 기능 확장(수식·표·차트)의 스키마 자유도

## Considered Options

- A: .docx (ISO/IEC 29500) 호환 유지 + 도메인 모델은 그대로 두고 직렬화 계층만 추가 — DOCUNOTE-24 조사의 권고안
- B: 자체 ZIP 컨테이너 `.dnote` (mimetype + manifest.json + document.json + media/)

## Decision Outcome

채택: **B — 자체 `.dnote` 포맷**. vendor MIME `application/vnd.docunote.document+zip`, atomic write(tmp → 최종 위치) + SHA-256 체크섬, `ignoreUnknownKeys` 기반 Loose 호환(Major 일치 시).

## Consequences

- (+) 손글씨·도형·이미지·페이지 오버레이를 스키마 타협 없이 표현한다
- (+) 포맷 진화가 앱 내부 결정으로 닫힌다 (외부 표준 개정에 종속되지 않음)
- (−) .docx 상호운용을 잃는다 — PDF Export 가 유일한 외부 배포 경로다
- (−) 폐기된 .docx 서술이 구세대 HLD 다수에 잔존해 능동적 오정보가 됐다 (Master HLD 가 .docx 폐기를 선언했으나 모듈 HLD 에 전파되지 않음)

## 근거 기록

- Worklog(역전 전, .docx 유지 권고): [/Worklogs/Archive/202604/26/195216-DOCUNOTE-24-design-architect-도메인모델OOXML호환성조사](https://starpiecenet.atlassian.net/browse/DOCUNOTE-24) `:403`
- Worklog(역전 후, .dnote 조사): [/Worklogs/Archive/202604/26/201834-DOCUNOTE-120-design-architect-dnote파일형식조사](https://starpiecenet.atlassian.net/browse/DOCUNOTE-120)
- 역전 이력·근거 소멸 실측: [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측](https://starpiecenet.atlassian.net/browse/DOCUNOTE-232) P2·P3
- `.claude/tech-stack.md` Decision Log #4 (워크스페이스 저장소)
