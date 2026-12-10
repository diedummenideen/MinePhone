@echo off
cd /d %~dp0
java -jar phone-relay.jar %*
pause
