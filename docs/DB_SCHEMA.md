# DB 구조

Firestore, Storage에 저장하는 데이터 구조 정리. 필드 추가하거나 바꿀 때는 여기 먼저 고치고 공유해 주세요.

![DB 관계도](DB_DIAGRAM.png)

## 기본 규칙

- 시각은 전부 epoch millis(Long)로 저장 (Timestamp 안 씀)
- `?` 붙은 필드는 값 없으면 null로 저장
- 사용자 구분은 Firebase Auth uid 사용
- Kotlin 모델은 toObject()로 읽을 수 있게 프로퍼티마다 기본값 넣기

## 전체 구조

```
users/{uid}                       사용자 정보
users/{uid}/friends/{friendUid}   친구 목록
nicknames/{nicknameLower}         닉네임 예약 (중복 방지)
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

- 닉네임은 2~12자, 한글·영문·숫자·_만 가능
- 닉네임은 중복 불가. nicknames 예약 문서로 막음 (아래 참고)
- 닉네임 바꿀 때 nickname, nicknameLower 같이 바꾸기
- 친구 검색은 닉네임 앞부분으로 찾음 (대소문자 구분 X)

```kotlin
val q = keyword.lowercase()
db.collection("users")
    .orderBy("nicknameLower")
    .startAt(q)
    .endAt(q + "\uf8ff")
    .limit(20)
```

## nicknames/{nicknameLower}

닉네임 예약. 문서가 있으면 그 닉네임은 사용 중. 문서 ID는 닉네임 소문자.

| 필드 | 타입 | 설명 |
|---|---|---|
| uid | String | 이 닉네임을 쓰는 사람 |

- 가입: 트랜잭션 하나로 nicknames/{닉네임} 확인 -> 없으면 nicknames, users 같이 저장. 동시에 같은 닉네임으로 가입해도 한 명만 성공
- 닉네임 수정: 트랜잭션 하나로 새 닉네임 예약 + 이전 예약 삭제 + users 수정. 대소문자만 바꾸면 예약은 그대로
- 규칙에서도 users 저장할 때 같은 트랜잭션에서 예약했는지 확인함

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

규칙 파일: `firestore.rules`, `storage.rules` (저장소 루트). 친구는 내 인증 기록과 사진을 볼 수 있음 (친구 피드).

| 경로 | 읽기 | 쓰기 |
|---|---|---|
| users/{uid} | 로그인한 사용자 (닉네임 검색 때문) | 본인. email, createdAt은 수정 불가 |
| nicknames | 로그인한 사용자 (문서 하나씩만, 목록 X) | 내 닉네임으로 바꿀 때만 예약/해제 |
| users/{uid}/friends | 본인 | 생성은 친구 수락 batch에서만, 삭제는 양쪽 다 가능 |
| friendRequests | 보낸 사람, 받은 사람 | 보내기는 보낸 사람(닉네임은 내 닉네임과 같아야 함), 수락/거절은 받은 사람 |
| records | 본인 + 친구 | 본인 |
| Storage photos/{uid} | 본인 + 친구 | 본인 (5MB 이하 이미지만) |

- 친구 수락할 때 상대방 friends 문서 쓰는 건 같은 batch에서 요청이 pending -> accepted로 바뀌는 경우만 허용 (getAfter 사용)
- Storage 규칙은 Firestore의 friends 문서를 확인함. 처음 배포할 때 콘솔에서 Firestore 접근 권한 허용 창이 뜨면 허용
- 사진 다운로드 URL은 주소를 아는 사람은 규칙과 상관없이 열 수 있음 (Firebase 다운로드 URL 특성)

### 배포

콘솔 규칙 탭에 파일 내용을 붙여 넣거나, Firebase CLI로 배포.

```
firebase deploy --only firestore:rules,firestore:indexes,storage
```
