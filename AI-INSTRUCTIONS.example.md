[폰 브라우저 사용 안내 — 예시 템플릿]

주소: <앱이 복사해준 주소>
인증: HTTP Basic (아이디 anything 또는 아무거나 / 비번 <앱이 만든 랜덤 비번>)
URL에 인증 넣기: https://anything:<비번>@<주소>  (예: .../health)

상태 확인: GET <주소>/health
명령: POST <주소>/cmd , Content-Type: application/json
  {"action":"goto","url":"https://example.com"}  → {ok,loaded,url,title}
  {"action":"snapshot"}  → {url,title,text}
  {"action":"eval","js":"document.title"}  → {value}
  {"action":"click","selector":"#id"}
  {"action":"type","selector":"#id","text":"문자열"}
  {"action":"shot"}  → {image:"<base64 jpeg>"}
  {"action":"tabNew","url":"..."} / {"action":"tabSelect","x":0} / {"action":"tabClose","x":0} / {"action":"state"}
  {"action":"take"}  사용자에게 조작권 넘김 / {"action":"give"}  AI 재개

규칙:
- 로그인·캡차·결제 등 사람이 필요한 일은 take 호출 → 사용자가 폰에서 직접 조작 → give → snapshot 으로 확인. 비밀번호는 묻거나 입력하지 말 것.
- manual 중 다른 명령은 {"ok":false,"error":"manual"}.
- 폰이 꺼지거나 터널이 끊기면 응답이 없음. 주소는 앱을 다시 켜면 바뀔 수 있음(Cloudflare Quick Tunnel).
