# M01~M16 모듈 책임과 입출력

[전체 구조와 안내 흐름](android-overview.md) · [WBS 3.7.1](https://team-workspace-phi.vercel.app/issues/TEAM-529)

이 문서는 기능을 구현할 때 코드 위치와 결과를 받을 모듈을 찾기 위한 설계안이다. 표의 입력과 출력은 정보의 의미를 나타낸다. Kotlin 타입과 서버 필드명은 각 기능 PR에서 확정한다. 모듈 번호는 빌드 단위나 호출 순서를 뜻하지 않는다.

## 목표와 상태 제어

| 모듈 · 패키지 | 입력 | 책임과 출력 | 경계 및 최소 검증 |
|---|---|---|---|
| M01 Guide Engine · `guide.engine` | 사용자 목표, 현재 화면, 충족한 조건, 모듈 실행 결과 | 필요한 조건을 골라 M02에 이벤트를 보내고 반환된 명령을 실행한다. 다음 작업 또는 완료 근거를 남긴다. | 좌표를 계산하지 않는다. 도착역부터 고른 경우 출발역만 안내하고 도착역을 다시 묻지 않는다. |
| M02 State Machine · `guide.state` | 현재 상태, 이벤트, 중단 전 상태와 보호 사유 | 허용된 다음 상태와 한 번만 실행할 명령 또는 전이 거절을 M01에 반환한다. | 직접 통신·발화하지 않는다. 인증 중 전화가 끝나면 인증 대기로 돌아간다. 화면 재구독으로 발화가 반복되지 않아야 한다. |
| M03 Session Manager · `guide.session` | 세션, 발언, 요청 ID, 화면 세대, 취소·종료 사건 | 요청과 화면의 유효 범위를 묶어 M06과 M01에 적용 가능·만료·중복 여부를 알린다. | 화면 모양만으로 요청을 되살리지 않는다. A → B → A, 동일 화면 재요청, 취소 뒤 늦은 응답을 각각 버린다. |

관련 기능은 APP-02·03, APP-07-07, [APP-08-05 응답 유효성](https://team-workspace-phi.vercel.app/issues/TEAM-259)이다. M01은 목표를 소유하고 M02는 전이 규칙을 소유한다. M03은 어떤 응답을 쓸 수 있는지만 판단한다.

## 화면 읽기와 대상 검증

| 모듈 · 패키지 | 입력 | 책임과 출력 | 경계 및 최소 검증 |
|---|---|---|---|
| M04 Privacy Guard · `perception.privacy` | 앱·창, 동의, 권한, 보호 신호, 데이터 종류 | 읽기 전 M05에 허용 범위를 주고 전송 직전 M13에 허용 필드만 넘긴다. 금지 시 중단 사유를 M01에 알린다. | 원문을 로그·저장소에 남기지 않는다. 권한 철회와 비밀번호 표시 전환 뒤에도 전송 본문에 민감 값이 없어야 한다. |
| M05 Screen Parser · `perception.parser` | M04가 허용한 접근성 노드, 창·화면 세대 | 역할, 문구 단서, 계층, 누를 수 있는 부모, 경계를 현재 화면 자료로 묶어 M07·M14에 제공한다. | 다음 행동을 선택하지 않는다. 출발역 글자와 부모 버튼의 관계를 보존하고 창 변경 시 옛 번호를 폐기한다. |
| M06 Command Validator · `perception.validation` | M14 또는 M13의 행동 제안, M03의 요청 정보, 허용 정책 | 형식·허용 행동·요청 일치를 검사한다. 대상 명령은 M07로, 질문·대기·거절 등은 M01로 돌려준다. | 존재하지 않는 번호, 허용되지 않은 조작, 이전 응답을 거절한다. 표시 직전에 다시 유효성을 확인한다. |
| M07 Target Resolver · `perception.resolver` | 검증된 행동, M05 화면 자료, 선택적으로 M10 단서 | 같은 조작의 부모·자식을 묶는다. 유일 후보는 M08로, 부재·모호함·보완 필요는 M01로 반환한다. | 행동을 바꾸지 않는다. 같은 문구의 서로 다른 버튼 두 개를 하나로 확정하지 않는다. |
| M08 Bounds Validator · `perception.bounds` | 유일 후보 경계, 최신 창과 표시 영역, 가림·잘림 정보 | 실제로 표시할 수 있는 영역 또는 보류 사유를 반환한다. M01은 재검사 후 M11에 표시를 요청한다. | 다른 버튼을 고르지 않는다. 스크롤 중에는 숨기고 멈춘 뒤 새 좌표로 검사한다. |
| M09 Capture Guard · `perception.capture` | 트리 정보 부족 사유, 캡처 목적, 현재 창, 동의와 권한 | 촬영 허용·정책 차단·OS 거부를 구분한다. 허용한 같은 창의 임시 자료만 목적별 처리에 넘긴다. | 트리가 충분하거나 보호 화면이면 캡처 0회다. 촬영 직전 창이 바뀐 경우도 거절한다. |
| M10 OCR Fusion · `perception.ocr` | 허용된 로컬 이미지, 인식한 글자와 위치, M05 화면 자료 | 같은 화면의 글자 단서를 구조와 대조해 M07에 돌려준다. 충돌·만료 시 폐기하고 버퍼를 해제한다. | OCR만으로 표시 대상을 확정하지 않는다. 인식 중 화면 이동, 버튼과 인식 문구 충돌을 시험한다. |

관련 기능은 APP-04·05, [APP-07-02 화면 변화](https://team-workspace-phi.vercel.app/issues/TEAM-246), [APP-05-08 전송 데이터](https://team-workspace-phi.vercel.app/issues/TEAM-230)다. `perception.accessibility`는 Android 이벤트와 창 정보를 전달한다. 읽기 허용 여부를 먼저 검사하고 같은 화면 자료를 재사용한다.

**로컬 OCR과 이미지 전송은 별도 판단이다.** 커넥톰이 없는 화면에서 텍스트로 판단하지 못해 서버가 `NEED_IMAGE`를 보낸 경우에만 외부 전송 조건을 확인한다. 동의·설정·창·마스킹을 모두 확인한 같은 화면의 이미지만 한 번 보낸다. 결제·인증·보호 화면에서는 보내지 않는다. 전송할 수 없으면 `imageUnavailable`로 알리고 이미지를 저장하지 않는다. 동의를 확인할 수 없으면 외부 AI를 사용하지 않는다.

## 표시와 음성

| 모듈 · 패키지 | 입력 | 책임과 출력 | 경계 및 최소 검증 |
|---|---|---|---|
| M11 Overlay Controller · `interaction.overlay` | M08의 표시 영역, 표시·제거 명령, 화면 세대 | 터치가 통과하는 강조를 그리고 성공·실패·제거 결과를 M01에 알린다. | 서버 응답을 재해석하거나 버튼을 누르지 않는다. 테두리 아래 원래 버튼을 직접 누를 수 있고 화면 전환·종료 즉시 강조가 사라져야 한다. |
| M12 Voice Controller · `interaction.voice` | 듣기·읽기·반복·중단 명령, 발화 문구, 표시 결과, 오디오 상태 | 인식한 요청과 발화 완료·실패·중단 사건을 M01에 보낸다. | 위치 지시는 표시 성공 후에만 읽는다. 듣기와 발화를 겹치지 않고, 연타·전화·재연결 뒤 이전 발화를 반복하지 않는다. |

관련 기능은 APP-02·03·06과 [APP-07-08 민감 단계 뒤 복귀](https://team-workspace-phi.vercel.app/issues/TEAM-252)다. 일반 안내가 멈추면 위치를 가리키는 음성을 중단한다. 사용자가 직접 처리해야 하는 이유는 글자와 음성으로 알릴 수 있다.

## 통신과 저장

| 모듈 · 패키지 | 입력 | 책임과 출력 | 경계 및 최소 검증 |
|---|---|---|---|
| M13 Guide API Client · `data.remote` | M04를 통과한 요청, M03 식별자, 계정 인증 정보 | C1 요청을 보내고 응답·대기·만료·취소·장애를 구분한다. M03·M06의 검증을 거쳐 M01에 전달한다. | 응답으로 직접 화면을 그리지 않는다. 전송 본문, 늦은 응답, 시간 초과와 사용자 취소의 차이를 확인한다. |
| M14 Route Repository · `data.route` | 목표, 현재 화면, 대상 앱 패키지·버전, 개인 이력, C3 사본 | 호환되는 일반 행동 후보는 M06에, 사용자 확인이 필요한 후보는 M01에 전달한다. 경로 없음·버전 불일치도 M01에 알린다. 개인 이력과 공용 지도를 분리한다. | 완료 기록만으로 경로를 만들지 않는다. 대상 앱 업데이트 뒤 옛 지도가 재사용되지 않는지 시험한다. |
| M15 Checkpoint / Recovery · `data.recovery` | 중단 시각과 사유, 최소 목표·단계 정보, 현재 앱·세션·화면, 사용자 의사 | [홈 109와 화면 504](https://team-workspace-phi.vercel.app/issues/TEAM-266)에서 중단 후 7일 이내에만 이어 하기를 제안하도록 M01에 알린다. 복귀 시 M03·M04를 다시 거쳐 재판단·폐기 결과를 M01에 알린다. | 제안 기간과 서버 세션 유효시간(마지막 요청 후 30분), 기록 삭제 조건을 따로 판단한다. 만료·손상된 자료를 버린다. 잠깐 이탈과 프로세스 종료를 구분하고 과거 표시나 확인을 자동 재생하지 않는다. |
| M16 Outbox · `data.outbox` | 재전송 허용 기록, 중복 방지 키, 만료와 동의 상태 | 대기 기록이 있을 때만 전송을 예약한다. 성공·재시도·폐기를 기록하고 동의 철회와 삭제를 반영한다. | 실시간 안내 요청을 적재하지 않는다. 응답 유실 뒤 중복 접수, 전송 중 삭제와 재시작을 시험한다. |

관련 기능은 APP-08·09·11이다. [APP-11-02 커넥톰 사본](https://team-workspace-phi.vercel.app/issues/TEAM-343)과 [APP-08-10 결과·종료](https://team-workspace-phi.vercel.app/issues/TEAM-368)를 참고한다. 초안에서 `guideFeedback`은 응답을 기다리거나 네트워크 실패로 재전송하지 않는다. `guideEnd`는 응답 유실 시 한 번 재호출하며 로컬 단계 수를 함께 알린다. `traces`의 같은 `traceId` 중복 방지와 개별 실시간 요청의 재시도는 분리한다. 저장 PoC의 `learning_summary`를 전송 대상으로 그대로 확정하지 않는다.

## 계약을 구현할 때

12월 19일에 [워크스페이스 D-16](https://team-workspace-phi.vercel.app/outputs/design/interface?doc=D-16)과 백엔드 저장소의 실제 파일을 비교했다. [#10](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/10)은 병합됐다. #4에는 통신 구현이 없다. 아래 표는 당시의 비교 기록이다. 연동할 때는 해당 시점의 백엔드 main과 실제 시험 서버의 계약 버전을 다시 확인한다. 12월 19일에는 [병합된 코드](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/tree/f51f0a86db055165499567329519f6309c395d82/contracts)를 기준으로 삼았다. [#30의 변경안](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/30)은 서버 반영 여부를 확인한 뒤 적용한다. 아래 버전은 각 파일의 `version` 값이다.

| 계약과 담당 범위 | D-16 표 | main f51f0a8 | #30 977cac6 (미병합) |
|---|---|---|---|
| C1 앱과 서버 (M13) | 0.8.0 | [0.11.0](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/f51f0a86db055165499567329519f6309c395d82/contracts/c1-app-server.openapi.yaml) | [0.16.1](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/977cac68a409108150042d684a1e4779ef562f17/contracts/c1-app-server.openapi.yaml) |
| C2 서버와 AI (앱이 직접 호출하지 않음) | 0.3.0 | [0.6.0](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/f51f0a86db055165499567329519f6309c395d82/contracts/c2-server-ai.openapi.yaml) | [0.6.4](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/977cac68a409108150042d684a1e4779ef562f17/contracts/c2-server-ai.openapi.yaml) |
| C3 화면 지도 (M14) | 0.2.0 | [0.3.0](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/f51f0a86db055165499567329519f6309c395d82/contracts/c3-maps.openapi.yaml) | [0.6.4](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/977cac68a409108150042d684a1e4779ef562f17/contracts/c3-maps.openapi.yaml) |
| C4 공통 정책 (상태·보호·시간 제한) | 0.1.0 | [0.2.3](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/f51f0a86db055165499567329519f6309c395d82/contracts/c4-common.yaml) | [0.2.10](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/977cac68a409108150042d684a1e4779ef562f17/contracts/c4-common.yaml) |

### M03과 M13이 함께 검사할 요청 구분

`guide`가 요청 번호와 재조회 시점을 관리한다. `data.remote`는 전달받은 번호로 검사한 본문을 한 번 전송하고 원래 요청 정보와 함께 결과를 돌려준다. 통신 코드에 별도 대기 반복문을 두지 않는다. 취소하면 예약한 재조회와 진행 중인 통신을 중단한다. 이미 도착한 응답도 표시 직전에 다시 검사한다.

`data.route`는 기기 안의 화면 지도와 목표를 비교해 후보나 판단할 수 없는 이유를 반환한다. M01이 서버 요청 여부를 결정한다. 지도 갱신에 필요한 통신은 M13을 통해 처리한다. 앱별 화면 키와 경로는 지도에 두고 공통 엔진에 시험용 화면 번호나 고정 목표를 넣지 않는다.

| 상황 | `requestId` | `snapshotId`와 처리 |
|---|---|---|
| 응답을 잃어 동일 본문 재전송 | 유지 | 같은 화면 자료를 유지한다. 중복 결과는 한 번만 적용한다. |
| `next`의 `WAIT` 후속 요청 | 새로 발급 | 같은 화면이면 유지한다. `retryAfterMs`를 기다리고 `stuck: WAITING`을 보낸다. `intent`라면 같은 `utteranceId`를 쓴다. |
| `NEED_IMAGE` 후속 요청 | 새로 발급 | 같은 화면이면 유지한다. 화면이 바뀌면 이전 사진을 버린다. |
| 새 판단 또는 허용된 확인 대답 | 새로 발급 | 새 자료에 새 ID를 부여한다. 확인 대상과 조건이 달라졌으면 확인을 재사용하지 않는다. |

`frameSig`는 화면 구조를 비교하는 단서다. 같은 모양으로 돌아와도 세션·발언·요청·화면이 모두 유효해야 결과를 적용한다. 화면 이동이나 취소가 먼저 발생하면 대기 중인 작업을 무효화한다.

### 계약 병합 전 대조표

[백엔드 #10 리뷰](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/10#pullrequestreview-6342933361)의 다섯 질문을 #30의 계약 파일과 대조했다. 아래는 서버 연동 때 확인할 조건이다. [#29](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/29)의 지도 응답 헤더 변경은 #30과 별도 브랜치다.

| 담당 모듈 | 후속 제안 | 검증할 사례 |
|---|---|---|
| M04·M05 | [#26](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/26)에서 종류가 모호한 입력칸은 `text: null`과 입력 여부(`filled`)만 보내고 안전한 필드명만 `desc`에 넣는다. | 필드명과 입력값이 섞이면 설명도 보내지 않는다. |
| M03·M15 | [#26](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/26)에서 앱 재시작 후 새 화면에는 새 요청·화면 번호를 발급한다. | 이전 응답과 확인 번호를 버리고 결제·송금 확인을 다시 받는다. |
| M14 | [#20](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/20)에서 지도 캐시 식별자(ETag)에 대상 앱 버전을 포함한다. | 앱 업데이트 뒤 첫 조회에서 예전 식별자를 보내지 않는다. |
| M05·M07·M08 | [#20](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/20)에서 누를 수 없는 접근성 글자에는 클릭 가능한 부모의 번호(`parentIdx`)를 보낸다. 직접 누를 수 있거나 부모를 못 찾으면 null이다. | 서버가 돌려준 `target.idx`가 같은 화면의 부모 번호와 일치하고 누를 수 있는지 다시 검사한다. |
| M13·계정 | [#20](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/20)과 [#27](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/pull/27)은 갱신 응답을 5초 기다리고 한 번 재시도한다. 앱은 첫 요청 후 10초가 지나면 같은 토큰을 다시 보내지 않는다. 서버는 첫 발급부터 재요청이 도착할 때까지 10초를 허용한다. | 응답이 두 번 유실되거나 재시도가 늦게 도착한 경우를 나눠 검증한다. |

#### 후속 연동에서 구분할 동작

| 기능 | #30 변경안과 확인 방법 |
|---|---|
| 앱 시작 (100, M13) | 로그인 전 외부 `GET /v1/health`에 인증 토큰 없이 앱 버전(`X-App-Version`)을 보낸다. 200은 UP, 503은 DOWN과 재시도 시점, 426은 업데이트 안내다. 426을 저장하지 않고 재실행 또는 ‘다시 확인’ 때 조회한다. 최소 지원 버전 값은 운영 설정에서 확인한다. |
| 가입 (104·105) | 번호 확인 표는 5분간 유효하다. 응답이 10초 안에 오지 않으면 같은 표로 가입을 한 번 재시도한다. 409 PHONE_TAKEN이면 유효한 표로 로그인하고 403 PHONE_VERIFY_REQUIRED이면 번호 확인부터 다시 한다. 새 기기의 재동의 전달 방식은 미정이다. |
| 민감 화면 (315, M02·M04·M11) | 지도나 기기 중 하나라도 민감하다고 판단하면 전송과 강조를 멈춘다. 민감 화면에서 기다릴 때는 화면을 다시 보내지 않는다. 서버 처리 지연을 알리는 `WAIT`만 정해진 시간 후 다시 묻는다. |
| 완료와 중단 (501~503, M03·M13·M15) | 화면으로 확인한 완료와 사용자가 말로만 알린 완료(`USER_REPORTED_DONE`)를 구분한다. 503 ‘끝내기’에서는 종료 요청을 보내지 않는다. ‘이어서 하기’는 같은 세션에서 화면을 다시 읽어 새 요청·화면 번호를 발급한다. ‘닫기’는 `guideEnd(USER_STOP)`으로 종료한다. |
| 지도와 기록 (M14·M16) | 지원 앱 목록 중 설치된 앱만 확인해 `installedApps`에 담는다. 경로 기록의 선택 항목 `screenKey`와 종료 사유 지원 여부를 서버와 대조한다. |

### P0·P1에서 확인한 범위와 남은 시험

[3.7.4](https://team-workspace-phi.vercel.app/issues/TEAM-755)의 [P0](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/pull/9)와 [P1](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/pull/11)은 별도 시험 앱이다. 아래 결과는 #4의 기능 완료로 집계하지 않는다. [12월 18일 시험](https://team-workspace-phi.vercel.app/issues/TEAM-758)에서 문자·음성 요청 해석은 실제 AI, 출발 버튼 선택은 모의 응답이었다. [터치 검토](https://team-workspace-phi.vercel.app/issues/TEAM-762)에서 날짜를 가린 말풍선과 글자에 겹친 테두리를 확인했다. 후속 M11 시험은 [공통 수치](https://team-workspace-phi.vercel.app/issues/TEAM-752)의 사방 10dp 여백, 6dp 테두리, 바깥 흰 줄 1dp와 말풍선 위치를 함께 확인한다.

| 모듈 | 12월 17일 확인한 동작 | 실개발 시 할 일 |
|---|---|---|
| M01~M03·M13 | P0 모의 서버에서 인증 요청과 대기 후 재조회, P1 홈서버에서 일반 안내와 목표 직접 전송 후 종료를 확인했다. | 요청 비교와 취소 테스트를 활용한다. 여러 단계의 상태 전이, 실제 서버 대기와 늦은 응답은 별도 시험한다. |
| M04~M08 | P1에서 코레일톡 예매 홈의 허용 버튼 6개와 출발 대상 검사를 확인했다. | 고정 번호와 버튼 이름은 시험에만 둔다. 부모 탐색, 개인정보 보호, 가림과 중복을 다른 화면에서도 검증한다. |
| M09·M10 | P1은 화면 사진과 글자 인식(OCR)을 사용하지 않았다. | 촬영 동의, 보호 창 차단, 인식 실패 시 자원 해제를 시험한다. |
| M11·M12 | P1에서 한국어 발화 확인, 출발 강조, 화면 전환 시 제거와 읽기 완료를 확인했다. | 음성 후보 확인을 재사용하고 스크롤, 터치 통과, 통화 중단을 검증한다. |
| M14~M16 | 고정 부산행 목표는 지도 조회나 재개 기능을 검증하지 않는다. | 앱 버전별 지도 교체, 최근 작업 복구, 만료와 동의 철회 시 대기 기록 삭제를 시험한다. |

## 재사용할 시험 근거

[PoC 프로젝트 목록](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android-poc/tree/6ec9e7867e30abfab38fb9589ec5ce6d554232ff/projects)에서 아래 사례를 찾고, 본앱에서 달라진 연결부를 다시 시험한다.

| 대상 | 참고 프로젝트 | 다시 검증할 경계 |
|---|---|---|
| M01~M03 | StateEnginePoC, StateHarnessPoC, ZIntegrationPoC | 화면 재연결 시 같은 명령을 두 번 실행하지 않는지 확인한다. |
| M04~M08 | AuthGuidePoC, SensitiveFlowGuidePoC, CommercialAppGuidePoC | 보호 화면 전환, 부모·자식 중복, 표시 직전 좌표 변경을 조합한다. |
| M09~M11 | ScreenGuideIntegrationPoC, ScreenOcrTestPoC | 허용 창에서만 인식하고 화면 변경 뒤 늦은 결과를 버린다. 강조 아래 터치가 통과해야 한다. |
| M12~M13 | VoicePoC, NetworkDevicePoC | 서버 대기와 전화가 겹쳐도 이전 위치를 읽거나 대기 만료 전에 재요청하지 않는다. |
| M14~M16 | StoragePoC, StorageDevicePoC, ZDevicePoC | 공용 지도와 개인 이력 분리, 복구 중 삭제, 네트워크 재연결 시 중복 접수를 확인한다. |
