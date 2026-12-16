#!/usr/bin/env bash
# One-time setup so GitHub Actions can publish signed APK/AAB releases.
#
# It creates an upload keystore (unless you already have one), then stores the signing secrets
# and the API address in your GitHub repository using the GitHub CLI (https://cli.github.com).
#
#   ./scripts/setup-github.sh greatsanatanai/sanatan
#
# Needs: gh (logged in with `gh auth login`), keytool (comes with any JDK) and base64.
set -euo pipefail

need() {
  command -v "$1" > /dev/null 2>&1 || { echo "Missing tool: $1" >&2; exit 1; }
}
need gh
need keytool
need base64

REPO="${1:-}"
if [ -z "$REPO" ]; then
  REPO="$(gh repo view --json nameWithOwner --jq .nameWithOwner)"
fi
echo "Repository: $REPO"

read -r -p "Sanatan AI API address (https://...): " API_URL
case "$API_URL" in
  https://*) ;;
  *) echo "The API address must start with https://" >&2; exit 1 ;;
esac
read -r -p "Google web client ID (optional, press Enter to skip): " GOOGLE_ID

KEYSTORE="${KEYSTORE:-upload-keystore.jks}"
if [ -f "$KEYSTORE" ]; then
  echo "Using the existing keystore $KEYSTORE"
  read -r -s -p "Keystore password: " PASS
  echo
  read -r -p "Key alias [upload]: " ALIAS
  ALIAS="${ALIAS:-upload}"
else
  ALIAS=upload
  read -r -s -p "Choose a keystore password (at least 6 characters): " PASS
  echo
  keytool -genkeypair -v -keystore "$KEYSTORE" -alias "$ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=Sanatan AI, O=Sanatan AI, C=IN"
  echo
  echo "Created $KEYSTORE. Back it up somewhere safe: without it you cannot update the app on Google Play."
fi

base64 < "$KEYSTORE" | tr -d '\n' | gh secret set ANDROID_KEYSTORE_BASE64 --repo "$REPO"
printf '%s' "$PASS" | gh secret set ANDROID_KEYSTORE_PASSWORD --repo "$REPO"
printf '%s' "$ALIAS" | gh secret set ANDROID_KEY_ALIAS --repo "$REPO"
gh variable set SANATAN_API_URL --repo "$REPO" --body "$API_URL"
if [ -n "$GOOGLE_ID" ]; then
  gh variable set GOOGLE_WEB_CLIENT_ID --repo "$REPO" --body "$GOOGLE_ID"
fi

# Let the workflow create releases. Best effort: an organisation policy may need changing by an admin.
gh api -X PUT "repos/$REPO/actions/permissions/workflow" -f default_workflow_permissions=write > /dev/null 2>&1 \
  || echo "Note: could not change workflow permissions; if releases fail, enable Settings > Actions > General > Workflow permissions > Read and write."

echo
echo "Done. Push to the main branch (or run Actions > Android > Run workflow) to publish a release."
echo "Never commit $KEYSTORE; it is already listed in .gitignore."
