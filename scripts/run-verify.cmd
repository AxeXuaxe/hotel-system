@echo off
setlocal EnableExtensions
if "%DEPLOY_DIR%"=="" (
    echo VERIFY_FAILED DEPLOY_DIR is not set
    exit /b 1
)
if "%SELECTED_ENV%"=="" (
    echo VERIFY_FAILED SELECTED_ENV is not set
    exit /b 1
)
if not "%SELECTED_ENV%"=="dev" if not "%SELECTED_ENV%"=="test" (
    echo VERIFY_FAILED unsupported environment %SELECTED_ENV%
    exit /b 1
)
set "CONFIG=%DEPLOY_DIR%\config\%SELECTED_ENV%.properties"
if not exist "%CONFIG%" (
    echo VERIFY_FAILED configuration file is missing: %CONFIG%
    call "%~dp0rollback.cmd"
    exit /b 1
)
if not exist "%DEPLOY_DIR%\application.jar" (
    echo VERIFY_FAILED deployed JAR is missing
    call "%~dp0rollback.cmd"
    exit /b 1
)

echo Running deployed application, environment=%SELECTED_ENV%
java -Dapp.config="%CONFIG%" -jar "%DEPLOY_DIR%\application.jar" demo > "%DEPLOY_DIR%\last-run.txt" 2>&1
set "RC=%ERRORLEVEL%"
type "%DEPLOY_DIR%\last-run.txt"
if not "%RC%"=="0" (
    echo VERIFY_FAILED java process exited with code %RC%
    call "%~dp0rollback.cmd"
    exit /b 1
)
findstr /C:"VERIFY_OK" "%DEPLOY_DIR%\last-run.txt" >nul
if errorlevel 1 (
    echo VERIFY_FAILED demo scenario did not report VERIFY_OK
    call "%~dp0rollback.cmd"
    exit /b 1
)
findstr /C:"environment=%SELECTED_ENV%" "%DEPLOY_DIR%\last-run.txt" >nul
if errorlevel 1 (
    echo VERIFY_FAILED loaded environment is not %SELECTED_ENV%
    call "%~dp0rollback.cmd"
    exit /b 1
)
for /f "tokens=1,* delims==" %%A in ('findstr /B /C:"max.guests.per.room=" "%CONFIG%"') do set "EXPECTED_GUESTS=%%B"
for /f "tokens=1,* delims==" %%A in ('findstr /B /C:"min.stay.days=" "%CONFIG%"') do set "EXPECTED_STAY=%%B"
findstr /C:"maxGuests=%EXPECTED_GUESTS%" "%DEPLOY_DIR%\last-run.txt" >nul
if errorlevel 1 (
    echo VERIFY_FAILED max guests %EXPECTED_GUESTS% was not applied
    call "%~dp0rollback.cmd"
    exit /b 1
)
findstr /C:"minStay=%EXPECTED_STAY%" "%DEPLOY_DIR%\last-run.txt" >nul
if errorlevel 1 (
    echo VERIFY_FAILED min stay %EXPECTED_STAY% was not applied
    call "%~dp0rollback.cmd"
    exit /b 1
)
findstr /C:"LIMIT_GUESTS_OK" "%DEPLOY_DIR%\last-run.txt" >nul
if errorlevel 1 (
    echo VERIFY_FAILED guest limit was not rejected
    call "%~dp0rollback.cmd"
    exit /b 1
)
findstr /C:"LIMIT_STAY_OK" "%DEPLOY_DIR%\last-run.txt" >nul
if errorlevel 1 (
    echo VERIFY_FAILED stay limit was not rejected
    call "%~dp0rollback.cmd"
    exit /b 1
)
echo VERIFY_STAGE_OK environment=%SELECTED_ENV% maxGuests=%EXPECTED_GUESTS% minStay=%EXPECTED_STAY%
exit /b 0
