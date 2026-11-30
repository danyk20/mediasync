@echo off
rem The MediaSync command line on Windows (docs/desktop.md). MediaSync.exe has no console, so its output would not
rem show in a terminal: this runs the same program with the Java runtime bundled in the installation.
"%~dp0..\..\runtime\bin\java.exe" -cp "%~dp0..\*" io.github.danyk20.mediasync.desktop.MainKt %*
