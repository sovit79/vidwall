<img src="docs/images/banner.png" alt="VidWall" width="100%">

# VidWall

**인스타그램·쓰레드·X의 동영상을 공유(press Share)해서 저장하고, 홈 화면 라이브 배경 / 잠금 화면 정지 배경으로 설정하는 안드로이드 앱.**

[🇺🇸 English](README.en.md) · [📱 Google Play](https://play.google.com/store/apps/details?id=com.sovit.vidwall) (내부 테스트) · [⬇️ GitHub APK](../../releases) · [📄 개인정보처리방침](docs/privacy.html)

![license](https://img.shields.io/badge/license-Proprietary-22d3ee) ![platform](https://img.shields.io/badge/platform-Android%2010%2B-0ea5e9) ![kotlin](https://img.shields.io/badge/Kotlin-Compose-f59e0b) ![locales](https://img.shields.io/badge/UI%20languages-77-22d3ee)

## 기능

| 기능 | 설명 |
|---|---|
| 공유 → 저장 | 인스타그램 릴스, 쓰레드, X 링크를 공유 시트에서 **VidWall**을 선택하면 동영상을 받아 저장 |
| 앱에서 링크 붙여넣기 | 메인 화면 "링크로 저장" 카드에 링크를 붙여넣고 바로 받기 |
| 홈 라이브 배경 | ① 버튼 → 안드로이드 라이브 월페이퍼 미리보기 → "월페이퍼 설정" |
| 잠금 / 홈 정지 배경 | ②③ 버튼 → 동영상 첫 장면을 화면 비율에 맞춰 가운데 기준 꽉 채움(center-crop)으로 저장 |
| 기본 번들 영상 | 앱에 "용" 영상이 포함되어 첫 실행부터 바로 미리보기·적용 가능(무료) |
| 변경 횟수 | 기본 영상은 무료, 직접 추가한 영상은 적용 1회당 1회 차감(처음 3회 무료) |
| 77개 언어 | 기기 언어 자동(영어 기본 / 한국어 / 75개 추가 로케일, RTL 포함) |
| 모든 화면 크기 | 최대 폭 640dp 가운데 정렬 + 스크롤, 미리보기 높이 화면 비율 자동, 회전·폴더블 대응 |

## 배포 채널별 결제

| 빌드 flavor | 배포처 | 결제 수단 | 상품 |
|---|---|---|---|
| `play` | Google Play | Google Play Billing 8.3 (소모성 인앱 상품) | `vidwall_credits_1000` · ₩1,000 = 1,000회 |
| `github` | GitHub Release APK | PayApp (카드·휴대폰·계좌이체) → [결제 워커](../yt-sub-proxy) 주문 폴링 | ₩1,000 = 1,000회 |

- `play` flavor에는 `com.android.billingclient:billing-ktx`만 포함(`playImplementation`)되고 `github` flavor에는 포함되지 않는다.
- `github` flavor는 `app/src/github/.../Billing.kt` + `PayActivity.kt`를 사용한다. 워커 `/api/checkout {plan:"v1000", phone}` → PayApp `payurl` → 브라우저 결제 → `/api/order?id=` 폴링 → `status=paid` & `key` 확인 시 1,000회 충전(중복 지급 방지: 영수증 key를 prefs에 기록).
- 서버 금액·지급량은 워커의 `PLANS`에 하드코드되어 있고 클라이언트 금액은 신뢰하지 않는다.

## 빌드

```bash
# 요구: JDK 17 + Android SDK (compileSdk 36 / build-tools)
./gradlew :app:assemblePlayDebug --console=plain      # Play용 (Play Billing)
./gradlew :app:assembleGithubDebug --console=plain    # GitHub 직접 배포용 (PayApp)
./gradlew :app:bundlePlayRelease --console=plain      # Play Console 업로드용 AAB
./gradlew :app:assembleGithubRelease --console=plain  # GitHub Release APK
./gradlew :app:testPlayDebugUnitTest :app:testGithubDebugUnitTest
```

릴리즈 서명은 저장소 밖 `keystore.properties`(`storeFile`·`storePassword`·`keyAlias`·`keyPassword`)가 있을 때만 적용된다. 없으면 서명 없는 릴리즈가 만들어지고 디버그 빌드는 그대로 동작한다. `keystore/`·`keystore.properties`는 `.gitignore`에 있다.

## 구조

```
app/src/main/java/com/sovit/vidwall/
  MainActivity.kt          Compose UI (크레딧·링크 입력·미리보기·목록·적용 버튼)
  ShareActivity.kt         SEND 인텐트 수신(동영상 파일/텍스트 링크) → 저장 화면
  LinkDownloader.kt        인스타그램(embed HTML)·Threads·X(fxtwitter·vxtwitter·syndication) 추출
  VideoRepo.kt             files/videos 저장, 프레임 추출, centerCrop, MediaStore 내보내기, 기본 영상 복사
  VideoWallpaperService.kt WallpaperService + MediaPlayer (SCALE_TO_FIT_WITH_CROPPING)
  Credits.kt               변경 횟수(SharedPreferences, 첫 3회 무료)
  Billing.kt               (src/play) Google Play Billing 8.x 소모성 상품
  Billing.kt / PayActivity.kt (src/github) PayApp 체크아웃 + 주문 폴링
app/src/main/res/raw/dragon_default.mp4   기본 번들 영상
app/src/main/res/values*/strings.xml      77개 언어 (기본 영어, values-ko 한국어)
```

## 검증 (실기기 LG LM-V510N, Android 12)

| 항목 | 결과 |
|---|---|
| 공유 수신 (IG 릴스 링크) | 3.2 MB 저장, 목록 표시 |
| 인앱 링크 입력 | X 링크 3.9 MB 저장, 자동 선택 |
| 홈 라이브 배경 | `mWallpaperComponent=com.sovit.vidwall/.VideoWallpaperService`, 2초 프레임 차이 50.47% |
| 잠금 화면 정지 배경 | 상태 메시지 "잠금 화면 배경 설정 완료", lock wallpaper state 갱신 |
| 기본 번들 영상 | 첫 설치 시 목록 1개·자동 선택, ① 적용 시 크레딧 변화 없음(무료) |
| 추가 영상 크레딧 | X 영상 적용 1회에 크레딧 3 → 2 |
| 다른 화면 크기 | `wm size 720x1280` / `1600x1200` 레이아웃 정상, 홈 배경 여백 없음 |
| 언어 | 스페인어 리소스로 임시 빌드해 UI 렌더 확인(한국어 복원), 77개 로케일 aapt2 컴파일 확인 |
| Play Billing | 코드·서명 빌드 완료, 실제 결제창은 Play Console 상품 등록 후 확인 필요 |
| PayApp 직접 결제 | `/api/checkout` 주문 생성 + PayApp 페이지 열림 + 복귀 시 대기 화면 확인, 실제 ₩1,000 결제는 사용자 1회 결제로 확인 필요 |

## 함정 (직접 겪은 것)

1. 안드로이드는 서드파티 앱이 **동영상 자체를 잠금 화면 배경**으로 지정할 수 없다 — 라이브 배경(홈) 또는 정지 프레임(잠금/홈)만 가능하다.
2. `WallpaperService.Engine.onSurfaceChanged`는 4인자 `(holder, format, width, height)`를 오버라이드해야 한다.
3. 번역 리소스에서 문자열 안에 `\n` 외의 백슬래시가 있으면 AAPT가 `Invalid unicode escape sequence`로 빌드를 깨뜨린다. 따옴표는 `’`/`”`로 치환해 두면 안전하다.
4. 77개 로케일을 세미콜론으로 한 번에 번역할 때 `%1$s` 자리표시자를 `__PHS__` 같은 ASCII 토큰으로 보호하고 복원해야 한다. 번역기가 토큰의 밑줄을 줄이는 경우가 있어 유연한 정규식 복원과 실패 시 영어 폴백이 필요하다.
5. 리소스 오류를 고친 뒤에도 merge 리소스가 같은 오류를 내면 `app/build`가 캐시다 — `rm -rf app/build` 후 재빌드.
6. `./gradlew testDebugUnitTest`는 flavor 도입 후 모호해진다 — `testPlayDebugUnitTest` / `testGithubDebugUnitTest`.
7. GitHub 공유 링크 추출은 3단 폴백(fxtwitter → vxtwitter → cdn.syndication.twimg.com)으로 둬야 하나가 죽어도 동작한다.
8. Play Console에서 형제 앱들이 쓰는 9:16 스크린샷 규칙: 1080x2340 원본은 거부되므로 1080x1920으로 크롭/합성해야 한다.

## 개인정보

서버에 동영상·링크·개인정보를 저장하지 않는다. 모든 영상은 기기 내부 `files/videos`에만 저장된다. 자세한 내용은 [docs/privacy.html](docs/privacy.html).

## 라이선스

**Proprietary — All rights reserved.** 소스는 열람·참고 목적으로 공개된다. 사전 서면 허가 없이 복사·수정·배포·재판매·파생물 작성 불가. 자세한 내용은 [LICENSE](LICENSE). (이전에 MIT로 배포된 커밋/릴리스에는 그 시점의 MIT 조건이 계속 적용된다.)

## ☕ 후원 (Solana)

| 코인 | 주소 |
|---|---|
| SOL · USDC · USDT | `7ezFFRe8fvEPPFySXcgUZoh9sHWN7De7gDCEVceVgDGm` |

- 위 주소는 Solana 전용입니다. SPL 토큰만 보내세요. 다른 네트워크로 보낸 자산은 복구할 수 없습니다.
- 위와 다른 주소를 요구하는 메시지는 모두 사기입니다.
- 가장 큰 후원은 Play 스토어 구매와 기본 영상 외 추가 영상 결제입니다. 그다음이 코인입니다.

## 관련 저장소

- [yt-sub-proxy](../yt-sub-proxy) — GitHub flavor 결제에 쓰는 PayApp/PayPal 크레딧 워커
- [yt-llm-subtitle-extension](../yt-llm-subtitle-extension) — 같은 결제 스택을 쓰는 자막 리번역 확장
