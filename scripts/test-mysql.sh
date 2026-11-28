#!/bin/sh
set -eu
# This profile resets data. Refuse to run it against an application database.
# Without TEST_DB_URL, Testcontainers starts a throwaway MySQL 8.4 (Docker required).
case "${TEST_DB_URL:-jdbc:tc:mysql:8.4:///tutorconnect_test}" in
  jdbc:mysql://*/tutorconnect_test|jdbc:mysql://*/tutorconnect_test\?*) ;;
  jdbc:tc:mysql:*:///tutorconnect_test|jdbc:tc:mysql:*:///tutorconnect_test\?*) ;;
  *) echo 'TEST_DB_URL must target the dedicated tutorconnect_test database.' >&2; exit 1 ;;
esac
mvn -B -Dspring.profiles.active=test-mysql verify "$@"
