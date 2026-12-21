# Android 협업 규칙

[저장소 소개](../../README.md) · [개발 환경과 검사 명령](android-setup.md) · [팀 공통 규칙](https://github.com/LGCNS-FINALPROJECT-TEAM2/.github/blob/main/AGENTS.md) · [공통 PR 양식](https://github.com/LGCNS-FINALPROJECT-TEAM2/.github/blob/main/.github/pull_request_template.md)

이 문서는 Android 작업 브랜치에서 리뷰와 병합까지의 절차를 설명한다. 팀 규칙의 원본은 공통 저장소에, 업무·요구사항·결정의 원본은 [워크스페이스](https://team-workspace-phi.vercel.app/outputs/analysis)에 둔다.

## 1. 업무 하나를 작은 PR 하나로 나누기

팀 규칙에 따라 한 PR은 WBS 업무 한 건에 연결하고 리뷰어가 30분 안에 살펴볼 크기로 나눈다. 기능과 관련 없는 정리나 버전 변경은 별도 업무로 분리한다. 작업을 시작할 때 WBS 번호, GitHub 이슈, 완료 기준을 확인한다.

Android는 기능별 브랜치를 만들어 기본적으로 `main`에 PR을 보낸다. 현재 공통 통합 브랜치로 `develop`을 쓰지 않는다. 아래는 첫 작업을 처음 시작할 때의 예시다. 이미 브랜치가 있으면 다시 만들지 않는다.

[공통 검사 #7](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/pull/7) 반영 후 신규 코드 작업에는 발급된 네 단계 작업 번호를 쓴다. 예를 들어 작업 번호가 `3.7.1.3`이면 브랜치는 `feat/3.7.1.3-home`, 제목은 `[3.7.1.3] 홈 화면 구현` 형식이다. 별도 검토가 필요한 하위 작업은 `3.7.1.3-1`처럼 쓴다. 기존 두세 단계 번호도 허용한다. 첫 PR #4는 3.7.1 브랜치를 유지하며 [3.7.1.3](https://team-workspace-phi.vercel.app/issues/TEAM-542)에서 검증한다.

```bash
git status -sb
git fetch origin
git switch -c feat/3.7.1-android-bootstrap origin/main
```

| 항목 | 규칙 | 첫 PR 예시 |
|---|---|---|
| 브랜치 | `종류/WBS번호-영문-설명`. 설명은 영문 소문자, 숫자, 하이픈 | `feat/3.7.1-android-bootstrap` |
| 커밋 | `[머리말]_WBS번호/작업명` 다음 줄에 변경 내용 | `[Add]_3.7.1/AndroidProject` |
| PR 제목 | `[WBS번호] 한 줄 설명` | `[3.7.1] Android 앱 골격과 모듈 책임 문서 및 빌드 CI 구성` |
| PR 본문 | 해당 GitHub 이슈와 연결하고 검증 결과를 남긴다. | `Closes #3` |

브랜치 종류는 `feat`, `fix`, `refactor`, `docs`, `test`, `chore`다. 커밋 머리말은 `Add`, `Fix`, `Refactor`, `Docs`를 쓴다.

```text
[Docs]_3.7.1/DevelopmentGuide
- Android 개발 환경과 PR 검증 절차를 문서화
```

선행 PR의 코드가 꼭 필요하면 해당 브랜치를 임시 대상으로 지정하고 본문에 선행 PR 링크와 병합 순서를 적는다. 선행 PR을 squash로 병합한 뒤에는 후속 변경만 남았는지 확인하고 대상을 `main`으로 조정한다. 대상 변경만으로 Android CI가 다시 실행된다고 가정하지 않는다.

### 공통 코드를 함께 바꿀 때

1. 작업 전에 [소스 위치와 시작 규칙](../architecture/android-overview.md#일반-앱과-시험-앱을-연결하는-기준)을 확인한다. 같은 파일을 바꾸는 열린 PR이 있으면 작업별 편집 담당과 반영 순서를 먼저 맞춘다. 담당자와 일정은 WBS를 따른다.
2. 한쪽이 다른 쪽의 함수를 호출하면 입력 예시, 기대 결과, 실패·취소 시 동작을 같이 남긴다. 공통 자료형을 바꾸는 쪽은 호출하는 코드와 시험에 미치는 영향을 확인한다.
3. 시험 빌드가 추가된 뒤 공통 코드를 바꾸면 일반 Debug와 Probe를 각각 빌드하고 공통 시험과 시험 전용 결과를 구분한다. 같은 시험을 두 번 집계하지 않는다. 시작점·권한·빌드 설정이 바뀌면 일반 배포본에 시험 도구가 들어가지 않는지도 확인한다.

## 2. 커밋과 리뷰 요청

1. [로컬 검사](android-setup.md)를 실행한다. 빌드·단위 테스트·Lint 결과와 아직 확인하지 못한 기기 조건을 구분한다.
2. 변경한 파일만 선택해 스테이징하고 `git diff --cached --check`와 `git diff --cached`를 확인한다. 새 Wrapper를 등록할 때는 `git ls-files --stage gradlew`에서 `100755`를 확인한다. Windows에서 권한만 빠졌다면 스테이징한 뒤 `git update-index --chmod=+x gradlew`를 실행한다.
3. 개인 SDK 경로, 키·토큰, 실제 개인정보, 기기 로그와 APK를 커밋하지 않는다. 가상 데이터로 검사한다. [팀 커밋 훅 안내](https://github.com/LGCNS-FINALPROJECT-TEAM2/.github/blob/main/README.md)를 확인하고 설정 파일이 없으면 공통 Harness 담당자에게 적용 상태를 확인한다. 훅을 건너뛰거나 강제 Push하지 않는다.
4. 기술이나 라이브러리를 추가할 때는 선택 이유와 검토한 대안을 [기술 결정 기록](../adr/ADR-001-android-bootstrap.md)과 같은 형식으로 해당 PR에 포함한다.
5. 작업 브랜치를 Push하고 PR을 작성한다. 명세 검토나 실기기 확인이 남아 있다면 Draft로 열고 남은 확인 항목을 적는다. 직접 읽고 설명할 수 있는 변경만 리뷰를 요청한다.

**첫 PR의 병합 전 확인**. [3.7.1.3](https://team-workspace-phi.vercel.app/issues/TEAM-542)에서 확정본이 [화면 명세](https://team-workspace-phi.vercel.app/issues/TEAM-726)와 기능 명세에 반영됐는지 확인한다. [홈 비교](../architecture/android-overview.md#개발용-홈과-서비스-홈)와 [계약 대조표](../architecture/module-responsibilities.md#계약-병합-전-대조표)를 다시 읽고 바뀐 항목을 수정한다. [백엔드 #10 리뷰](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/10#pullrequestreview-6342933361)의 답변, 병합된 계약, 후속 제안을 구분한다. 최신 빌드의 실기기 확인과 검사가 남아 있으면 초안을 유지한다.

## 3. 자동 검사 결과 읽기

| 검사 | 실행 시점 | 확인할 내용 |
|---|---|---|
| [공통 Harness](../../.github/workflows/harness.yml) | 모든 대상의 PR 생성·수정·커밋 추가·재오픈, `main` Push | `secrets`는 비밀값을 검사한다. PR의 `names`는 브랜치와 제목을 검사한다. 이슈 연결 누락과 `docs-style`은 경고를 확인한다. |
| [Android CI](../../.github/workflows/android-ci.yml) | 모든 대상의 PR 생성·커밋 추가·재오픈·리뷰 준비 전환, `main` Push, 수동 실행 | `android-check`에서 Wrapper, Debug APK, 단위 테스트와 Lint를 확인한다. 같은 PR의 이전 실행은 취소한다. |

Draft PR도 검사한다. 새 커밋 없이 제목이나 본문만 편집하면 Android CI는 실행되지 않는다. 기능 브랜치를 Push해도 열린 PR이 없으면 자동 실행되지 않는다.

Actions 실행 요약에서 APK 생성, 실제 실행한 테스트 수와 실패 수, Lint 오류·경고를 읽는다. 테스트가 없거나 전부 건너뛰었을 때, 보고서가 없을 때, 빌드·테스트·Lint가 실패할 때는 원인을 고치고 다시 실행한다. 실패 시 생성된 보고서는 `android-check-reports`에 7일간 보관한다. APK는 업로드하지 않는다.

## 4. 최신 main 반영과 병합

작업 내용을 커밋한 뒤 현재 작업 브랜치에서 최신 기준을 확인한다.

```bash
git status -sb
git fetch origin
git log --oneline HEAD..origin/main
```

빠진 변경이 있으면 작업 브랜치에서 `git merge origin/main`으로 반영한다. 충돌을 해결하고 로컬 검사를 다시 실행한 뒤 작업 브랜치에 Push한다. 마지막 커밋의 검사 결과와 리뷰 승인을 확인한다.

- [main 보호 규칙](https://github.com/LGCNS-FINALPROJECT-TEAM2/.github/blob/main/ruleset-main.json)에 따라 직접 Push하지 않는다. 최신 `main`을 반영하고 미해결 리뷰 대화를 모두 처리한다.
- 마지막 변경을 올린 사람 외에 최소 1명이 승인해야 한다. 변경을 추가하면 기존 승인이 무효화되므로 다시 승인을 받는다.
- 2026-12-16 기준 GitHub 보호 설정의 필수 검사는 `secrets`와 `names`다. 팀 규칙에 따라 Android CI도 통과한 뒤 **Squash and merge**로 합친다. 여러 작업 커밋이 `main`에 하나의 커밋으로 남는다.

## 5. API 변경과 통합 검증

Android CI는 이 저장소를 검사한다. 백엔드·AI의 실제 응답과 맞는지는 관련 파트와 교차 검증한다. 다음은 Android 파트의 검토 절차 제안이다.

1. 계약 변경 PR과 기준 커밋, 영향을 받는 모듈을 적는다. C1은 앱·서버, C2는 서버·AI, C3는 커넥톰, C4는 공통 정책과 오류 규칙을 확인한다.
2. 앱·플랫폼이 같은 예시 요청과 응답을 대조한다. 후보 번호나 지도 경로가 달라지면 AI 파트도 참여한다. 정상 예시 외에 늦은 응답, 민감 필드 제외, 지원하지 않는 버전을 확인한다.
3. 모의 응답과 실제 연동 결과를 구분한다. 기기, 대상 앱 버전, 각 저장소의 커밋, 기대 결과와 실제 결과를 연결된 업무에 남긴다.

## 6. 검증된 버전 보관 제안

코레일톡·배민 통합 테스트가 성공하면 해당 시험에 사용한 Android 커밋에 Git 태그를 붙여 재현 지점을 남기는 방안을 제안한다. 시험 뒤 `main`이 이동했다면 실제 시험한 커밋을 기준으로 한다. 백엔드·AI 커밋과 계약 버전도 같은 시험 기록에 남긴다.

예시 태그는 `v0.2.0-korail`이다. 이름, 버전 번호, 발행 담당과 시점은 팀 합의 후 결정한다. CI는 태그를 자동 생성하지 않는다.
