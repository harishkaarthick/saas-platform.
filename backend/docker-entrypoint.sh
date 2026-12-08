#!/bin/sh
set -eu

if [ -z "${SPRING_DATASOURCE_URL:-}" ] && [ -n "${DATABASE_URL:-}" ]; then
  case "$DATABASE_URL" in
    postgres://*) SPRING_DATASOURCE_URL="jdbc:postgresql://${DATABASE_URL#postgres://}" ;;
    postgresql://*) SPRING_DATASOURCE_URL="jdbc:${DATABASE_URL}" ;;
    *) echo "DATABASE_URL must use postgres:// or postgresql://" >&2; exit 1 ;;
  esac
  export SPRING_DATASOURCE_URL
fi

exec "$@"
