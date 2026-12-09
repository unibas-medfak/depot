#!/bin/sh
#
# Fetch a read-only depot access token.
# Prompts for the tenant password and prints the resulting JWT on stdout.
#
# Usage:
#   ./getToken.sh                  Print the JWT
#   ./getToken.sh --link           Print a browse URL with #token=... at /
#   ./getToken.sh --link /path     Print a browse URL with #token=... at /path
#   ./getToken.sh --qr > qr.png    Write a QR code PNG (encodes the browse URL) to stdout
#   ./getToken.sh --qr-term [/path] Print the browse URL as a QR code in the terminal
#                                  (requires qrencode, e.g. brew install qrencode)
#
# Override defaults with env vars:
#   HOST, TENANT, REALM, SUBJECT, MODE, EXPIRATION_DATE

set -eu

HOST="${HOST:-http://localhost:8080}"
case "$HOST" in
    http://*|https://*) ;;
    *) HOST="https://$HOST" ;;
esac
TENANT="${TENANT:-default}"
REALM="${REALM:-test}"
SUBJECT="${SUBJECT:-reader}"
MODE="${MODE:-r}"
EXPIRATION_DATE="${EXPIRATION_DATE:-$(date -v+30d +%Y-%m-%d 2>/dev/null || date -d '+30 days' +%Y-%m-%d)}"

link_mode=false
link_path="/"
qr_mode=false
qr_term_mode=false

while [ $# -gt 0 ]; do
    case "$1" in
        --link)
            link_mode=true
            shift
            if [ $# -gt 0 ] && [ "${1#-}" = "$1" ]; then
                link_path="$1"
                shift
            fi
            ;;
        --qr)
            qr_mode=true
            shift
            ;;
        --qr-term)
            qr_term_mode=true
            shift
            if [ $# -gt 0 ] && [ "${1#-}" = "$1" ]; then
                link_path="$1"
                shift
            fi
            ;;
        -h|--help)
            sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//'
            exit 0
            ;;
        *)
            printf 'Unknown argument: %s\n' "$1" >&2
            exit 2
            ;;
    esac
done

modes=0
for m in "$qr_mode" "$link_mode" "$qr_term_mode"; do
    [ "$m" = true ] && modes=$((modes + 1))
done
if [ "$modes" -gt 1 ]; then
    printf '%s\n' '--qr, --qr-term and --link are mutually exclusive' >&2
    exit 2
fi

if [ "$qr_term_mode" = true ] && ! command -v qrencode >/dev/null 2>&1; then
    printf '%s\n' '--qr-term requires qrencode (e.g. brew install qrencode / apt install qrencode)' >&2
    exit 1
fi

case "$link_path" in
    /*) ;;
    *) link_path="/$link_path" ;;
esac

trap 'stty echo 2>/dev/null || true' EXIT

printf "Password for tenant '%s': " "$TENANT" >&2
stty -echo
IFS= read -r password
stty echo
printf '\n' >&2

escape_json() {
    printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g'
}

body=$(printf '{"tenant":"%s","password":"%s","realm":"%s","subject":"%s","mode":"%s","expirationDate":"%s"}' \
    "$(escape_json "$TENANT")" \
    "$(escape_json "$password")" \
    "$(escape_json "$REALM")" \
    "$(escape_json "$SUBJECT")" \
    "$(escape_json "$MODE")" \
    "$(escape_json "$EXPIRATION_DATE")")

if [ "$qr_mode" = true ]; then
    tmp=$(mktemp)
    trap 'stty echo 2>/dev/null || true; rm -f "$tmp"' EXIT
    http_status=$(curl -sS -o "$tmp" -w '%{http_code}' -X POST "$HOST/admin/qr" \
        -H 'Content-Type: application/json' \
        -H 'Accept: image/png' \
        -d "$body")
    if [ "$http_status" != "200" ]; then
        printf 'Failed to obtain QR (HTTP %s). Response:\n' "$http_status" >&2
        cat "$tmp" >&2
        printf '\n' >&2
        exit 1
    fi
    cat "$tmp"
    exit 0
fi

response=$(curl -sS -X POST "$HOST/admin/register" \
    -H 'Content-Type: application/json' \
    -d "$body")

token=$(printf '%s' "$response" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')

if [ -z "$token" ]; then
    printf 'Failed to obtain token. Response:\n%s\n' "$response" >&2
    exit 1
fi

if [ "$link_mode" = true ]; then
    printf '%s%s#token=%s\n' "$HOST" "$link_path" "$token"
elif [ "$qr_term_mode" = true ]; then
    url=$(printf '%s%s#token=%s' "$HOST" "$link_path" "$token")
    qrencode -t ANSIUTF8 -l L -m 2 "$url"
    printf '%s\n' "$url"
else
    printf '%s\n' "$token"
fi
