#!/usr/bin/env bash
# NEON ESCAPE deployment verification against a base URL.
# Usage: ./scripts/verify-deployment.sh https://game.example.com
# Creates a throwaway test account and submits a test score.
set -u
BASE="${1:?usage: verify-deployment.sh <base-url>}"
JAR="$(mktemp)"; USER="verify_$(date +%s)"; PASS="Verify-$(date +%s)-pass!"
fail=0
check() { if [ "$2" = "$3" ]; then echo "PASS $1 (HTTP $2)"; else echo "FAIL $1 (HTTP $2, expected $3)"; fail=1; fi; }
code() { curl -s -o /tmp/neon-verify-body -w '%{http_code}' "$@"; }
csrf() { awk '$6=="XSRF-TOKEN"{print $7}' "$JAR" | tail -1; }

check "health"        "$(code "$BASE/api/health")" 200; grep -o '"status":"UP"' /tmp/neon-verify-body
check "homepage"      "$(code "$BASE/")" 200
code -c "$JAR" "$BASE/api/health" >/dev/null
check "register"      "$(code -b "$JAR" -c "$JAR" -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $(csrf)" -d "{\"username\":\"$USER\",\"email\":\"$USER@example.com\",\"password\":\"$PASS\"}" "$BASE/api/auth/register")" 201
check "me (JWT)"      "$(code -b "$JAR" "$BASE/api/auth/me")" 200
check "score submit"  "$(code -b "$JAR" -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $(csrf)" -d '{"score":12345,"highestLevelCompleted":3,"crystalsCollected":42}' "$BASE/api/scores")" 201
check "score history" "$(code -b "$JAR" "$BASE/api/scores/my")" 200
check "leaderboard"   "$(code "$BASE/api/leaderboard")" 200; grep -o "$USER" /tmp/neon-verify-body || echo "note: test user not on first leaderboard page"
check "logout"        "$(code -b "$JAR" -c "$JAR" -X POST -H "X-XSRF-TOKEN: $(csrf)" "$BASE/api/auth/logout")" 204
check "me after logout" "$(code -b "$JAR" "$BASE/api/auth/me")" 401
code -c "$JAR" "$BASE/api/health" >/dev/null
check "login"         "$(code -b "$JAR" -c "$JAR" -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $(csrf)" -d "{\"username\":\"$USER\",\"password\":\"$PASS\"}" "$BASE/api/auth/login")" 200
rm -f "$JAR"
[ "$fail" = 0 ] && echo "ALL CHECKS PASSED" || echo "SOME CHECKS FAILED"
exit "$fail"
