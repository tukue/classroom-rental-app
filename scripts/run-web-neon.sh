#!/usr/bin/env bash
# Run the web app with the managed PostgreSQL URL in the private project .env.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
if [[ ! -f .env ]]; then
    echo "Copy .env.example to .env and set the managed database JDBC_URL and credentials." >&2
    exit 1
fi
set -a
source .env
set +a
if [[ -z "${JDBC_URL:-}" || "$JDBC_URL" != jdbc:postgresql://* || "$JDBC_URL" == *example.invalid* ]]; then
    echo "Set JDBC_URL in .env to the managed PostgreSQL JDBC URL." >&2
    exit 1
fi
if [[ -z "${POSTGRES_USER:-}" || "$POSTGRES_USER" == your_neon_user || -z "${POSTGRES_PASSWORD:-}" ]]; then
    echo "Set POSTGRES_USER and POSTGRES_PASSWORD in .env to the managed database credentials." >&2
    exit 1
fi
echo "Starting Classroom Rental App using the managed database configured in .env."
exec mvn spring-boot:run "$@"
