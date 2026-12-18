#!/bin/bash
set -eu
cd "$(dirname "$0")/../.."
lib=native/libairplay/lib
plist=native/libplist
ssl=${OPENSSL_PREFIX:-/opt/homebrew/opt/openssl@3}
out=$(mktemp -d)
trap 'rm -f "$out/session_test"; rmdir "$out"' EXIT
sources=()
for f in "$lib"/*.c; do
    case "$f" in */dnssd.c|*/httpd.c|*/raop.c) continue ;; esac
    sources+=("$f")
done
cc -std=gnu11 -DPLIST_210 -DPLIST_230 -DNOHOLD -DHAVE_CONFIG_H -D_GNU_SOURCE \
    -I"$lib" -I"$lib/llhttp" -I"$lib/playfair" -I"$plist/include" -I"$plist" \
    -I"$plist/src" -I"$plist/libcnary/include" -I"$ssl/include" -L"$ssl/lib" \
    -Wno-comment -Wno-deprecated-declarations -Wno-implicit-function-declaration \
    native/tests/session_test.c "${sources[@]}" "$lib"/{llhttp,playfair}/*.c \
    app/src/main/cpp/dnssd_stub.c "$plist"/src/*.c "$plist"/libcnary/node*.c \
    -lcrypto -lm -lpthread -o "$out/session_test"
"$out/session_test"
