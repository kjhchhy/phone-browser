# Credits / Third-party

- **cloudflared** (Cloudflare Tunnel client) — Apache License 2.0.
  The bundled `libcloudflared.so` for arm64 is extracted from the Termux
  `cloudflared` package (packages.termux.dev) so that it runs on Android
  (bionic linker / Android DNS). Get it again with `scripts/get-cloudflared.sh`.
- **Android WebView** (system Chromium) — used as the browser engine.
