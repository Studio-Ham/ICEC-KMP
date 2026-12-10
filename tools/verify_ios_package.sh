#!/bin/bash
# Verify the bundle ID, home label and AdMob IDs of one ICEC iOS app.
# Usage: tools/verify_ios_package.sh <qa|production> <App.app|App.ipa> [production.xcconfig]
# A simulator or device .app and an exported .ipa are accepted.
# production requires the production xcconfig. The live IDs are never printed.
set -euo pipefail

die() { echo "verify_ios_package: $*" >&2; exit 1; }
usage() { die "usage: $0 <qa|production> <app-bundle-or-ipa> [production-xcconfig]"; }

[ $# -ge 2 ] && [ $# -le 3 ] || usage
channel=$1 package=${2%/} config=${3:-}
demo=ca-app-pub-3940256099942544
keys="ADMOB_APPLICATION_ID ADMOB_HOME_UNIT_ID ADMOB_PHOTO_RESULT_UNIT_ID ADMOB_MOCHI_SAVED_UNIT_ID"

case $channel in
  qa)
    [ -z "$config" ] || die "qa does not take a production xcconfig."
    bundle_id=com.studioham.icec.qa name=ICEC-QA
    expected=("$demo~1458002511" "$demo/2435281174" "$demo/2435281174" "$demo/2435281174")
    ;;
  production)
    [ -f "$config" ] || die "production requires the production xcconfig."
    bundle_id=com.studioham.icec name=ICEC
    expected=()
    for key in $keys; do
      values=$(tr -d '\r' < "$config" | sed -n "s/^[[:space:]]*$key[[:space:]]*=[[:space:]]*//p" | sed 's/[[:space:]]*$//')
      count=$(printf '%s' "$values" | grep -c '' || true)
      [ "$count" -eq 1 ] || die "the production xcconfig must set $key exactly once (found $count)."
      expected+=("$values")
    done
    publisher=${expected[0]%%~*}
    [[ ${expected[0]} =~ ^ca-app-pub-[0-9]{16}~[0-9]+$ ]] && [ "$publisher" != "$demo" ] \
      || die "production requires a live AdMob app ID."
    for unit in "${expected[@]:1}"; do
      [[ $unit =~ ^$publisher/[0-9]+$ ]] || die "production ad units must be units of the app ID publisher."
    done
    [ "$(printf '%s\n' "${expected[@]:1}" | sort -u | wc -l)" -eq 3 ] \
      || die "production requires three distinct ad units."
    ;;
  *) usage ;;
esac

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
plist=$work/Info.plist

case $package in
  *.ipa)
    [ -f "$package" ] || die "$package is not a file."
    apps=$(zipinfo -1 "$package" | sed -n 's#^\(Payload/[^/]*\.app\)/.*#\1#p' | sort -u)
    [ "$(printf '%s' "$apps" | grep -c '' || true)" -eq 1 ] || die "the IPA must contain exactly one Payload/*.app."
    unzip -p "$package" "$apps/Info.plist" > "$plist" || die "the IPA app has no Info.plist."
    ;;
  *.app)
    [ -f "$package/Info.plist" ] || die "$package is not an app bundle."
    cp "$package/Info.plist" "$plist"
    ;;
  *) die "$package must be an .app bundle or an .ipa file." ;;
esac

value() { plutil -extract "$1" raw -o - "$plist" 2>/dev/null || true; }

[ "$(value CFBundleIdentifier)" = "$bundle_id" ] || die "the bundle ID is not $bundle_id."
[ "$(value CFBundleDisplayName)" = "$name" ] || die "the home label (CFBundleDisplayName) is not $name."
[ "$(value ICECBannerUnitIDs)" = 3 ] || die "ICECBannerUnitIDs must contain three ad units."
actual=("$(value GADApplicationIdentifier)" "$(value ICECBannerUnitIDs.0)" "$(value ICECBannerUnitIDs.1)" "$(value ICECBannerUnitIDs.2)")
for i in 0 1 2 3; do
  [ "${actual[$i]}" = "${expected[$i]}" ] || die "the AdMob IDs do not match the $channel channel."
done

echo "verify_ios_package: OK $channel $bundle_id \"$name\" $(value CFBundleShortVersionString) ($(value CFBundleVersion))"
