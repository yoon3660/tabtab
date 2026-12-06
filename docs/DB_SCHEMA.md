# DeskReal DB 스키마

Firestore와 Firebase Storage의 공통 데이터 구조. **이 문서가 기준**이며, 필드를 바꾸거나 더하려면 이 문서를 먼저 고치고 팀에 공유한다.

## 공통 규칙

- 시각은 모두 **epoch millis(`Long`)** 로 저장한다. Firestore `Timestamp`나 `serverTimestamp()`는 쓰지 않는다.
- `?`가 붙은 필드는 값이 없으면 `null`로 저장한다 (필드를 빼지 않는다).
- 사용자 식별자는 Firebase Auth의 `uid`를 그대로 쓴다.
- Kotlin 모델은 Firestore `toObject()`로 읽을 수 있도록 모든 프로퍼티에 기본값을 둔다.

## 전체 구조

```
users/{uid}                       사용자 프로필 (기준 사진 주소 포함)
users/{uid}/friends/{friendUid}   내 친구 목록
friendRequests/{fromUid_toUid}    친구 요청
records/{recordId}                인증 기록

Storage
photos/{uid}/reference.jpg
photos/{uid}/{recordId}/before.jpg
photos/{uid}/{recordId}/after.jpg
```

---

## `users/{uid}`

회원가입 직후 생성한다. 문서 ID = Auth `uid`.

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `email` | String | O | 가입 이메일 |
| `nickname` | String | O | 화면에 보이는 닉네임 |
| `nicknameLower` | String | O | `nickname.lowercase()`. 친구 검색용 |
| `profileImageUrl` | String? | | 프로필 사진 주소. 없으면 `null` |
| `referencePhotoUrl` | String? | | 기준 사진(정리된 책상) 주소. 점수 계산의 비교 대상. 등록 전이면 `null` |
| `createdAt` | Long | O | 가입 시각 |

- 닉네임을 바꿀 때는 `nickname`과 `nicknameLower`를 **항상 함께** 바꾼다.
- 친구 검색은 닉네임 앞부분 일치(대소문자 무시)로 한다.
  ```kotlin
  val q = query.lowercase()
  db.collection("users")
      .orderBy("nicknameLower")
      .startAt(q)
      .endAt(q + "")
      .limit(20)
  ```
  검색 결과에서 나 자신은 앱에서 걸러낸다.

## `users/{uid}/friends/{friendUid}`

친구 관계는 **양쪽 모두에** 문서를 둔다. A와 B가 친구면 `users/A/friends/B`와 `users/B/friends/A`가 둘 다 있다.

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `friendUid` | String | O | 친구의 uid (문서 ID와 같음) |
| `nickname` | String | O | 친구의 닉네임 (친구가 된 시점 기준 복사본) |
| `since` | Long | O | 친구가 된 시각 |

- `nickname`은 목록을 빠르게 그리기 위한 복사본이다. 친구가 닉네임을 바꿔도 자동으로 갱신되지 않으므로, 정확한 값이 필요하면 `users/{friendUid}`를 읽는다.

## `friendRequests/{fromUid_toUid}`

문서 ID를 `"${fromUid}_${toUid}"`로 고정해서 같은 사람에게 요청이 중복으로 쌓이지 않게 한다.

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `fromUid` | String | O | 요청 보낸 사람 |
| `toUid` | String | O | 요청 받은 사람 |
| `fromNickname` | String | O | 보낸 사람 닉네임 (받은 요청 목록 표시용 복사본) |
| `status` | String | O | `pending` \| `accepted` \| `rejected` |
| `createdAt` | Long | O | 요청 보낸 시각 |

### 동작

| 동작 | 처리 |
|---|---|
| 요청 보내기 | `friendRequests/{me_target}`에 `status = pending`으로 `set` |
| 받은 요청 목록 | `whereEqualTo("toUid", me).whereEqualTo("status", "pending")` |
| 보낸 요청 목록 | `whereEqualTo("fromUid", me).whereEqualTo("status", "pending")` |
| 수락 | **WriteBatch** 한 번으로 ① `users/{to}/friends/{from}` 생성 ② `users/{from}/friends/{to}` 생성 ③ 요청 `status = accepted` |
| 거절 | 요청 `status = rejected`로 변경 |
| 친구 삭제 | WriteBatch로 양쪽 `friends` 문서 삭제 |

- 요청을 보내기 전에 확인할 것: 이미 친구인지, 상대가 나에게 보낸 `pending` 요청(`{target_me}`)이 있는지. 후자라면 새로 보내지 않고 그 요청을 수락하도록 안내한다.
- 거절된 뒤 다시 요청하면 같은 문서를 `pending`으로 덮어쓴다 (`createdAt`도 새로).
- 친구 삭제 후 다시 친구가 되려면 새 요청을 보낸다. 이때도 같은 문서 ID를 덮어쓴다.

## `records/{recordId}`

인증 기록 한 건. 문서 ID는 Firestore 자동 ID.

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `userId` | String | O | 기록한 사람의 uid |
| `takenAtMillis` | Long | O | 인증(정리 후) 사진을 찍은 시각 |
| `photoUrl` | String? | | 정리 후 사진(`after.jpg`) 주소. 업로드 전이면 `null` |
| `beforePhotoUrl` | String? | | 정리 전 사진(`before.jpg`) 주소. 없으면 `null` |
| `score` | Int? | | 정리 점수 0~100. 계산 전이면 `null`. 기기에서 `ScoreCalculator`로 기준 사진과 비교해 계산 |
| `missionStartedAt` | Long | O | 이 인증이 속한 미션의 시작 시각 (알림 시각) |

- 저장 순서: ① `db.collection("records").document()`로 ID를 먼저 받는다 → ② 그 ID로 Storage에 사진 업로드 → ③ 다운로드 URL을 넣어 문서 저장.
- 캘린더 월별 조회:
  ```kotlin
  db.collection("records")
      .whereEqualTo("userId", uid)
      .whereGreaterThanOrEqualTo("takenAtMillis", monthStartMillis)
      .whereLessThan("takenAtMillis", nextMonthStartMillis)
      .orderBy("takenAtMillis")
  ```
  → **복합 색인 필요**: `records` — `userId` 오름차순, `takenAtMillis` 오름차순. (처음 쿼리를 실행하면 Logcat에 색인 생성 링크가 뜬다.)

### 기존 코드와의 대응

| 기존 코드 | Firestore |
|---|---|
| `calendar/CertificationRecord.id` | 문서 ID (`recordId`) |
| `CertificationRecord.takenAtMillis` | `takenAtMillis` |
| `CertificationRecord.photoUrl` | `photoUrl` |
| `CertificationRecord.score` | `score` |
| `challenge/MissionRecord.startedAt` | `missionStartedAt` |

`CertificationRecord`에 없는 `userId`, `beforePhotoUrl`, `missionStartedAt`은 캘린더 화면에서 쓰지 않으면 읽을 때 무시해도 된다.

## Storage

```
photos/{uid}/reference.jpg           기준 사진 (계정당 1장, 바꾸면 덮어씀)
photos/{uid}/{recordId}/before.jpg   정리 전 사진
photos/{uid}/{recordId}/after.jpg    정리 후 사진 (인증 사진)
```

- `{recordId}`는 위 `records` 문서 ID와 같다.
- 업로드 후 `downloadUrl`을 `records` 문서의 `beforePhotoUrl` / `photoUrl`에 저장한다.
- 기준 사진은 업로드 후 `downloadUrl`을 `users/{uid}.referencePhotoUrl`에 저장한다.

---

## 보안 규칙 방향 (규칙 파일 작성 시 기준)

| 경로 | 읽기 | 쓰기 |
|---|---|---|
| `users/{uid}` | 로그인한 사용자 누구나 (닉네임 검색용) | 본인만 |
| `users/{uid}/friends/{friendUid}` | 본인만 | 본인, 또는 수락 batch에서 `friendRequests` 상태가 `accepted`로 바뀌는 경우 상대방 |
| `friendRequests/{id}` | `fromUid` 또는 `toUid` 본인 | 생성은 `fromUid == 나`, 상태 변경(수락·거절)은 `toUid == 나` |
| `records/{recordId}` | 본인 (친구 공개 여부는 미정) | 본인만 (`userId == 나`) |
| Storage `photos/{uid}/**` | 본인 (친구 공개 여부는 미정) | 본인만 |

- 수락 batch에서 상대방의 `friends` 문서를 만드는 부분은 `getAfter()`로 같은 batch 안의 요청 문서가 `accepted`인지 확인하는 방식으로 허용한다.

## 아직 정하지 않은 것

- 친구가 내 인증 기록·사진을 볼 수 있는지 (피드 기능 여부에 따라 `records`/Storage 읽기 규칙이 달라짐)
- 닉네임 중복 허용 여부
- 시간 초과된 미션도 `records`에 남길지 (지금 구조는 인증한 기록만 저장)
- 기준 사진을 나중에 바꿀 수 있는지 (바꾸면 이전 기록의 점수와 기준이 달라짐)
- 점수를 계산해서 저장하는 시점 (인증 사진 확정 직후 권장)
- `beforePhotoUrl`이 계속 필요한지: 점수는 기준 사진과 비교하므로, 기록마다 정리 전 사진을 따로 찍을지 결정 필요

## 변경 이력

- 2026-12-07 `users.referencePhotoUrl`, Storage `photos/{uid}/reference.jpg` 추가 (PR #5 점수 계산 요청 반영). 점수는 기기에서 계산하는 것으로 확정
