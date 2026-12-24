# 안내 중단과 재개 (3.5.1.4)

기준: [3.5.1.4](https://team-workspace-phi.vercel.app/issues/TEAM-842), 12/22 합의 3-02, 화면 306 · 315 · 503, 서버 계약 C1의 「민감 화면」 · 「세션 만료」 · `guideEnd`.

`StoppableGuide`가 [예매 확인](booking-confirm.md)의 `ConfirmingGuide`를 감싼다. 화면, 응답, 버튼은 모두 `StoppableGuide`로만 넣는다. 통신, 표시, 음성은 하지 않고 할 일(`RunCommand`)만 돌려준다.

## 멈춤과 재개

| 상황 | 하는 일 | 서버 전송 |
|---|---|---|
| 503 끝내기 | 강조, 카드, 기다리던 요청을 버린다. 세션과 목표는 남긴다 | 0건 |
| 이어서 하기 | 화면을 새로 읽어 다시 정한다 | 필요할 때 같은 세션, 새 requestId와 snapshotId |
| 닫기 | 안내를 끝낸다 | `guideEnd(USER_STOP)` 1건. 다시 눌러도 늘지 않는다 |
| 민감 화면(기기 판정, 서버의 STOP + SENSITIVE_SCREEN) | 강조와 앞 명령을 버리고 기다린다. 화면은 기기 안에서만 본다 | 0건 |
| 등록된 일반 화면으로 돌아옴 | 새 화면으로 다시 정한다 | 필요할 때 새 번호 |

- 등록되지 않은 화면은 카드사나 인증 화면일 수 있어 일반 화면으로 보지 않는다. 등록된 일반 화면이 나올 때까지 보내지 않는다.
- 서버가 멈추라고 한 화면은 기기가 일반 화면으로 보더라도 그 화면에 있는 동안 보내지 않는다. 다른 일반 화면으로 가거나 「다 했어요」를 누르면 이어 간다.
- 「다 했어요」만으로 완료로 보지 않는다. 화면을 다시 읽어 정한다.
- 마지막 요청 뒤 30분이 지났거나 서버가 404 SESSION_NOT_FOUND를 주면, 다음 요청에 목표를 실어 새 세션으로 잇는다.

## 완료 판정

예약 팝업은 완료가 아니다. 결제 완료 화면은 아래일 때만 이번 여정의 완료다.

| 경로 | 판정 |
|---|---|
| 결제 화면 → 결제 완료 | 완료 |
| 결제 화면에서 결제 버튼 누름 → 카드사 등 모르는 화면 → 결제 완료 | 완료 |
| 결제 버튼을 누르지 않음 → 모르는 화면이나 로그인 화면 → 결제 완료(이전 승차권) | 완료 아님 |
| 결제 버튼 누름 → 모르는 화면 → 결제 화면으로 돌아옴 → 모르는 화면 → 결제 완료 | 완료 아님. 다시 눌러야 한다 |
| 결제 화면에서 503으로 멈춤 → 이어서 하기 → 결제 완료 | 완료 아님. 멈춘 사이는 알 수 없다 |

구분 근거는 결제 화면에서 받은 결제 버튼 누름(「N원 결제」, 「결제하기」, 「결제」)이다. 기기 안에서만 쓰고 보내지 않는다.

남은 한계:

- 결제 화면과 버튼 글자는 실기기에서 확인하지 않았다. 누름 이벤트가 오지 않으면 실제로 결제했어도 완료로 보지 않는다.
- 결제를 누른 뒤 카드사 화면에서 그만두고, 결제 화면을 거치지 않고 이전 승차권을 열면 구분하지 못한다.

## 연결할 때 부를 것

메뉴 이벤트는 3.2.1.3(#70)의 `GuideEffect`다.

| 받은 것 | 부를 것 |
|---|---|
| `Interrupted` | `interrupt()` |
| `Resumed` | `resume()` |
| `Closed` | `close()` |
| `ProtectedDone` | `onProtectedDone()` |
| `Continued` | `continueHere()` |
| `WaitingOver` | 부를 것 없음. `onScreen`이 이미 다음 명령을 냈다 |

- `onScreen`이나 `onResponse` 뒤 `isProtected`가 false에서 true가 되면 `menu.protectedEntered`, true에서 false가 되면 `menu.protectedLeft`를 부른다.
- `Send`는 `goal`이 있으면 함께 보낸다. 응답은 `onResponse(해석 결과, 응답의 sessionId)`로 넣는다.
- 끊김, 429, 503 뒤 다시 보내기 전에 `maySendAgain(requestId)`를 본다. false면 보내지 않는다.
- WAIT는 그 시간 뒤 `askWaiting(requestId)`를 부른다. 멈췄으면 아무것도 나오지 않는다.
- 404는 `onSessionLost(requestId)`를 부른다.
- 시계는 `SystemClock.elapsedRealtime()`을 넣는다.
- 사용자가 누른 버튼은 결제 화면에서도 `onTap`에 넣는다.

## 시험

`StoppableGuideTest`와 `ContinuousGuideTest.oldTicketOpenedFromPaymentIsNotDone`. 화면 글자와 응답은 모의 값이다. 실제 예약, 결제, 서버 전송은 하지 않았다.
