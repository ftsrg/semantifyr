#!/bin/sh
if [ "$1" = "--version" ]; then
    echo "runexec 3.35"
    exit 0
fi
# the memory it reports is the limit it was given, which a test can read
memory=1048576
while [ "$1" != "--" ]; do
    if [ "$1" = "--memlimit" ]; then
        memory=$2
    fi
    shift
done
shift
"$@"
returnvalue=$?
echo "starttime=2026-11-18T00:00:00.000000+01:00"
echo "returnvalue=$returnvalue"
echo "walltime=0.1s"
echo "cputime=0.1s"
echo "memory=${memory}B"
