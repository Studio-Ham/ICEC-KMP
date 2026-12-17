#!/bin/bash
# Compare the ICEC source with the file that AdMob reads at the host root.
set -euo pipefail

cd "$(dirname "$0")/.."
source_file=site/app-ads.txt
url=https://studio-ham.github.io/app-ads.txt

if [[ ! -s "$source_file" ]]; then
    echo "Missing or empty file: $source_file" >&2
    exit 1
fi

published=$(mktemp)
trap 'rm -f "$published"' EXIT
response=$(curl --fail --silent --show-error --max-time 20 \
    --output "$published" --write-out '%{http_code} %{content_type}' "$url")

case "$response" in
    '200 text/plain'|'200 text/plain;'*) ;;
    *)
        echo "Unexpected response from $url: $response" >&2
        exit 1
        ;;
esac

if ! cmp -s "$source_file" "$published"; then
    echo "$source_file differs from $url" >&2
    exit 1
fi
echo "$source_file matches $url"
