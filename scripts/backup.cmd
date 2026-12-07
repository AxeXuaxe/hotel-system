@echo off
setlocal EnableExtensions
if "%DEPLOY_DIR%"=="" (
    echo BACKUP_FAILED DEPLOY_DIR is not set
    exit /b 1
)
if not exist "%DEPLOY_DIR%" mkdir "%DEPLOY_DIR%"
if errorlevel 1 (
    echo BACKUP_FAILED cannot create %DEPLOY_DIR%
    exit /b 1
)
if not exist "%DEPLOY_DIR%\backup" mkdir "%DEPLOY_DIR%\backup"
if errorlevel 1 (
    echo BACKUP_FAILED backup directory is not available
    exit /b 1
)
if not exist "%DEPLOY_DIR%\config" mkdir "%DEPLOY_DIR%\config"
if errorlevel 1 (
    echo BACKUP_FAILED config directory is not available
    exit /b 1
)

if exist "%DEPLOY_DIR%\application.jar" (
    copy /Y "%DEPLOY_DIR%\application.jar" "%DEPLOY_DIR%\backup\previous-application.jar" >nul
    if errorlevel 1 (
        echo BACKUP_FAILED cannot save the previous JAR, update is stopped
        exit /b 1
    )
    if not exist "%DEPLOY_DIR%\backup\previous-application.jar" (
        echo BACKUP_FAILED previous JAR was not written
        exit /b 1
    )
    echo BACKUP_OK previous JAR saved
) else (
    echo BACKUP_SKIP previous JAR is absent, this is the first deployment
)

if exist "%DEPLOY_DIR%\config\dev.properties" (
    copy /Y "%DEPLOY_DIR%\config\dev.properties" "%DEPLOY_DIR%\backup\dev.properties" >nul
    if errorlevel 1 (
        echo BACKUP_FAILED cannot save dev.properties, update is stopped
        exit /b 1
    )
)
if exist "%DEPLOY_DIR%\config\test.properties" (
    copy /Y "%DEPLOY_DIR%\config\test.properties" "%DEPLOY_DIR%\backup\test.properties" >nul
    if errorlevel 1 (
        echo BACKUP_FAILED cannot save test.properties, update is stopped
        exit /b 1
    )
)
exit /b 0
