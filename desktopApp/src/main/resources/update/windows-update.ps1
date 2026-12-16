# Installs the downloaded MSI over the installed MediaSync once it has quit, then starts MediaSync again whatever
# msiexec answers: a failed upgrade rolls back to the version that was there (docs/adr/0011-in-app-updates.md).
# Arguments, in this order: PID of the MediaSync that is quitting, the MSI, the folder MediaSync is installed in,
# the launcher, the log file. Paths are arguments only.
param(
    [int]$ProcessId,
    [string]$Msi,
    [string]$InstallDir,
    [string]$Launcher,
    [string]$Log
)

function Write-Log([string]$Text) {
    Add-Content -LiteralPath $Log -Value ("{0:o} {1}" -f (Get-Date), $Text)
}

if (Get-Process -Id $ProcessId -ErrorAction SilentlyContinue) {
    Write-Log "waiting for MediaSync ($ProcessId) to quit"
    Wait-Process -Id $ProcessId -Timeout 60 -ErrorAction SilentlyContinue
}
if (Get-Process -Id $ProcessId -ErrorAction SilentlyContinue) {
    Write-Log "MediaSync is still running after 60 s: the update is not installed"
    Remove-Item -LiteralPath $Msi -ErrorAction SilentlyContinue
    exit 1
}

$arguments = @('/i', "`"$Msi`"", '/passive', '/norestart', "INSTALLDIR=`"$InstallDir`"")
$install = Start-Process -FilePath 'msiexec.exe' -ArgumentList $arguments -Wait -PassThru
Write-Log "msiexec finished with exit code $($install.ExitCode)"
Remove-Item -LiteralPath $Msi -ErrorAction SilentlyContinue
Start-Process -FilePath $Launcher
