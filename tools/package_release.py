"""Build and verify an ICEC package for QA or production."""

import argparse
from datetime import datetime, timezone
from pathlib import Path
import plistlib
import re
import shutil
import subprocess
import sys
import tempfile
from zipfile import BadZipFile, ZipFile


ROOT = Path(__file__).resolve().parents[1]
OUTPUT_ROOT = ROOT / "build" / "distribution"
CONFIG_ROOT = Path.home() / ".icec" / "admob"
DEMO_PUBLISHER = "ca-app-pub-3940256099942544"
AD_ID = re.compile(r"ca-app-pub-[0-9]{16}[~/][0-9]+")
APP_BUNDLE_ID = "com.studioham.icec"

CONFIG_KEYS = {
    "android": (
        "icec.admob.appId",
        "icec.admob.homeUnitId",
        "icec.admob.photoResultUnitId",
        "icec.admob.mochiSavedUnitId",
    ),
    "ios": (
        "ADMOB_APPLICATION_ID",
        "ADMOB_HOME_UNIT_ID",
        "ADMOB_PHOTO_RESULT_UNIT_ID",
        "ADMOB_MOCHI_SAVED_UNIT_ID",
    ),
}
DEMO_IDS = {
    "android": (f"{DEMO_PUBLISHER}~3347511713",) + (f"{DEMO_PUBLISHER}/9214589741",) * 3,
    "ios": (f"{DEMO_PUBLISHER}~1458002511",) + (f"{DEMO_PUBLISHER}/2435281174",) * 3,
}


def production_ids(platform, config):
    keys = CONFIG_KEYS[platform]
    values = {}
    for line in config.read_text().splitlines():
        key, _, value = map(str.strip, line.partition("="))
        if key in keys:
            if key in values:
                raise ValueError(f"Duplicate AdMob setting: {key}")
            values[key] = value

    missing = [key for key in keys if key not in values]
    if missing:
        raise ValueError(f"Missing production AdMob settings: {', '.join(missing)}")

    app_id, *units = (values[key] for key in keys)
    publisher, _, _ = app_id.partition("~")
    if not re.fullmatch(r"ca-app-pub-[0-9]{16}~[0-9]+", app_id) or publisher == DEMO_PUBLISHER:
        raise ValueError("Production requires a live AdMob app ID.")
    if len(set(units)) != 3 or any(not re.fullmatch(rf"{publisher}/[0-9]+", unit) for unit in units):
        raise ValueError("Production requires three distinct ad units from the app publisher.")
    return (app_id, *units)


def run(command):
    with subprocess.Popen(
        command, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        text=True, errors="replace",
    ) as process:
        for line in process.stdout:
            sys.stderr.write(AD_ID.sub("<AdMob ID>", line))
        if process.wait():
            raise RuntimeError(f"{Path(command[0]).name} failed. See the build log above.")


def verify_ios_plist(info, expected):
    if info.get("CFBundleIdentifier") != APP_BUNDLE_ID:
        raise ValueError("The archive or IPA has an unexpected bundle identifier.")
    if info.get("GADApplicationIdentifier") != expected[0] or info.get("ICECBannerUnitIDs") != list(expected[1:]):
        raise ValueError("The iOS package AdMob settings do not match the selected channel.")


def verify_package(args, artifact, expected):
    with ZipFile(artifact) as package:
        if args.platform == "android":
            # AAPT stores string resource values in the base module's protobuf resource table.
            resources = package.read("base/resources.pb").decode("utf-8", errors="replace")
            if set(AD_ID.findall(resources)) != set(expected):
                raise ValueError("The Android bundle AdMob IDs do not match the selected channel.")
        else:
            entries = [
                name for name in package.namelist()
                if name.count("/") == 2 and name.startswith("Payload/") and name.endswith(".app/Info.plist")
            ]
            if len(entries) != 1:
                raise ValueError("The IPA must contain one application Info.plist.")
            verify_ios_plist(plistlib.loads(package.read(entries[0])), expected)

    if args.platform == "android":
        run([
            "./gradlew", ":androidApp:verifyAdMobBundle", *android_distribution_flags(args),
            f"-Picec.distributionBundle={artifact.resolve()}",
        ])


def android_distribution_flags(args):
    flags = [f"-Picec.distribution={args.channel}"]
    if args.channel == "production":
        flags.append(f"-Picec.admob.productionProperties={args.admob_config}")
    return flags


def build_android(args, output):
    run(["./gradlew", ":androidApp:bundleRelease", *android_distribution_flags(args)])
    bundle = ROOT / "androidApp/build/outputs/bundle/release/androidApp-release.aab"
    return Path(shutil.copy2(bundle, output / f"ICEC-{args.channel}.aab"))


def build_ios(args, output, expected):
    archive = output / f"ICEC-{args.channel}.xcarchive"
    artifact = output / f"ICEC-{args.channel}.ipa"
    flags = ["-destination", "generic/platform=iOS"]
    if args.derived_data:
        flags.extend(["-derivedDataPath", str(args.derived_data)])
    if args.channel == "production":
        flags.extend(["-xcconfig", str(args.admob_config)])
    if args.team_id:
        flags.append(f"DEVELOPMENT_TEAM={args.team_id}")
    if args.profile:
        flags.extend([
            "CODE_SIGN_STYLE=Manual",
            "CODE_SIGN_IDENTITY=Apple Distribution",
            f"ICEC_PROVISIONING_PROFILE={args.profile}",
        ])
    if args.version:
        flags.append(f"MARKETING_VERSION={args.version}")
    if args.build_number:
        flags.append(f"CURRENT_PROJECT_VERSION={args.build_number}")

    run([
        "asc", "xcode", "archive",
        "--project", "iosApp/iosApp.xcodeproj",
        "--scheme", "iosApp",
        "--configuration", "Release",
        "--archive-path", str(archive),
        *[f"--xcodebuild-flag={flag}" for flag in flags],
    ])
    info_path = archive / "Products" / "Applications" / "ICEC.app" / "Info.plist"
    verify_ios_plist(plistlib.loads(info_path.read_bytes()), expected)

    options = {
        "destination": "export",
        "manageAppVersionAndBuildNumber": False,
        "method": "app-store-connect",
        "signingStyle": "manual" if args.profile else "automatic",
        "testFlightInternalTestingOnly": args.channel == "qa",
    }
    if args.team_id:
        options["teamID"] = args.team_id
    if args.profile:
        options["signingCertificate"] = "Apple Distribution"
        options["provisioningProfiles"] = {APP_BUNDLE_ID: args.profile}

    export_options = output / "ExportOptions.plist"
    export_options.write_bytes(plistlib.dumps(options))
    run([
        "asc", "xcode", "export",
        "--archive-path", str(archive),
        "--export-options", str(export_options),
        "--ipa-path", str(artifact),
    ])
    return artifact


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("platform", choices=("android", "ios"))
    parser.add_argument("channel", choices=("qa", "production"))
    parser.add_argument("--admob-config", type=Path, help="Local production AdMob configuration")
    parser.add_argument("--verify", type=Path, metavar="PACKAGE", help="Verify the AdMob IDs of an existing AAB or IPA")
    parser.add_argument("--team-id", help="iOS signing team")
    parser.add_argument("--profile", help="iOS provisioning profile for manual signing")
    parser.add_argument("--version", help="iOS marketing version override")
    parser.add_argument("--build-number", help="iOS build number override")
    parser.add_argument("--derived-data", type=Path, help="iOS derived data directory")
    args = parser.parse_args()

    if args.channel == "qa" and args.admob_config:
        parser.error("--admob-config applies to production only.")
    if args.profile and not args.team_id:
        parser.error("--profile requires --team-id.")
    if args.platform == "android" and any(
        (args.team_id, args.profile, args.version, args.build_number, args.derived_data)
    ):
        parser.error("The signing and version options apply to iOS.")

    if args.channel == "qa":
        expected = DEMO_IDS[args.platform]
    else:
        suffix = "properties" if args.platform == "android" else "xcconfig"
        args.admob_config = (args.admob_config or CONFIG_ROOT / f"{args.platform}-production.{suffix}").expanduser().resolve()
        expected = production_ids(args.platform, args.admob_config)

    if args.verify:
        artifact = args.verify
    else:
        OUTPUT_ROOT.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix=".icec-", dir=OUTPUT_ROOT) as staging:
            staging_path = Path(staging)
            output = staging_path / "package"
            output.mkdir()
            artifact = build_android(args, output) if args.platform == "android" else build_ios(args, output, expected)
            verify_package(args, artifact, expected)
            stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
            final = OUTPUT_ROOT / f"{args.platform}-{args.channel}-{stamp}-{staging_path.name[6:]}"
            output.rename(final)
            artifact = final / artifact.name
        print(artifact)
        return

    verify_package(args, artifact, expected)
    print(f"Verified {args.platform} {args.channel} AdMob IDs: {artifact}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, RuntimeError, BadZipFile) as error:
        sys.exit(AD_ID.sub("<AdMob ID>", str(error)))
