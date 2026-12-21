#!/usr/bin/env bash
set -euo pipefail

# Generates a persistent Android debug/release keystore locally (NEVER commit the keystore to Git!).
OUT_FILE="${1:-sublivo-fixed-debug.keystore}"
ALIAS="${2:-androiddebugkey}"
PASS="${3:-android}"

keytool -genkey -v \
  -keystore "$OUT_FILE" \
  -storepass "$PASS" \
  -alias "$ALIAS" \
  -keypass "$PASS" \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=Sublivo AI,O=Sublivo,C=PS"

echo ""
echo "✅ Keystore created: $OUT_FILE"
echo "Copy the Base64 string below into GitHub Repo -> Settings -> Secrets and variables -> Actions -> DEBUG_KEYSTORE_BASE64"
echo "------------------------------------------------------------"
base64 -w 0 "$OUT_FILE" 2>/dev/null || base64 "$OUT_FILE"
echo ""
echo "------------------------------------------------------------"
echo "Keep '$OUT_FILE' backed up safely outside the repository."
