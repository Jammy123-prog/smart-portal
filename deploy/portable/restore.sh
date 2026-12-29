#!/usr/bin/env sh
# Start the portal on a new device.
#   1. Load the prebuilt images for this machine's CPU; build them locally if absent.
#   2. Start the portal with the bundled data folder.
set -eu
cd "$(dirname "$0")"

case "$(uname -m)" in
  x86_64 | amd64) ARCH=amd64 ;;
  aarch64 | arm64 | arm) ARCH=arm64 ;;
  *) echo "Unsupported CPU architecture: $(uname -m)"; exit 1 ;;
esac

if [ ! -f data/portal.mv.db ]; then
  echo "ERROR: data/portal.mv.db is missing. Restore it from your backup before starting." >&2
  exit 1
fi

if [ -f "images-$ARCH.tar" ]; then
  docker load -i "images-$ARCH.tar"
else
  echo "No prebuilt images for $ARCH, building locally..."
  sh build.sh
fi

docker compose up -d
echo ""
echo "Portal: http://localhost:$(grep -E '^PORTAL_PORT=' .env | cut -d= -f2)"
echo "Stop:   docker compose down        (data in ./data is kept)"
