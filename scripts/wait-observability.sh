#!/usr/bin/env bash
set -euo pipefail
# Retry limits and ports are stand parameters; this is readiness, not race ordering.
urls=(
  "http://localhost:${APP_PORT:-8080}/actuator/health"
  "http://localhost:${GRAFANA_PORT:-53000}/api/health"
  'http://localhost:53100/ready'
  'http://localhost:59009/ready'
  'http://localhost:53200/ready'
  'http://localhost:52345/-/ready'
)
for url in "${urls[@]}"; do
  ready=false
  for ((attempt=0; attempt<90; attempt++)); do
    if curl --fail --silent --max-time 2 "$url" >/dev/null; then
      ready=true
      break
    fi
    sleep 1
  done
  if [[ "$ready" != true ]]; then
    printf 'Не готов: %s. Проверьте make status и make logs.\n' "$url" >&2
    exit 1
  fi
  printf 'Готов: %s [замер этого запуска]\n' "$url"
done
