#!/bin/sh
# Run ARCH-ICOM from source (requires JDK 17).
cd "$(dirname "$0")/.." && exec ./gradlew :desktop:run "$@"
