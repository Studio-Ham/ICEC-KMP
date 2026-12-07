#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 4 || $# -gt 5 ]]; then
  echo "Usage: $0 <qa|production> <output-directory> <team-id> <profile-name> [build-number]" >&2
  exit 2
fi

channel="$1"
mkdir -p "$2"
output="$(cd "$2" && pwd)"
team="$3"
profile="$4"
build_number="${5:-}"
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

case "$channel" in
  qa)
    scheme=iosApp-QA
    configuration=QA
    app_name=ICEC-QA
    bundle_id=com.studioham.icec.qa
    internal_only=true
    ;;
  production)
    scheme=iosApp
    configuration=Release
    app_name=ICEC
    bundle_id=com.studioham.icec
    internal_only=false
    ;;
  *)
    echo "Select qa or production." >&2
    exit 2
    ;;
esac

archive="$output/$app_name.xcarchive"
ipa="$output/$app_name.ipa"
export_options="$output/ExportOptions.plist"

extra_flags=()
verify_args=()
if [[ "$channel" == production ]]; then
  production_config="${ICEC_IOS_PRODUCTION_CONFIG:-$HOME/.icec/admob/ios-production.xcconfig}"
  if [[ ! -r "$production_config" ]]; then
    echo "Set ICEC_IOS_PRODUCTION_CONFIG to the production AdMob xcconfig." >&2
    exit 1
  fi
  extra_flags+=(--xcodebuild-flag=-xcconfig "--xcodebuild-flag=$production_config")
  verify_args+=("$production_config")
fi
if [[ -n "$build_number" ]]; then
  extra_flags+=("--xcodebuild-flag=CURRENT_PROJECT_VERSION=$build_number")
fi

asc xcode archive --project iosApp/iosApp.xcodeproj --scheme "$scheme" \
  --configuration "$configuration" --archive-path "$archive" \
  --xcodebuild-flag=-destination --xcodebuild-flag=generic/platform=iOS \
  "--xcodebuild-flag=DEVELOPMENT_TEAM=$team" --xcodebuild-flag=CODE_SIGN_STYLE=Manual \
  "--xcodebuild-flag=CODE_SIGN_IDENTITY=Apple Distribution" \
  "--xcodebuild-flag=ICEC_PROVISIONING_PROFILE=$profile" ${extra_flags[@]+"${extra_flags[@]}"} 2>&1 |
  sed -E 's/ca-app-pub-[0-9]{16}[~/][0-9]+/<AdMob ID>/g'

apps=("$archive"/Products/Applications/*.app)
if [[ ${#apps[@]} -ne 1 || ! -d "${apps[0]}" ]]; then
  echo "Expected one application in the archive." >&2
  exit 1
fi
tools/verify_ios_package.sh "$channel" "${apps[0]}" ${verify_args[@]+"${verify_args[@]}"}
codesign --verify --strict "${apps[0]}"

/usr/libexec/PlistBuddy -c 'Clear dict' \
  -c 'Add :method string app-store-connect' \
  -c 'Add :destination string export' \
  -c 'Add :signingStyle string manual' \
  -c 'Add :signingCertificate string Apple Distribution' \
  -c "Add :teamID string $team" \
  -c 'Add :manageAppVersionAndBuildNumber bool false' \
  -c "Add :testFlightInternalTestingOnly bool $internal_only" \
  -c 'Add :provisioningProfiles dict' \
  -c "Add :provisioningProfiles:$bundle_id string $profile" "$export_options"

asc xcode export --archive-path "$archive" --export-options "$export_options" --ipa-path "$ipa"
tools/verify_ios_package.sh "$channel" "$ipa" ${verify_args[@]+"${verify_args[@]}"}
verification_dir="$(mktemp -d)"
trap 'rm -rf "$verification_dir"' EXIT
unzip -q "$ipa" 'Payload/*' -d "$verification_dir"
codesign --verify --strict "$verification_dir"/Payload/*.app
printf '%s\n' "$ipa"
