# Changelog

## v0.17 — 2026-12-30 (개인용)
- **파일 업로드**: WebView 파일 선택기(`onShowFileChooser`) — 사이트의 `<input type=file>` 클릭 시 폰 파일 선택기로 업로드.
- **파일 다운로드**: `DownloadListener` + DownloadManager(쿠키 전달, Downloads 폴더 저장) + `blob:`/`data:` URL 은 JS로 읽어 저장(`egoDownload` 브리지).
- **탭 자동 정리**: 탭이 5개 이상이면 오래된 탭부터 자동으로 닫음. 상단 **정리** 버튼 + API `{"action":"tabTidy"}`.

## v0.16 — 2026-12-30
- HTTP Basic 아이디를 **아무거나 허용**(`anything` 등)으로 변경 — 비밀번호만 검사.
- 앱 버전명 0.16.

## v0.15 — 2026-12-30
- 터널 동작 중 화면 꺼짐 방지(`FLAG_KEEP_SCREEN_ON`).
- `/diag` 에 lifecycle(pause/stop/destroy)·화면 켜짐 여부 기록.

## v0.14 — 2026-12-30
- `외부` 다이얼로그에 배터리 최적화 예외 버튼, 첫 실행 시 안내 다이얼로그.
- 유지 알림 중요도 기본으로.

## v0.13 — 2026-12-30
- 상단 상태글자 제거·ActionBar 제거로 화면 단순화, 버튼 색/크기 구분(주황 내가 조작 ↔ 초록 AI에게 넘기기, 회색 보조 버튼).
- 상태 변화 알림: 준비 완료 / 주소 변경 / 터널 끊김.
- v12-DNS 대기 해제 시 클립보드 자동 복사 시점 정비.

## v0.12 — 2026-12-30
- DNS 전파 대기 시간 제한(180초) 제거 — 실제로 풀릴 때까지 m:ss 표시.

## v0.11 — 2026-12-30
- Cloudflare DoH 로 호스트명을 확인해 실제 전파 완료 시에만 `연결됨` 으로 표시.
- 복사 버튼은 준비 완료 전 비활성화.

## v0.10 — 2026-12-29
- cloudflared `--protocol http2` 고정 (QUIC 연결 멈춤 회피).
- Registered tunnel connection 이벤트로 상태 전환, 전 로그 `/diag` 노출.

## v0.9 — 2026-12-29
- `/diag` LAN 전용 진단 엔드포인트.

## v0.8 — 2026-12-29
- AI 사용 중 화면 터치 시 자동으로 "내가 조작" 모드 전환.

## v0.7 — 2026-12-29
- 터널 종료 시 4초 후 자동 재시작.

## v0.6 — 2026-12-29
- cloudflared 바이너리를 리눅스 정적 빌드 → **안드로이드(Termux) 빌드**로 교체(Android DNS 사용 가능).

## v0.5 — 2026-12-29
- 상단 버튼 가로 스크롤·축소, 상태줄 분리.

## v0.4 — 2026-12-29
- **Cloudflare Quick Tunnel 내장**: APK 에 cloudflared(arm64) 포함, 앱에서 실행하고 URL 파싱.
- 터널 상태 실시간 표시(시작중/종료/오류+로그), `--es tunnel 1` 자동 시작.
- 외부 설정 다이얼로그에 "주소·사용법 클립보드 복사".

## v0.3 — 2026-12-29
- **DuckDNS + UPnP**: 앱이 DuckDNS IP 갱신(5분), UPnP IGD 로 8787/TCP 포트 매핑(게이트웨이 우선).
- HTTP Basic 5회 실패 → 30초 잠금(429).

## v0.2 — 2026-12-29
- **릴레이 클라이언트**: 폰이 공개 서버로 long-poll(`/phone/next`,`/reply`) 로 명령 수신. `--es relay`, `--es key`.

## v0.1 — 2026-12-29
- 초기 단일 APK: 내장 HTTP 서버(8787) + WebView(탭 여러 개) + 포그라운드 서비스.
- API `/health /cmd /control/*`: goto/snapshot/eval/click/type/shot/tabNew/tabSelect/take/give.
- 한글 입력(JS value setter), take/give 인계, 백그라운드·화면 꺼짐에서 동작.
