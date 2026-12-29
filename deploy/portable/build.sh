#!/usr/bin/env sh
# Build the two images from the prebuilt artifacts in this folder.
# Needs Docker and network access to pull the base images (once).
set -eu
cd "$(dirname "$0")"

docker build -t smart-portal-backend:portable backend
docker build -t smart-portal-frontend:portable frontend
echo "Images built."
