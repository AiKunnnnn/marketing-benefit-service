#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd)
exec java -Dloader.main=com.example.marketingbenefit.migration.MigrationCli \
    -cp "$PROJECT_ROOT/target/marketing-benefit-service-0.0.1-SNAPSHOT.jar" \
    org.springframework.boot.loader.launch.PropertiesLauncher "$@"
