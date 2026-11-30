@rem
@rem Gradle start up script for Windows
@rem

@if "%DEBUG%"=="" @echo off

@rem Set local scope for the variables with windows NT shell
if "%OS%"=="Windows_NT" setlocal

@rem Resolve the "APP_HOME" and "APP_BASE_NAME"
set APP_HOME=%~dp0
set APP_BASE_NAME=%~n0

@rem Default to the current directory if not set
if "%APP_HOME%"=="" set APP_HOME=%CD%

set CLASSPATH=%APP_HOME%\gradle\wrapper\gradle-wrapper.jar

@rem Find java.exe
if defined JAVA_HOME goto findJavaFromJavaHome

set JAVA_EXE=java.exe
%JAVA_EXE% -version >NUL 2>&1
if %ERRORLEVEL% equ 0 goto init

echo ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH.
goto fail

:findJavaFromJavaHome
set JAVA_HOME=%JAVA_HOME:"=%
set JAVA_EXE=%JAVA_HOME%/bin/java.exe

if exist "%JAVA_EXE%" goto init

echo ERROR: JAVA_HOME is set to an invalid directory: %JAVA_HOME%
goto fail

@rem Get command-line arguments
set ARGS=

:init
set DEFAULT_JVM_OPTS="-Xmx64m" "-Xms64m"

%JAVA_EXE% %DEFAULT_JVM_OPTS% %JAVA_OPTS% %GRADLE_OPTS% -Dorg.gradle.appname="%APP_BASE_NAME%" -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %ARGS%
if errorlevel 1 goto fail
goto end

:fail
rem Remove old "pause" statements
rem set /p dummy=
echo.
echo ERROR: Failed to start the %APP_BASE_NAME%.
exit /b 1

:end
@endlocal
