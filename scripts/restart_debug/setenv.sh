# catalina.sh sources this file every time it starts Tomcat, however Tomcat is started.
# dspace can write to webapps (for the namespace link) and restart Tomcat, so drop anything there except links to the
# DSpace webapp before Tomcat deploys it.
find /usr/local/tomcat/webapps -mindepth 1 -maxdepth 1 \
  ! \( -lname /dspace/webapps/server -o -lname /dspace/webapps/server/ \) -exec rm -rf {} +
