#!/usr/bin/env sh
# Assemble a portable bundle (program + data + settings) for moving the portal
# to another device. Run from the repository root after building the artifacts:
#   backend/target/smart-portal-backend-*.jar   (mvn -DskipTests package)
#   frontend/dist                              (npm run build)
# The dev backend must be stopped, so that the database file is consistent.
#
# Output: release/smart-portal-portable-<date>/ and the same folder as .tar.gz
set -eu
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
cd "$ROOT"

JAR=$(ls backend/target/smart-portal-backend-*.jar 2>/dev/null | head -n 1)
[ -n "$JAR" ] || { echo "ERROR: backend jar not found, run: mvn -DskipTests package" >&2; exit 1; }
[ -f frontend/dist/index.html ] || { echo "ERROR: frontend/dist not found, run: npm run build" >&2; exit 1; }
[ -f backend/data/portal.mv.db ] || { echo "ERROR: backend/data/portal.mv.db not found" >&2; exit 1; }

NAME="smart-portal-portable-$(date +%Y%m%d-%H%M)"
OUT="release/$NAME"
rm -rf "$OUT"
mkdir -p "$OUT/backend" "$OUT/frontend" "$OUT/data"

cp "$JAR" "$OUT/backend/app.jar"
cp -R frontend/dist "$OUT/frontend/dist"
cp deploy/nginx.conf "$OUT/frontend/nginx.conf"
cp deploy/portable/backend.Dockerfile "$OUT/backend/Dockerfile"
cp deploy/portable/frontend.Dockerfile "$OUT/frontend/Dockerfile"
cp deploy/portable/docker-compose.yml deploy/portable/restore.sh deploy/portable/build.sh \
   deploy/portable/restore.bat deploy/portable/build.bat "$OUT/"
cp deploy/portable/.env.example "$OUT/.env"
[ -f deploy/portable/HOWTO.md ] && cp deploy/portable/HOWTO.md "$OUT/"

# Copying fails with "device or resource busy" if the backend is still running.
# The lock file is not copied: H2 recreates it.
cp backend/data/portal.mv.db "$OUT/data/portal.mv.db"

if [ -n "$(ls release/images-*.tar 2>/dev/null)" ]; then
  cp release/images-*.tar "$OUT/"
else
  echo "NOTE: no release/images-*.tar found. The bundle will build images on the target device." >&2
fi

(cd "$OUT" && find . -type f ! -name SHA256SUMS -exec sha256sum {} + | sort -k2 > SHA256SUMS)
tar -czf "$OUT.tar.gz" -C release "$NAME"
echo "Bundle: $ROOT/$OUT"
echo "Archive: $ROOT/$OUT.tar.gz"
du -sh "$OUT" "$OUT.tar.gz"
