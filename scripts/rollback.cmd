@echo off
setlocal EnableExtensions
if "%DEPLOY_DIR%"=="" (
    echo ROLLBACK_FAILED DEPLOY_DIR is not set
    exit /b 1
)
if not exist "%DEPLOY_DIR%\backup\previous-application.jar" (
    echo ROLLBACK_IMPOSSIBLE previous artifact is absent
    exit /b 2
)
copy /Y "%DEPLOY_DIR%\backup\previous-application.jar" "%DEPLOY_DIR%\application.jar" >nul
if errorlevel 1 (
    echo ROLLBACK_FAILED could not restore previous JAR
    exit /b 1
)
if exist "%DEPLOY_DIR%\backup\dev.properties" (
    if not exist "%DEPLOY_DIR%\config" mkdir "%DEPLOY_DIR%\config"
    copy /Y "%DEPLOY_DIR%\backup\dev.properties" "%DEPLOY_DIR%\config\dev.properties" >nul
    if errorlevel 1 (
        echo ROLLBACK_FAILED could not restore dev.properties
        exit /b 1
    )
)
if exist "%DEPLOY_DIR%\backup\test.properties" (
    if not exist "%DEPLOY_DIR%\config" mkdir "%DEPLOY_DIR%\config"
    copy /Y "%DEPLOY_DIR%\backup\test.properties" "%DEPLOY_DIR%\config\test.properties" >nul
    if errorlevel 1 (
        echo ROLLBACK_FAILED could not restore test.properties
        exit /b 1
    )
)
echo ROLLBACK_OK previous application.jar restored
exit /b 0
