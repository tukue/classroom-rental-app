#!/usr/bin/env bash
# Real browser smoke test with its own isolated database and app process.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
command -v docker >/dev/null
command -v mvn >/dev/null
command -v node >/dev/null
# Prefer the Playwright binary installed by CI over system browser wrappers.
if [[ -z "${WEB_BROWSER_BIN:-}" ]]; then
    for candidate in \
        "$HOME"/.cache/ms-playwright/chromium_headless_shell-*/chrome-headless-shell-linux64/chrome-headless-shell \
        "$HOME"/.cache/ms-playwright/chromium_headless_shell-*/chrome-linux/headless_shell \
        "$HOME"/.cache/ms-playwright/chromium-*/chrome-linux64/chrome \
        "$HOME"/.cache/ms-playwright/chromium-*/chrome-linux/chrome; do
        if [[ -x "$candidate" ]]; then WEB_BROWSER_BIN="$candidate"; break; fi
    done
fi
if [[ -z "${WEB_BROWSER_BIN:-}" ]]; then
    for candidate in chromium chromium-browser google-chrome; do
        if command -v "$candidate" >/dev/null; then
            WEB_BROWSER_BIN=$(command -v "$candidate")
            break
        fi
    done
fi
: "${WEB_BROWSER_BIN:?Set WEB_BROWSER_BIN to a Chromium executable}"
export WEB_BROWSER_BIN
printf 'Browser executable: %s\n' "$WEB_BROWSER_BIN"
export POSTGRES_PASSWORD
POSTGRES_PASSWORD=$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')
export POSTGRES_DB=classroom_booking_test POSTGRES_USER=classroom_test POSTGRES_HOST=127.0.0.1
unset JDBC_URL
compose=(docker compose --env-file /dev/null -f docker-compose.test.yml -p "classroom-ui-$$")
run_dir=$(mktemp -d /tmp/classroom-ui-XXXXXX)
app_pid=''
cleanup() {
    if [[ -n "$app_pid" ]]; then kill "$app_pid" 2>/dev/null || true; wait "$app_pid" 2>/dev/null || true; fi
    "${compose[@]}" down --volumes
}
trap cleanup EXIT
"${compose[@]}" up -d --wait --wait-timeout 60 database
address=$("${compose[@]}" port database 5432)
export POSTGRES_PORT="${address##*:}"
# Explicit URL overrides the private managed URL imported by normal Spring Boot startup.
export JDBC_URL="jdbc:postgresql://127.0.0.1:${POSTGRES_PORT}/${POSTGRES_DB}"
mvn --batch-mode --no-transfer-progress -DskipTests package > "$run_dir/build.log" 2>&1 || { tail -50 "$run_dir/build.log"; exit 1; }
java -jar target/classroom-booking-system-1.0.0-SNAPSHOT-web.jar --server.port=0 --server.address=127.0.0.1 --spring.config.import= --app.database.seed-demo=true > "$run_dir/app.log" 2>&1 &
app_pid=$!
for ((attempt=0; attempt<120; attempt++)); do
    if grep -Eq 'Tomcat started on port [0-9]+' "$run_dir/app.log"; then break; fi
    if ! kill -0 "$app_pid" 2>/dev/null; then cat "$run_dir/app.log"; exit 1; fi
    sleep 1
done
web_port=$(sed -nE 's/.*Tomcat started on port ([0-9]+).*/\1/p' "$run_dir/app.log" | tail -1)
if [[ -z "$web_port" ]]; then cat "$run_dir/app.log"; exit 1; fi
export WEB_SMOKE_URL="http://127.0.0.1:$web_port"
node scripts/test-web-ui.cjs
printf 'Browser logs: %s\n' "$run_dir"
