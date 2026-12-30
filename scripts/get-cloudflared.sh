#!/bin/bash
# Termux aarch64 cloudflared .deb 을 받아 jniLibs/arm64-v8a/libcloudflared.so 로 추출한다.
set -e
cd "$(dirname "$0")/.."
mkdir -p jniLibs/arm64-v8a
python3 - <<'P'
import urllib.request, gzip, re, lzma, tarfile, io, os
UA={"User-Agent":"Mozilla/5.0"}
idx=urllib.request.urlopen(urllib.request.Request("https://packages-cf.termux.dev/apt/termux-main/dists/stable/main/binary-aarch64/Packages.gz", headers=UA), timeout=60).read()
txt=gzip.decompress(idx).decode("utf-8","replace")
blk=[b for b in txt.split("\n\n") if b.startswith("Package: cloudflared")][0]
fn=re.search(r"Filename: (\S+)", blk).group(1)
url="https://packages-cf.termux.dev/apt/termux-main/"+fn
print("downloading", url)
deb=urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=120).read()
off=8; files={}
while off < len(deb):
    hdr=deb[off:off+60]; name=hdr[:16].decode().strip().rstrip('/'); size=int(hdr[48:58].decode().strip())
    off+=60; files[name]=deb[off:off+size]; off += size + (size%2)
raw=lzma.decompress(files['data.tar.xz'])
tf=tarfile.open(fileobj=io.BytesIO(raw))
for m in tf.getmembers():
    if m.name.endswith('/bin/cloudflared'):
        out='jniLibs/arm64-v8a/libcloudflared.so'
        open(out,'wb').write(tf.extractfile(m).read()); os.chmod(out, 0o755)
        print("saved", out)
        break
P
