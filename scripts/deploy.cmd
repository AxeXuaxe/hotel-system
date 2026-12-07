@echo off
setlocal EnableExtensions
if "%DEPLOY_DIR%"=="" (
    echo DEPLOY_FAILED DEPLOY_DIR is not set
    exit /b 1
)
if not exist "target\hotel-system-1.0-SNAPSHOT.jar" (
    echo DEPLOY_FAILED JAR artifact is missing
    exit /b 1
)
if not exist "config\dev.properties" (
    echo DEPLOY_FAILED config\dev.properties is missing
    exit /b 1
)
if not exist "config\test.properties" (
    echo DEPLOY_FAILED config\test.properties is missing
    exit /b 1
)
if not exist "%DEPLOY_DIR%" mkdir "%DEPLOY_DIR%"
if errorlevel 1 exit /b 1
if not exist "%DEPLOY_DIR%\config" mkdir "%DEPLOY_DIR%\config"
if errorlevel 1 exit /b 1
if not exist "%DEPLOY_DIR%\backup" mkdir "%DEPLOY_DIR%\backup"
if errorlevel 1 (
    echo DEPLOY_FAILED backup directory is not available
    exit /b 1
)

copy /Y "target\hotel-system-1.0-SNAPSHOT.jar" "%DEPLOY_DIR%\application.jar" >nul
if errorlevel 1 (
    echo DEPLOY_FAILED cannot copy the new JAR
    call "%~dp0rollback.cmd"
    exit /b 1
)
copy /Y "config\dev.properties" "%DEPLOY_DIR%\config\dev.properties" >nul
if errorlevel 1 (
    echo DEPLOY_FAILED cannot copy dev.properties
    call "%~dp0rollback.cmd"
    exit /b 1
)
copy /Y "config\test.properties" "%DEPLOY_DIR%\config\test.properties" >nul
if errorlevel 1 (
    echo DEPLOY_FAILED cannot copy test.properties
    call "%~dp0rollback.cmd"
    exit /b 1
)
if not exist "%DEPLOY_DIR%\application.jar" (
    echo DEPLOY_FAILED application.jar is missing after copy
    call "%~dp0rollback.cmd"
    exit /b 1
)
if not exist "%DEPLOY_DIR%\config\dev.properties" exit /b 1
if not exist "%DEPLOY_DIR%\config\test.properties" exit /b 1
fc /b "target\hotel-system-1.0-SNAPSHOT.jar" "%DEPLOY_DIR%\application.jar" >nul
if errorlevel 1 (
    echo DEPLOY_FAILED deployed JAR differs from the packaged artifact
    call "%~dp0rollback.cmd"
    exit /b 1
)
echo DEPLOY_OK application.jar and configuration files are in %DEPLOY_DIR%
certutil -hashfile "%DEPLOY_DIR%\application.jar" SHA256
exit /b 0
