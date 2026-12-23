#!/bin/sh
# Starts @TITLE@ with the Java that comes with it.
here=$(dirname "$(readlink -f "$0")")
exec "$here/runtime/bin/java" @OPTIONS@ -cp "$here/app/*" @MAIN@ "$@"
