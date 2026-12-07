@echo off
setlocal
cd /d "%~dp0.."
if exist "%ProgramFiles%\Git\bin\bash.exe" (
    "%ProgramFiles%\Git\bin\bash.exe" scripts/run-web-neon.sh %*
) else (
    echo Git Bash was not found. Run bash scripts/run-web-neon.sh from Git Bash or WSL.
    exit /b 1
)
exit /b %errorlevel%
