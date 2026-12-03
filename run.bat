@echo off
cd /d "%~dp0MovieTicket-master"
java -cp ".;mongo-java-driver.jar" MovieTicket local
