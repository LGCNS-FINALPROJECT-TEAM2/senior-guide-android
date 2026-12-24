# 예매 확인과 수정 분기 (3.5.3.2)

기준: [3.5.3.2](https://team-workspace-phi.vercel.app/issues/TEAM-839), APP-06-13, APP-07-07, SFR-053, 화면 313, D-15 TR-21 ~ 23, 서버 계약 C1 0.17.5 「확인 뒤 짚기 흐름」.

`ConfirmingGuide`는 [연속 안내](continuous-guide.md)의 `ContinuousGuide`를 감싼다. 화면은 `ConfirmingGuide.onScreen`으로만 넣는다. 통신, 표시, 음성은 하지 않는다.

## 순서

1. 예매 버튼 차례가 되면 짚지 않고 서버에 묻는다(`Send`).
2. CONFIRM이 오면 313 카드를 띄운다(`ShowCard`). 카드를 띄운 것은 승인이 아니다.
3. 사용자가 승인하면 화면을 다시 읽어(`ReadScreen`) 새 snapshotId와 requestId로 YES를 보낸다.
4. GUIDE, CONFIRM_THEN_GUIDE, 대답한 confirmId가 모두 맞을 때만 한 번 짚는다(`Highlight`).

AI 점수가 0.9 미만인 CONFIRM과 GUIDE는 직접 고르기로 바뀌어 온다. 카드도 띄우지 않고 짚지도 않는다.

화면이 달라졌다는 답(CONFIRM_CHANGED)이 오면 새 카드로 다시 확인한다.

## 313 카드가 넘길 이벤트 (3.5.3.3)

카드를 띄울 때 받은 `confirm.confirmId`를 그대로 넣어 `onChoice(confirmId, choice)`를 부른다.

| 카드 | 버튼 | choice |
|---|---|---|
| `direct`가 false | 네, 맞아요 | APPROVE |
| `direct`가 true | 확인했어요 | CHECKED |
| 둘 다 | 수정하기, 말로 한 「아니요」 | EDIT |

카드의 세 줄은 `journey.section`(구간), `journey.dateTime`(날짜와 시각), `journey.seatAndPassengers`(자리와 인원)다. 줄에 들어갈 값이 하나라도 없으면 그 줄은 null이고, null인 줄이 하나라도 있으면 `direct`가 true다. 그래서 카드가 보여 준 버튼과 처리기가 받는 버튼이 늘 같다.

카드는 `Clear`가 나올 때 닫는다. 같은 확인 화면을 다시 읽은 것만으로는 닫지 않는다. 카드를 띄운 뒤 자리 같은 여정 값이 달라지면 옛 카드와 그 허락을 버리고 처음부터 다시 확인한다. 이미 짚은 뒤나 화면 번호가 그대로일 때도 같다. 여정을 못 읽는 화면에서는 화면 글자가 달라졌는지로 본다. 버튼을 누른 직후에도 `Clear`가 나온다. 강조는 카드의 승인 상태가 아니라 `Highlight`가 나올 때만 한다.

`stop()`은 안내를 완전히 끝낸다. 503의 「닫기」에서 부른다. 메뉴의 「끝내기」는 503에서 이어서 할 수 있으므로 이때 부르면 안 된다. 「끝내기」에서는 카드를 닫고 화면과 응답을 넣지 않는다. 멈췄다 잇는 처리는 3.5.1.4에서 만든다.

옛 카드의 버튼, 두 번째 누름, 그 카드에 없는 버튼은 무시한다. 「무엇을 바꿀까요?」의 답은 `onEdited(바뀐 값)`, 「그만하기」는 `askAgain()`이다. 306 메뉴의 「수정하기」는 `onMenuEdit()`이다.

## 통합할 때 부를 것 (3.5.3.1)

- `onResponse`: `GuideResponseInterpreter.next` 결과를 그대로 넣는다. 번호가 다른 응답은 버린다.
- 여정 값은 `onScreen`을 부르기 전에 그 화면의 값으로 바꿔 둔다.
- `Wait`가 나오면 그 시간 뒤 `askWaiting(requestId)`를 부른다. 같은 요청의 WAIT가 두 번 와도 `Wait`는 한 번만 나온다. 다시 묻는 요청에는 confirmation을 넣지 않는다.
- 끊김, 429, 503에서 같은 requestId로 재시도하는 처리는 313 전송 경로에 아직 없다. 현재는 대기와 강조를 해제하고 이전 답변을 자동으로 다시 보내지 않는다.
- STOP은 같은 화면에서 저절로 다시 묻지 않는다. NO_AI_CONSENT와 DONE은 안내를 닫는다. 직접 고르기(PICK_BY_USER)만 새 화면에서 다시 묻는다.
- snapshotId는 화면이 실제로 바뀔 때와 `ReadScreen`을 받았을 때만 새로 만든다. 그냥 다시 읽을 때마다 바꾸면 승인한 뒤에도 카드가 다시 나온다.
- `onTap`: 사용자가 누른 버튼. 예매를 직접 눌렀으면 카드를 닫고, 다음 화면까지 다시 묻거나 짚지 않는다.
- 재현 입력은 `ConfirmingGuideTest`에 있다. 화면 글자와 응답 JSON을 그대로 쓸 수 있다.

## 수정

- 「수정하기」를 누르면 서버에 NO를 보낸다. 화면을 다시 읽기 전에 바꿀 값이 먼저 들어와도 확인 화면 그대로면 NO를 먼저 보내고, `ReadScreen`으로 한 번 더 읽어 다음 안내를 낸다. 그 전에 홈, 로그인, 로딩 같은 다른 화면이 한 번이라도 나오면 버린다. 확인 화면으로 돌아와도 보내지 않는다.
- 말한 값만 바꾼다. 나머지 값은 그대로 둔다.
- 출발역, 도착역, 날짜는 홈에서 화면과 비교해 틀린 칸만 안내한다. 「부산역」과 「부산」은 같은 역으로 본다. 인원과 좌석 종류는 그 칸을 한 번 열 때까지 안내한다.
- 자리만 바꾸면 좌석 화면에서 다시 고른다.
- 좌석 화면에서 홈으로 돌아가는 길은 커넥톰에 없다. 홈에 올 때까지 서버에 묻는다(GOAL_CHANGED). 결제 화면은 이때도 보내지 않는다.
- 바꾼 뒤 조회 전에 출발역, 인원, 좌석을 다시 한 번 읽는다. 말한 값과 같으면 뺀다.
- 바꾼 뒤 예매 버튼에 다시 오면 처음부터 다시 확인한다.

## 시험

`ConfirmingGuideTest` 37개, 313 카드와 이어 보는 `BookingCardScenarioTest` 9개. 실제 v6 파일에 손으로 만든 화면 글자와 응답을 넣었다. **실기기와 실서버 결과가 아니다.**

## 3.5.3.1 전송 연결

1. 안내 시작 후 `DebugGuideConfig.bindBooking`에서 진행 중인 안내와 화면 읽기 함수, 표시 명령을 받을 함수를 연결한다. 화면과 대상이 그대로일 때만 같은 `BookingButton` 객체를 유지한다. 화면 전환 시 `GuideSession.screenChanged()`로 이전 요청과 대기 시간을 취소한다.
2. `BookingFlow.onScreen`에 화면 글자를 넘기고 `ShowCard`가 오면 카드의 번호와 선택을 `onChoice`에 전달한다. 여정 문구는 기기 안에서만 사용한다. 예매 버튼은 `Highlight`가 올 때만 강조하고 `Clear`가 오면 지운다.
3. [C1 0.17.5](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/main/contracts/c1-app-server.openapi.yaml#L1253-L1269)에 따라 답변을 보낼 때는 화면을 다시 읽고 새 화면 번호와 새 요청 번호를 쓴다. `WAIT` 응답 뒤에는 `retryAfterMs`만큼 기다린 후 화면 번호를 유지하고 요청 번호만 바꾼다. 이때 `stuck=WAITING`을 보내고 `confirmation`은 생략한다.
4. `GuideSessionTest`는 가상 화면과 모의 전송으로 이 과정을 검사한다. 정상 지도 응답에는 `source=MAP`을 명시한다. 실제 카드와 화면 읽기 함수의 연결, 서버가 승인 상태를 유지하는지는 별도 확인이 필요하다.

## 확인할 점

- 직접 확인 카드의 「확인했어요」도 서버에 YES로 보낸다. 명세는 기본 카드만 적었지만 「CONFIRM_THEN_GUIDE 없이 강조 0회」를 지키려면 필요하다.
- WAIT 뒤 다시 묻는 요청은 계약대로 confirmation 없이 보낸다. 서버가 이때 「네」를 기억하는지 확인해야 한다.
- 수정한 자리의 값 이름(`seat`)은 정한 것이 없다. 다른 이름이면 홈으로 돌아가는 안내가 된다.
- 여정 값(시각, 자리)을 화면에서 읽는 쪽이 아직 없다. 없으면 늘 직접 확인 카드가 나온다.
- 확인 중에 온 NEED_IMAGE는 알리기만 한다. 사진을 붙여 다시 묻는 것은 없다.
- 음성 「네」, 「아니요」 판정과 「다시 누르지 마세요」 알림은 넣지 않았다.
