# Installs the downloaded MSI over the installed MediaSync once it has quit, then starts MediaSync again whatever
# msiexec answers: a failed upgrade rolls back to the version that was there (docs/adr/0011-in-app-updates.md).
# Arguments, in this order: PID of the MediaSync that is quitting, the MSI, the folder MediaSync is installed in,
# the launcher. Paths are arguments only. Everything written to the output goes to the update log.
param(
    [int]$ProcessId,
    [string]$Msi,
    [string]$InstallDir,
    [string]$Launcher
)

# The launcher is the parent of MediaSync's Java process, so both must be gone before msiexec replaces the files.
function Get-Running {
    Get-Process -ErrorAction SilentlyContinue | Where-Object { $_.Id -eq $ProcessId -or $_.Path -eq $Launcher }
}

if (Get-Running) {
    Write-Output "waiting for MediaSync ($ProcessId) to quit"
}
$deadline = (Get-Date).AddSeconds(60)
while ((Get-Running) -and (Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 1
}
if (Get-Running) {
    Write-Output "MediaSync is still running after 60 s: the update is not installed"
    Remove-Item -LiteralPath $Msi -ErrorAction SilentlyContinue
    exit 1
}

$arguments = @('/i', "`"$Msi`"", '/passive', '/norestart', "INSTALLDIR=`"$InstallDir`"")
$install = Start-Process -FilePath 'msiexec.exe' -ArgumentList $arguments -Wait -PassThru
Write-Output "msiexec finished with exit code $($install.ExitCode)"
Remove-Item -LiteralPath $Msi -ErrorAction SilentlyContinue
Start-Process -FilePath $Launcher
