# ADR-0312: 제품 이름 Typen 과 패키지 · 파일 형식 식별자 변경

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-12-21 |
| 이슈 | — (GitHub 이전 전 공개 준비 작업) |
| 관련 모듈 | 전 모듈(패키지), Document Management, Library, Export, Formula |
| 대체 | [ADR-0004](ADR-0004-dnote자체포맷채택.md) 의 Decision Outcome 확장자 · vendor MIME 부분 대체, [ADR-0275](ADR-0275-번들서드파티고지의정본은APK자산LICENSEtxt하나이고앱화면은그전문을보인다.md) 의 Decision Outcome 루트 `LICENSE.md` 부분 대체 |

## Context

앱 이름 "Docunote" 는 같은 문서 · 메모 영역의 다른 제품과 겹친다. 덴마크 IntraNote 가 "DocuNote" 를 덴마크에 제42류(2005 등록)로, "DocuNote Safebox" 를 영국 등에 제9 · 42류(2019 등록)로 상표 보유하고, Google Play 에도 같은 이름의 문서 관리 앱이 있다. 저장소를 공개하고 Play 에 출시하기 전에 이름을 바꾸기로 했고, 새 이름은 **Typen**(Type + Pen, 한국어 표기 "타이픈")이다 — WIPO Global Brand Database 에 "Typen" 단독 상표가 없고 Play 에 같은 이름의 앱이 없다.

이전 이름은 사용자에게 보이는 곳(앱 이름 · 문서) 밖에도 패키지 · applicationId(`com.starpiece.docunote`), 파일 형식(확장자 `.dnote`, 형식 식별자 `"dnote"`, vendor MIME `application/vnd.docunote.*`), 수식 엔진 크레이트(`docunote-formula`), Spec 파일 이름(`docunote-*-spec.md`)에 들어 있다. 앱은 아직 배포 전이라 기존 사용자 · 기존 문서가 없다. 저장소 공개와 함께 코드 저장소 루트의 `LICENSE.md`(앱 자체 라이선스와 서드파티 고지 정본 안내)도 정리 대상이 됐다.

## Decision Drivers

- 상표 충돌 회피 — 공개 · 출시 전에 바꿔야 비용이 가장 작다
- 이름의 일관성 — 사용자에게 보이는 이름과 내부 식별자 · 파일 형식이 같은 이름을 가리킨다
- 호환 부담 없음 — 기존 사용자 · 기존 파일이 없어 옛 식별자를 받아 줄 경로가 필요 없다

## Considered Options

- **A. 사용자에게 보이는 이름만** — 앱 이름 · 문서 · 저장소 이름. 패키지 · 파일 형식 · 크레이트는 그대로
- **B. A + 코드 식별자** — 패키지 · applicationId · 크레이트 · Spec 파일 이름까지. 파일 형식은 그대로
- **C. B + 파일 형식** — 확장자 · 형식 식별자 · vendor MIME 까지

## Decision Outcome

채택: **C**.

- 패키지 · namespace · applicationId: `com.starpiece.typen` (측정 모듈 `com.starpiece.typen.macrobenchmark`)
- 파일 형식: 확장자 `.typen`, 형식 식별자(`manifest.json` 의 `format`) `"typen"`, vendor MIME `application/vnd.typen.document+zip` · 획 `application/vnd.typen.strokes` · 획 LOD `application/vnd.typen.stroke-lod`. 형식 판 번호(4.1)와 판별 읽기 호환(2.x · 3.x · 4.0 읽기)은 그대로 두고, 형식 식별자 `"dnote"` 와 옛 MIME 은 받지 않는다
- 수식 엔진 크레이트 `typen-formula`(네이티브 라이브러리 `libtypen_formula.so`)
- Spec 파일 이름에서 제품명을 뺀다 — `Specs/{도메인}/{도메인}-spec.md`, 파일 형식 Spec 은 `Specs/file-format/file-format-spec.md`. Spec 제목에도 제품명을 두지 않는다
- ADR 본문 · 동결 사료의 옛 이름은 기록이라 고치지 않는다(링크 경로 · 코드 경로 표기만 정정)
- 코드 저장소 루트 `LICENSE.md` 를 없앤다 — 앱 자체 라이선스는 정하지 않은 채 두고, 서드파티 고지의 정본은 APK 자산 `app/src/main/assets/LICENSE.txt` 그대로다

## Consequences

- (+) 상표가 있는 이름과 겹치지 않는다. 사용자에게 보이는 이름과 파일 형식 · 패키지가 한 이름을 가리킨다
- (+) Spec 파일 이름 · 제목이 제품명에 묶이지 않아 다음 이름 변경에서 문서 경로가 바뀌지 않는다
- (−) applicationId 가 바뀌어 기기에는 별개의 앱으로 설치된다. 이전 이름의 앱으로 만든 문서는 새 앱에서 열리지 않는다(옛 형식 식별자를 받지 않음)
- (−) 시험 · 측정 픽스처를 새 형식으로 다시 만들었다 — 본문 · 획 · 이미지 항목은 같은 바이트이고, `mimetype` 항목과 `manifest.json` 의 형식 식별자 · 부품 형식만 다르다
- (−) 저장소에 앱 자체 라이선스 표시가 없다 — 라이선스를 정할 때까지 공개 저장소의 코드는 저작권법의 기본 보호 아래 있다
- (−) 이 결정 이전의 커밋 · ADR · Worklog 는 옛 이름(Docunote · `.dnote` · `com.starpiece.docunote`)을 쓴다

## 근거 기록

- 이슈: — / commit: c61b27d69 (패키지 · 제품명) · 030d50561 (파일 형식) · 2fb9a33e6 (소스 검사 패턴) · 61ca4bd1f (수식 엔진 크레이트) · d9587b033 (문서 · Spec 파일 이름 · `LICENSE.md` 삭제) · eec3f2c5c (MIME 길이 시험 기대값) · 67b99a673 (Rust 고지 재생성)
