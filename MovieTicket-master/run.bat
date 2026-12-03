@echo off
cd /d "%~dp0"
java -cp ".;mongo-java-driver.jar" MovieTicket local
