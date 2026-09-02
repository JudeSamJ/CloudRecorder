# Closes essentially every other visible app -- browsers, chat apps, coding
# editors/terminals (including whatever Claude Code / VS Code session may be
# running), game launchers, media players, anything else with a window --
# before launching DaVinci Resolve, so it gets maximum RAM/CPU headroom for
# production editing. Deliberately still safe about it: only ever touches
# processes that have a visible top-level window (a good proxy for "an app I
# opened"), via CloseMainWindow() (the same as clicking an app's own X
# button, so unsaved work can still prompt to save), waits a few seconds,
# then leaves anything that didn't close alone rather than force-killing it.
#
# A short, explicit PROTECTED list is never touched no matter what: the
# Windows shell/core system, antivirus/security software, Google Drive sync
# (must keep running for the pipeline), and Resolve itself. Windowless
# background/helper processes (drivers, services, tiny system helpers) are
# also never touched, even the small ones -- they're not "apps you're using,"
# killing them blind risks destabilizing Windows, and freeing a few MB from
# an idle helper process makes no real difference to Resolve's performance.
# The terminal process actually running this script (and its parents) is
# also always protected, so the script can't kill itself mid-run and fail to
# reach the "launch Resolve" step.
#
# Run with -DryRun to see exactly what it WOULD close without closing
# anything -- useful for checking the list before running it for real.

param(
    [switch]$DryRun
)

$ErrorActionPreference = "SilentlyContinue"

$resolveExe = "C:\Program Files\Blackmagic Design\DaVinci Resolve\Resolve.exe"

$protectedNames = @(
    # Windows shell / core system -- closing these can crash the desktop or destabilize Windows
    "explorer", "dwm", "csrss", "wininit", "winlogon", "services", "lsass", "smss",
    "System", "Registry", "svchost", "fontdrvhost", "sihost", "ctfmon",
    "ShellExperienceHost", "StartMenuExperienceHost", "SearchApp", "SearchHost",
    "TextInputHost", "RuntimeBroker", "ApplicationFrameHost", "SystemSettings",
    "conhost", "WudfHost", "spoolsv",
    # Security / antivirus
    "MsMpEng", "SecurityHealthService", "SecurityHealthSystray", "NisSrv",
    "avastui", "AvastSvc", "AVGUI", "avp", "mcshield", "NortonSecurity",
    # Google Drive sync -- must keep running so the pipeline keeps working
    "GoogleDriveFS", "GoogleDriveSync",
    # DaVinci Resolve itself and its helpers
    "Resolve", "ResolveConfig", "BlackmagicRawPlayer"
)

# Protect the PID chain running this very script, so it can't accidentally
# close its own terminal/host before it finishes and launches Resolve. One
# bulk WMI query up front (not one query per level) so this stays fast.
$parentById = @{}
Get-CimInstance Win32_Process | ForEach-Object { $parentById[[int]$_.ProcessId] = [int]$_.ParentProcessId }

$selfProtectedIds = New-Object System.Collections.Generic.HashSet[int]
$walkId = $PID
while ($walkId -and $walkId -ne 0 -and $selfProtectedIds.Add($walkId)) {
    if (-not $parentById.ContainsKey($walkId)) { break }
    $walkId = $parentById[$walkId]
}

Write-Host "=== DaVinci Resolve Production Mode ===" -ForegroundColor Cyan
if ($DryRun) { Write-Host "(DRY RUN -- nothing will actually be closed)" -ForegroundColor Magenta }
Write-Host "Closing all other visible apps (browsers, chat, coding sessions, game launchers, media players, etc.)..."

$candidates = @(Get-Process | Where-Object {
    $_.MainWindowHandle -ne 0 -and
    ($protectedNames -notcontains $_.ProcessName) -and
    (-not $selfProtectedIds.Contains($_.Id))
})

if ($candidates.Count -eq 0) {
    Write-Host "  Nothing else has a visible window right now."
} else {
    foreach ($proc in $candidates) {
        Write-Host "  Asking $($proc.ProcessName) (PID $($proc.Id)) - '$($proc.MainWindowTitle)' to close..."
        if (-not $DryRun) { $proc.CloseMainWindow() | Out-Null }
    }
    if (-not $DryRun) {
        Write-Host "Waiting up to 6 seconds for graceful shutdown..."
        Start-Sleep -Seconds 6
        foreach ($proc in $candidates) {
            if (Get-Process -Id $proc.Id -ErrorAction SilentlyContinue) {
                Write-Host "  $($proc.ProcessName) is still running (likely has unsaved work or didn't respond) -- leaving it alone." -ForegroundColor Yellow
            }
        }
    }
}

Write-Host "Launching DaVinci Resolve..." -ForegroundColor Cyan
if (-not $DryRun) {
    if (Test-Path $resolveExe) {
        Start-Process $resolveExe
    } else {
        Write-Host "Resolve.exe not found at expected path: $resolveExe" -ForegroundColor Red
    }
}

Start-Sleep -Seconds 3
