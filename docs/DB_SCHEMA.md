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
records/{recordId}/likes/{uid}    하트 (누른 사람 uid)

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
| isPublic | Boolean | 피드 업로드 여부. true면 친구 피드에 보임. 없으면 비공개로 봄 |
| isLate | Boolean | 지각 여부. 미션 시작 5분 뒤부터 찍으면 true |
| caption | String? | 피드 캡션. 최대 30자, 안 쓰면 null |

- 지각해도 저장함. `isLate = takenAtMillis - missionStartedAt >= 5분(300000)` (카메라 마감 기준과 같음). 규칙에서도 같은 식으로 확인
- takenAtMillis는 missionStartedAt보다 빠를 수 없음
- 점수 보고 업로드 안 하기로 해도 기록은 저장함 (isPublic = false). 캘린더에는 나오고 친구 피드에는 안 나옴
- 나중에 바꿀 수 있는 건 isPublic, caption, photoUrl, beforePhotoUrl, score. 시각, userId, isLate는 못 바꿈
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

## records/{recordId}/likes/{uid}

하트. 문서 ID가 누른 사람 uid라서 한 사람당 하나만 생김.

| 필드 | 타입 | 설명 |
|---|---|---|
| createdAt | Long | 누른 시각 |

- 누르기: likes/{내 uid} set, 취소: delete
- 친구의 공개 기록에만 누를 수 있음 (내 기록 X)
- 개수는 count()로 셈. 따로 숫자 필드 안 둠 (친구 수가 적어서 충분)
- 기록 주인과 그 기록을 볼 수 있는 친구가 읽을 수 있음
- 누른 친구 목록: likes 문서 ID(uid)로 users/{uid}.nickname을 읽어서 표시 (지금 닉네임)

```kotlin
val likes = db.collection("records").document(recordId).collection("likes")
val count = likes.count().get(AggregateSource.SERVER).await().count
val likedByMe = likes.document(myUid).get().await().exists()
```

## Storage

- 사진 경로의 recordId는 records 문서 ID랑 같음
- 업로드 후 다운로드 URL을 records의 photoUrl / beforePhotoUrl에 저장
- 기준 사진은 계정당 한 장. 다시 찍으면 reference.jpg 덮어쓰고 referencePhotoUrl도 갱신
- 기준 사진 바꿔도 예전 기록 점수는 다시 계산하지 않음
- 기준 사진 등록 여부는 `users/{uid}.referencePhotoUrl != null`로 확인 (홈 등록 안내, 미션 알림 보내기 전 확인)

## 보안 규칙

규칙 파일: `firestore.rules`, `storage.rules` (저장소 루트). 친구는 내 공개(isPublic = true) 인증 기록과 그 사진을 볼 수 있음 (친구 피드).

| 경로 | 읽기 | 쓰기 |
|---|---|---|
| users/{uid} | 로그인한 사용자 (닉네임 검색 때문) | 본인. email, createdAt은 수정 불가 |
| nicknames | 로그인한 사용자 (문서 하나씩만, 목록 X) | 내 닉네임으로 바꿀 때만 예약/해제 |
| users/{uid}/friends | 본인 | 생성은 친구 수락 batch에서만, 삭제는 양쪽 다 가능 |
| friendRequests | 보낸 사람, 받은 사람 | 보내기는 보낸 사람(닉네임은 내 닉네임과 같아야 함), 수락/거절은 받은 사람 |
| records | 본인 + 친구(공개 기록만) | 본인. 지각·캡션 값 확인 |
| records/{id}/likes | 기록 주인 + 기록 볼 수 있는 친구 | 친구 공개 기록에 내 uid로만 |
| Storage photos/{uid}/reference.jpg | 본인 | 본인 (5MB 이하 이미지만) |
| Storage photos/{uid}/{recordId}/ | 본인 + 친구(공개 기록만) | 본인 (5MB 이하 이미지만) |

- 친구 수락할 때 상대방 friends 문서 쓰는 건 같은 batch에서 요청이 pending -> accepted로 바뀌는 경우만 허용 (getAfter 사용)
- Storage 규칙은 Firestore의 friends 문서를 확인함. 처음 배포할 때 콘솔에서 Firestore 접근 권한 허용 창이 뜨면 허용
- 사진 다운로드 URL은 주소를 아는 사람은 규칙과 상관없이 열 수 있음 (Firebase 다운로드 URL 특성)

## 친구 피드

### 화면 연결

- 피드의 `친구 관리` 및 친구가 없을 때의 `친구 추가` 버튼에서 친구 관리 화면으로 이동한다.
- 친구 관리 화면에서는 닉네임 검색, 요청 보내기, 수락, 거절, 친구 삭제를 할 수 있다.
- 친구 관리 화면에서 돌아오면 피드를 다시 조회한다.
- 친구 관리 코드는 PR #10의 구현을 재사용하며, 계정 변경·화면 종료 시 이전 조회와 화면 상태를 정리한다.

### 조회 방식

- `users/{내 uid}/friends`의 문서 ID를 친구 UID로 사용한다.
- 닉네임은 해당 친구 문서에 복사된 값을 표시한다.
- 친구별로 `records.userId == 친구 UID`이고 `isPublic == true`인 기록을 촬영 시각 내림차순으로 최대 20개 조회한다.
- `isPublic` 조건은 꼭 넣어야 함. 규칙은 필터가 아니라서 조건이 없으면 쿼리 전체가 거부됨
- 내 공개 기록도 같은 쿼리(userId == 내 uid)로 같이 보여 줌. 내 기록에는 하트 버튼 대신 받은 하트 수가 나오고, 누르면 누른 친구 목록을 보여 줌
- 조회 결과를 합쳐 전체 최신 20개를 표시한다. 같은 날의 기록도 각각 표시한다.
- 사진 주소가 없으면 사진 없음, 점수가 null이면 점수 없음으로 표시한다.
- 친구 없음, 친구의 인증 기록 없음, 조회 실패 상태를 구분한다.
- 화면 진입과 새로고침 시 조회한다.

```kotlin
db.collection("records")
    .whereEqualTo("userId", friendUid)
    .whereEqualTo("isPublic", true)
    .orderBy("takenAtMillis", Query.Direction.DESCENDING)
    .limit(20)
```

### 피드 조회 색인

컬렉션 `records`, 쿼리 범위 `컬렉션`에 다음 복합 색인이 필요하다.

| 용도 | 필드 1 | 필드 2 |
|---|---|---|
| 캘린더 | userId 오름차순 | takenAtMillis 오름차순 |
| 친구 피드 | userId 오름차순, isPublic 오름차순 | takenAtMillis 내림차순 |

예전 피드 색인(userId 오름차순 + takenAtMillis 내림차순)은 피드 쿼리가 바뀐 뒤 지워도 됨.
색인은 별개이며, 저장소 루트의 `firestore.indexes.json`에서 관리한다.
색인이 없으면 `FriendFeedViewModel`의 Logcat 로그에서 생성 링크를 확인할 수 있다.

### 읽기 권한

- Firestore 인증 기록은 작성자 본인, 또는 작성자의 친구가 공개 기록(isPublic = true)만 읽을 수 있다.
- 친구 여부는 `users/{작성자 UID}/friends/{현재 사용자 UID}` 문서의 존재로 판단한다.
- 친구 수락 시 양쪽 friends 문서가 생성되어야 한다.
- 친구별 작성자 UID로 조회 범위를 제한한다. 전체 사용자의 기록을 내려받아 앱에서 필터링하지 않는다.
- 권한 오류는 조회 실패로 표시하며, 기록 없음으로 처리하지 않는다.
- 피드 사진은 `records.photoUrl`의 다운로드 URL을 사용한다.
- 다운로드 URL의 접근 특성은 위 Storage·보안 규칙 설명을 따른다.
- 문서나 규칙 파일을 GitHub에 병합하는 것과 Firebase에 배포하는 것은 별개다.

### 수동 확인 순서

1. 친구가 없는 계정에서 피드를 열어 친구 추가 안내를 확인한다.
2. A와 B 계정으로 친구 요청·수락을 진행하고 양쪽 friends 문서를 확인한다.
3. B가 인증 사진을 제출한 뒤 A의 피드에서 닉네임·사진·시각·점수를 확인한다.
4. 친구가 아닌 계정의 기록이 표시되지 않는지 확인한다.
5. B가 업로드 안 함(비공개)을 고른 기록은 A의 피드에 안 나오고, B의 캘린더에는 나오는지 확인한다.
6. 계정을 변경하면 이전 계정의 사진이 남지 않는지 확인한다.
7. 친구 삭제 후 피드를 새로고침하면 해당 친구의 기록이 사라지는지 확인한다.

### 배포

콘솔 규칙 탭에 파일 내용을 붙여 넣거나, Firebase CLI로 배포.

```
firebase deploy --only firestore:rules,firestore:indexes,storage
```
