#!/bin/sh
set -eu
exec java -jar /app/app.jar --spring.profiles.active=production
