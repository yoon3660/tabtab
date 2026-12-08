# DB 구조

Firestore, Storage에 저장하는 데이터 구조 정리. 필드 추가하거나 바꿀 때는 여기 먼저 고치고 공유해 주세요.

## 기본 규칙

- 시각은 전부 epoch millis(Long)로 저장 (Timestamp 안 씀)
- `?` 붙은 필드는 값 없으면 null로 저장
- 사용자 구분은 Firebase Auth uid 사용
- Kotlin 모델은 toObject()로 읽을 수 있게 프로퍼티마다 기본값 넣기

## 전체 구조

```
users/{uid}                       사용자 정보
users/{uid}/friends/{friendUid}   친구 목록
friendRequests/{fromUid_toUid}    친구 요청
records/{recordId}                인증 기록

[Storage]
photos/{uid}/reference.jpg              기준 사진
photos/{uid}/{recordId}/before.jpg      정리 전 사진
photos/{uid}/{recordId}/after.jpg       인증 사진
```

## users/{uid}

회원가입할 때 만듦. 문서 ID는 uid.

| 필드 | 타입 | 설명 |
|---|---|---|
| email | String | 가입 이메일 |
| nickname | String | 닉네임 |
| nicknameLower | String | nickname 소문자 버전 (검색용) |
| profileImageUrl | String? | 프로필 사진 |
| referencePhotoUrl | String? | 기준 사진 (점수 비교용). 등록 전이면 null |
| createdAt | Long | 가입 시각 |

- 닉네임은 중복 불가. 가입하거나 닉네임 바꿀 때 nicknameLower로 같은 닉네임 있는지 먼저 확인함
- 닉네임 바꿀 때 nickname, nicknameLower 같이 바꾸기
- 친구 검색은 닉네임 앞부분으로 찾음 (대소문자 구분 X)

```kotlin
val q = keyword.lowercase()
db.collection("users")
    .orderBy("nicknameLower")
    .startAt(q)
    .endAt(q + "")
    .limit(20)
```

## users/{uid}/friends/{friendUid}

A랑 B가 친구면 users/A/friends/B, users/B/friends/A 둘 다 있음.

| 필드 | 타입 | 설명 |
|---|---|---|
| friendUid | String | 친구 uid |
| nickname | String | 친구 닉네임 |
| since | Long | 친구 된 시각 |

nickname은 목록 표시용으로 복사해 둔 값이라 친구가 닉네임을 바꿔도 여기는 안 바뀜. 정확한 닉네임이 필요하면 users/{friendUid}에서 읽기.

## friendRequests/{fromUid_toUid}

문서 ID를 `보낸사람uid_받는사람uid`로 정해서 같은 요청이 여러 개 생기지 않게 함.

| 필드 | 타입 | 설명 |
|---|---|---|
| fromUid | String | 보낸 사람 |
| toUid | String | 받은 사람 |
| fromNickname | String | 보낸 사람 닉네임 (받은 요청 목록 표시용) |
| status | String | pending / accepted / rejected |
| createdAt | Long | 요청 시각 |

- 요청 보내기: status를 pending으로 set
- 받은 요청: toUid == 나, status == pending
- 보낸 요청: fromUid == 나, status == pending
- 수락: WriteBatch로 양쪽 friends 문서 만들고 status를 accepted로 변경
- 거절: status를 rejected로 변경
- 친구 삭제: WriteBatch로 양쪽 friends 문서 삭제

요청 보내기 전에 이미 친구인지, 상대가 나한테 보낸 요청이 있는지 확인. 상대 요청이 있으면 새로 보내지 않고 그 요청 수락으로 안내함.
거절당했거나 친구 삭제한 뒤 다시 요청하면 같은 문서를 pending으로 덮어씀 (createdAt도 새로).

## records/{recordId}

인증 기록. 문서 ID는 Firestore 자동 ID.

| 필드 | 타입 | 설명 |
|---|---|---|
| userId | String | 기록한 사람 uid |
| takenAtMillis | Long | 인증 사진 찍은 시각 |
| photoUrl | String? | 인증 사진 (after.jpg) |
| beforePhotoUrl | String? | 정리 전 사진 (before.jpg). 안 찍으면 null |
| score | Int? | 정리 점수 0~100 |
| missionStartedAt | Long | 미션 시작 시각 (알림 온 시각) |

- 시간 안에 인증한 것만 저장. 시간 초과된 미션은 저장 안 함
- 저장 순서: `db.collection("records").document()`로 ID 먼저 받기 -> 그 ID로 사진 업로드 -> URL 넣어서 문서 저장
- 점수는 인증 사진 확정할 때 기기에서 ScoreCalculator로 계산해서 문서 저장할 때 같이 넣음. 기준 사진이 없거나 계산 실패하면 null
- 캘린더에서 월별로 불러올 때는 복합 색인 필요 (userId 오름차순 + takenAtMillis 오름차순)

```kotlin
db.collection("records")
    .whereEqualTo("userId", uid)
    .whereGreaterThanOrEqualTo("takenAtMillis", monthStart)
    .whereLessThan("takenAtMillis", nextMonthStart)
    .orderBy("takenAtMillis")
```

캘린더 CertificationRecord랑은 id = 문서 ID이고 takenAtMillis, photoUrl, score는 이름 그대로 쓰면 됨. MissionRecord.startedAt은 missionStartedAt에 넣기.

## Storage

- 사진 경로의 recordId는 records 문서 ID랑 같음
- 업로드 후 다운로드 URL을 records의 photoUrl / beforePhotoUrl에 저장
- 기준 사진은 계정당 한 장. 다시 찍으면 reference.jpg 덮어쓰고 referencePhotoUrl도 갱신
- 기준 사진 바꿔도 예전 기록 점수는 다시 계산하지 않음

## 보안 규칙

| 경로 | 읽기 | 쓰기 |
|---|---|---|
| users/{uid} | 로그인한 사용자 (닉네임 검색 때문) | 본인 |
| users/{uid}/friends | 본인 | 본인 + 친구 수락할 때 상대방 |
| friendRequests | 보낸 사람, 받은 사람 | 생성은 보낸 사람, 수락/거절은 받은 사람 |
| records | 본인 (친구 공개는 아래 논의 후) | 본인 |
| Storage photos/{uid} | 본인 (친구 공개는 아래 논의 후) | 본인 |

친구 수락할 때 상대방 friends 문서 쓰는 건 getAfter()로 같은 batch에서 요청이 accepted가 되는지 확인해서 허용함.

## 친구 피드

- 피드의 `친구 관리` 및 친구가 없을 때의 `친구 추가` 버튼에서 닉네임 검색·요청·수락·거절·삭제 화면으로 이동한다.
- 친구 관리 화면에서 돌아오면 피드가 다시 조회된다. 친구 관리 코드는 팀원의 PR #10 (`feat/friend`)을 재사용하고, 비동기 목록 갱신과 화면 종료 시 상태 정리를 보완했다.
- `users/{내 uid}/friends` 문서 ID를 친구 UID로 사용한다. 닉네임은 해당 문서에 복사된 값을 표시한다.
- 친구별로 `records.userId == 친구 UID`인 기록을 촬영 시각 내림차순으로 최대 20개 조회한다.
- 조회 결과를 합쳐 전체 최신 20개를 표시한다. 같은 날의 기록도 각각 보여 준다.
- 사진 주소가 없으면 사진 없음, 점수가 null이면 점수 없음으로 표시한다.
- 친구가 없는 경우, 친구는 있지만 인증 기록이 없는 경우, 조회 실패를 각각 구분한다.
- 화면 진입과 새로고침 시 조회한다. 계정 변경이나 화면 종료 시 이전 조회와 화면 상태를 비운다.

### 피드 조회 색인

컬렉션 `records`, 쿼리 범위 `컬렉션`에 `userId 오름차순 + takenAtMillis 내림차순` 복합 색인이 필요하다.
캘린더의 `takenAtMillis 오름차순` 색인과 별개다. 색인이 없으면 Logcat의 `FriendFeedViewModel` 로그에서 생성 링크를 확인할 수 있다.

### 친구 기록 읽기 권한

위 보안 규칙 표는 기존 본인 조회 기준이다. 피드를 실제 계정으로 테스트하기 전에 배포된 Firestore 규칙을 확인해야 한다.
친구 기록 읽기는 다음 조건으로 허용하고, 기존 본인 쓰기 조건은 유지한다.

```text
로그인한 사용자이며,
기록 작성자 본인이거나
users/{기록 작성자 UID}/friends/{현재 사용자 UID} 문서가 존재한다.
```

친구 수락 시 양쪽 friends 문서가 만들어진 상태에서 조회한다. 친구 전체의 기록을 내려받아 앱에서 필터링하지 않는다.
조회 권한 오류가 발생하면 피드에 오류를 표시하며, 이를 기록 없음으로 처리하지 않는다.
피드 사진 표시는 records.photoUrl에 저장된 다운로드 URL을 사용한다. 배포된 규칙은 이 문서 수정으로 자동 변경되지 않는다.

### 수동 확인 순서

1. 친구가 없는 계정으로 홈의 `친구 피드`를 열어 친구 추가 안내를 확인한다.
2. 친구 관리 기능으로 A와 B의 요청·수락을 완료하고, 양쪽 friends 문서가 만들어졌는지 확인한다.
3. B가 인증 사진을 제출한 뒤 A의 피드를 새로 고쳐 B의 닉네임·사진·촬영 시각·점수가 보이는지 확인한다.
4. 친구가 아닌 계정의 기록이 피드에 섞이지 않는지, 계정을 바꾸면 이전 계정 사진이 남지 않는지 확인한다.
