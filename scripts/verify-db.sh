#!/usr/bin/env bash
# Run the full suite against a isolated database, leaving development data alone.
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
command -v docker >/dev/null
command -v mvn >/dev/null

POSTGRES_PASSWORD=$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')
export POSTGRES_PASSWORD
export POSTGRES_DB=classroom_booking_test
export POSTGRES_USER=classroom_test
export POSTGRES_HOST=127.0.0.1
# An inherited JDBC_URL must never redirect tests to the development database.
unset JDBC_URL

compose=(docker compose --env-file /dev/null -f docker-compose.test.yml
    -p "classroom-tests-$$")
cleanup() {
    "${compose[@]}" down --volumes
}
trap cleanup EXIT

"${compose[@]}" up -d --wait --wait-timeout 60 database
address=$("${compose[@]}" port database 5432)
export POSTGRES_PORT="${address##*:}"
# Web integration tests require an explicit URL; this is the containerized test database.
export JDBC_URL="jdbc:postgresql://127.0.0.1:${POSTGRES_PORT}/${POSTGRES_DB}"

# A clean build prevents stale execution data from inflating coverage.
mvn --batch-mode --no-transfer-progress -Ddb.integration=true clean verify
