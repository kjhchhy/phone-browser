# phone-browser — 안드로이드 폰을 AI의 브라우저로

**APK 하나**로 끝나는 안드로이드 폰 브라우저 브리지.
Termux·PC·루팅 없이, 폰 안의 WebView(시스템 Chromium)를 AI(어시스턴트)가 외부 HTTP(S) API 로 조종하고
사람은 폰 화면에서 바로 조작권을 가져올 수 있습니다. (v0.16, Android 12 실기기 검증)

**설치 안내 페이지: https://kjhchhy.github.io/phone-browser/install.html** (APK 다운로드·영상·FAQ)

## 주요 기능
- **단일 APK (약 10MB)** — 설치 후 앱만 열면 끝. Termux 불필요.
- 내장 WebView 브라우저: 여러 탭(5개 초과 시 오래된 탭 자동 정리 · `정리` 버튼 · `tabTidy`), 파일 업로드/다운로드, JS 실행, 클릭/타이핑, 화면 텍스트 추출, JPEG 스크린샷.
- **사람↔AI 인계**: AI가 쓰는 중 화면을 손으로 만지면 자동으로 "내가 조작" 모드로 전환(AI 명령 차단), 상단 버튼으로 "AI에게 넘기기".
- **외부 접속 3가지** (`외부` 버튼):
  1. **Cloudflare Quick Tunnel 자동** (내장 `cloudflared`) — 계정·포트포워딩 불필요, HTTPS 자동, CGNAT 도 가능.
     주의: 주소(`https://<random>.trycloudflare.com`)는 앱/터널 재시작마다 바뀌고, 새 주소가 Cloudflare DNS에 올라가기까지 수십 초~수 분(경험상 1~8분) 걸립니다. 앱이 DoH 로 확인해 실제로 준비되면 `연결됨` 으로 표시하고 AI용 안내문을 클립보드에 자동 복사합니다.
  2. **DuckDNS + UPnP 포트 자동** — `http://<이름>.duckdns.org:8787` **고정 주소**. 앱이 UPnP(IGD)로 공유기 8787/TCP 를 열고 DuckDNS IP를 5분마다 갱신(비암호화 HTTP, 공인 IP·UPnP 필요).
  3. **릴레이(선택)** — 폰이 외부 호스트로 long-poll 요청을 걸어 명령을 받음(CGNAT/포트포워딩 불가 환경용, 별도 릴레이 서버 필요).
- 상태줄 없는 깔끔한 화면. 준비 완료/주소 변경/터널 끊김은 알림·토스트로 안내.
- `외부` 다이얼로그: 터널 URL·대기시간·오류 로그, 클립보드 복사(준비 전 비활성), 배터리 최적화 예외 설정, UPnP 열기, DuckDNS 설정.

## 요구사항
- Android 7.0+ (최신 WebView 권장; Android 12/삼성 기기 검증)
- 빌드: JDK 21, Android SDK `platforms;android-34`, `build-tools;35.0.0`, python3
  (`build.sh` 의 `SDK`, `JDK` 경로는 환경에 맞게 수정)
- cloudflared arm64 바이너리: `scripts/get-cloudflared.sh` 가 Termux 저장소에서 추출해 `jniLibs/arm64-v8a/libcloudflared.so` 로 저장 (저장소에는 바이너리를 커밋하지 않음)

## 빌드
```bash
bash build.sh          # → build/phone-browser.apk
```
- `k.jks` 가 없으면 테스트 키를 자동 생성(암호 `android`). 배포 시 자기 키로 서명하세요.
- `AndroidManifest.xml` 의 `android:debuggable="true"` 는 개발용 — 배포 전 제거.

## 설치
```bash
adb install -r build/phone-browser.apk
adb shell am start -n kr.egophone.browser/.MainActivity
```

## 앱 사용법
1. 앱 실행 → 상단 버튼 **내가 조작**(주황) / **새 탭** / **탭 닫기** / **외부**
2. `외부` → **Cloudflare 자동 터널 켜기** (또는 DuckDNS 이름·토큰 입력 후 **저장·갱신**)
3. `터널: ... 연결됨` 이 되면 **AI용 안내문(주소·비번·명령 예시)** 이 클립보드에 자동 복사됨 → AI 채팅에 붙여넣기
   (템플릿: [`AI-INSTRUCTIONS.example.md`](AI-INSTRUCTIONS.example.md))
4. 다시 복사: `외부` → **주소·사용법 클립보드 복사**
5. 터널이 끊기면 4초 뒤 자동 재시작하며 새 주소를 다시 복사합니다.
   - 백그라운드 유지: `외부` → **배터리 최적화 예외** (삼성: 설정 → 애플리케이션 → 폰 브라우저 → 배터리 → 제한 없음 / 최근 앱 잠금 권장)
   - 터널 동작 중에는 화면이 꺼지지 않습니다.

## HTTP API
- 인증: **HTTP Basic — 아이디 아무거나(`anything` 등), 비밀번호는 앱이 만든 랜덤 값**.
  `http://<아이디>:<비번>@<주소>/...` URL 인증도 가능. 실패 5회 → 30초 잠금(429).
- 주소: `http://<폰IP>:8787` (LAN) · `https://xxxx.trycloudflare.com` (터널) · `http://name.duckdns.org:8787` (DDNS)

| 경로 | 설명 |
|---|---|
| `GET /health` | `{ok, manual, version, tunnel}` |
| `GET /diag` | (LAN 전용, 인증 없음) 터널 상태·로그 |
| `GET /control` | 사람용 조작 페이지(스크린샷·탭·터치·글자·이동·take/give) |
| `GET /control/state` | `{manual, reason, tabs:[url], current}` |
| `GET /control/shot` | 현재 탭 JPEG 스크린샷 |
| `POST /control/act` | `{a: take｜give｜tab{x}｜tap{x,y}｜text{t}｜key{t}｜scroll{y}｜go{t}}` |
| `POST /cmd` | AI용 구조화 명령 (`Content-Type: application/json`) |

`POST /cmd` 본문 `{"action":"..."}` (+ 필요시 `"timeout_s"`):
- `goto` `{url}` → `{ok,loaded,url,title}`
- `snapshot` → `{url,title,text}` (본문 텍스트, 최대 15만자)
- `eval` `{js}` → `{value}`
- `click` `{selector}` / `type` `{selector,text}`
- `shot` → `{image:"<base64 jpeg>"}`
- `tabNew` `{url}` / `tabSelect` `{x}` / `tabClose` `{x}` / `state`
- `take` / `give` — 사람 조작권 인계. manual 중 다른 명령은 `{"ok":false,"error":"manual"}`.

## 보안·주의
- **공개 HTTP 모드(DDNS/직접)는 암호화 없음** — 랜덤 24자 비번 + 5회 잠금뿐. 민감한 용도는 HTTPS 터널을 쓰세요.
- **`eval` 은 페이지에서 임의 JS 실행**이며 WebView 개발자 도구 수준 권한(쿠키·입력값 접근 가능)입니다. 신뢰하는 AI에게만 쓰고, 로그인/결제는 `take` 로 사람이 직접 하세요. 비밀번호를 AI에게 입력시키지 마세요.
- 시스템 WebView 특성상 일부 사이트는 동작이 다르거나 차단될 수 있습니다(UA 는 일반 Chrome 모바일로 설정).
- 파일 업로드(`<input type=file>`), 팝업/새 창(`target=_blank`), 다운로드 등은 미지원.
- 앱을 최근 목록에서 스와이프 종료하면 서버·터널이 중지됩니다.

## 라이선스
MIT — [LICENSE](LICENSE). third-party: [CREDITS.md](CREDITS.md).
