#!/bin/bash
# dspace can write to webapps (for the namespace link) and restart Tomcat, so drop anything there except links to the
# DSpace webapp before Tomcat deploys it.
find /usr/local/tomcat/webapps -mindepth 1 -maxdepth 1 \
  ! \( -lname /dspace/webapps/server -o -lname /dspace/webapps/server/ \) -exec rm -rf {} +
FILE=do_debug.txt
if [ -f "$FILE" ]; then
  export JPDA_ADDRESS="*:8000"
  ./catalina.sh jpda run
else
  export JPDA_ADDRESS="localhost:8000"
  ./catalina.sh run
fi
