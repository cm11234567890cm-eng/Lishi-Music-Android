#!/usr/bin/env bash
set -euo pipefail

for name in STORE_B64 STORE_PASSWORD KEY_ALIAS KEY_PASSWORD SIGNING_CERT_SHA256; do
  if [[ -z "${!name:-}" ]]; then
    echo "::error::Missing Android signing configuration: $name" >&2
    exit 1
  fi
done
expected="${SIGNING_CERT_SHA256,,}"
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || { echo "::error::Invalid signing certificate fingerprint" >&2; exit 1; }
if [[ "${1:-}" == --check ]]; then exit 0; fi

version="${1:?Version required}"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-alpha)?$ ]]
tools="${ANDROID_HOME:?}/build-tools/34.0.0"
umask 077
work="$(mktemp -d "${RUNNER_TEMP:-/tmp}/lishi-sign.XXXXXXXX")"
trap 'rm -rf -- "$work"' EXIT
printf '%s' "$STORE_B64" | base64 --decode > "$work/signing.p12"
"$tools/zipalign" -p -f 4 app/build/outputs/apk/release/app-release-unsigned.apk "$work/aligned.apk"
apk="Global-Music-Android-$version.apk"
"$tools/apksigner" sign --ks "$work/signing.p12" --ks-type PKCS12 --ks-key-alias "$KEY_ALIAS" \
  --ks-pass env:STORE_PASSWORD --key-pass env:KEY_PASSWORD --out "$work/$apk" "$work/aligned.apk"
"$tools/apksigner" verify --verbose --print-certs "$work/$apk" > "$work/apksigner.txt"
actual="$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$work/apksigner.txt")"
if [[ "$actual" != "$expected" ]] || ! grep -Fxq 'Number of signers: 1' "$work/apksigner.txt"; then
  echo '::error::Unexpected signing certificate or signer count' >&2
  exit 1
fi
"$tools/aapt" dump badging "$work/$apk" > "$work/release-manifest.txt"
grep -Fq "package: name='org.lishi.music'" "$work/release-manifest.txt"
grep -Fq "versionName='$version'" "$work/release-manifest.txt"
if grep -q application-debuggable "$work/release-manifest.txt"; then
  echo "::error::Debuggable release APK" >&2
  exit 1
fi
mkdir -p release
cp "$work/$apk" "$work/apksigner.txt" "$work/release-manifest.txt" release/
(cd release && sha256sum "$apk" > SHA256SUMS.txt)
cat release/SHA256SUMS.txt release/apksigner.txt
