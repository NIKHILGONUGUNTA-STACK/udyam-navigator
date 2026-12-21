@echo off
@rem Maven Wrapper bootstrap for Windows — delegates to cached Apache Maven 3.9.16 if present.
setlocal
set "MVN_VERSION=3.9.16"
if exist "%USERPROFILE%\.m2\wrapper\dists\apache-maven-%MVN_VERSION%" (
  for /d %%D in ("%USERPROFILE%\.m2\wrapper\dists\apache-maven-%MVN_VERSION%\*") do (
    if exist "%%D\bin\mvn.cmd" (
      call "%%D\bin\mvn.cmd" %*
      exit /b %ERRORLEVEL%
    )
  )
)
where mvn >nul 2>nul
if %ERRORLEVEL% EQU 0 (
  mvn %*
  exit /b %ERRORLEVEL%
)
echo Apache Maven %MVN_VERSION% not found. Run: mvn wrapper:wrapper or install Maven 3.9+.
exit /b 1
