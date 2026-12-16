#!/bin/sh
# Build the self-contained macOS .app bundle (arm64) and copy it to ../dist/ARCH-ICOM.app
set -e
cd "$(dirname "$0")/.."
./gradlew :desktop:createDistributable
mkdir -p ../dist
rm -rf ../dist/ARCH-ICOM.app
cp -R desktop/build/compose/binaries/main/app/ARCH-ICOM.app ../dist/ARCH-ICOM.app
echo "Built ../dist/ARCH-ICOM.app"
