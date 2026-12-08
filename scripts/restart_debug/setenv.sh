# catalina.sh sources this file every time it starts Tomcat, however Tomcat is started.
# dspace can write to webapps (for the namespace link) and restart Tomcat, so drop anything there except links to the
# DSpace webapp before Tomcat deploys it. Stopping Tomcat must keep working, so "catalina.sh stop" skips this.
if [ "$1" != "stop" ]; then
  WEBAPPS=/usr/local/tomcat/webapps
  # A read-only folder would survive rm -rf, so make the folders writable first. find does not follow links.
  find "$WEBAPPS" -type d ! -perm -u+w -exec chmod u+w {} +
  find "$WEBAPPS" -mindepth 1 -maxdepth 1 \
    ! \( -lname /dspace/webapps/server -o -lname /dspace/webapps/server/ \) -exec rm -rf {} +
  # Refuse to start Tomcat if anything else is still there.
  LEFT=$(find "$WEBAPPS" -mindepth 1 -maxdepth 1 ! \( -lname /dspace/webapps/server -o -lname /dspace/webapps/server/ \))
  if [ -n "$LEFT" ]; then
    echo "setenv.sh: cannot clean $WEBAPPS, not starting Tomcat: $LEFT" >&2
    exit 1
  fi
fi
