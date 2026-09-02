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
# cmd/powershell/conhost/WindowsTerminal are ALSO always protected by name
# (not just via PID-chain self-protection) -- the .bat -> cmd.exe ->
# powershell.exe chain that runs this script owns exactly one visible
# console window somewhere in that chain, and if that window ever got asked
# to close, the script could kill its own host mid-run and never reach the
# "launch Resolve" step. Protecting these by name is the reliable fix (a
# PID-chain walk depends on a WMI snapshot lining up perfectly, which isn't
# guaranteed); the tradeoff is any OTHER terminal windows you have open for
# coding are also left alone -- close those by hand before clicking this.
#
# Every run appends to launcher.log next to this script, so a run that
# didn't seem to do anything can be diagnosed after the fact.
#
# Run with -DryRun to see exactly what it WOULD close without closing
# anything -- useful for checking the list before running it for real.

param(
    [switch]$DryRun
)

$ErrorActionPreference = "SilentlyContinue"

$resolveExe = "C:\Program Files\Blackmagic Design\DaVinci Resolve\Resolve.exe"
$logPath = Join-Path $PSScriptRoot "launcher.log"

function Log($message) {
    $line = "[{0}] {1}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $message
    Add-Content -Path $logPath -Value $line
    Write-Host $message
}

Log "===================="
Log "Launcher started (PID $PID, DryRun=$DryRun)"

$protectedNames = @(
    # Windows shell / core system -- closing these can crash the desktop or destabilize Windows
    "explorer", "dwm", "csrss", "wininit", "winlogon", "services", "lsass", "smss",
    "System", "Registry", "svchost", "fontdrvhost", "sihost", "ctfmon",
    "ShellExperienceHost", "StartMenuExperienceHost", "SearchApp", "SearchHost",
    "TextInputHost", "RuntimeBroker", "ApplicationFrameHost", "SystemSettings",
    "conhost", "WudfHost", "spoolsv",
    # This script's own execution chain -- protected by name, not just PID
    # walk, since the .bat -> cmd -> powershell -> conhost chain's actual
    # window-owning process isn't guaranteed and a PID-chain miss here would
    # let the script close its own host mid-run.
    "cmd", "powershell", "pwsh", "WindowsTerminal", "OpenConsole",
    # Security / antivirus
    "MsMpEng", "SecurityHealthService", "SecurityHealthSystray", "NisSrv",
    "avastui", "AvastSvc", "AVGUI", "avp", "mcshield", "NortonSecurity",
    # Google Drive sync -- must keep running so the pipeline keeps working
    "GoogleDriveFS", "GoogleDriveSync",
    # DaVinci Resolve itself and its helpers
    "Resolve", "ResolveConfig", "BlackmagicRawPlayer"
)

Write-Host "=== DaVinci Resolve Production Mode ===" -ForegroundColor Cyan
if ($DryRun) { Write-Host "(DRY RUN -- nothing will actually be closed)" -ForegroundColor Magenta }
Write-Host "Closing all other visible apps (browsers, chat, coding sessions, game launchers, media players, etc.)..."

try {
    $candidates = @(Get-Process | Where-Object {
        $_.MainWindowHandle -ne 0 -and
        ($protectedNames -notcontains $_.ProcessName)
    })
} catch {
    Log "ERROR enumerating processes: $_"
    $candidates = @()
}

Log "Candidates to close: $($candidates.Count)"

if ($candidates.Count -eq 0) {
    Log "  Nothing else has a visible window right now."
} else {
    foreach ($proc in $candidates) {
        Log "  Asking $($proc.ProcessName) (PID $($proc.Id)) - '$($proc.MainWindowTitle)' to close..."
        if (-not $DryRun) { $proc.CloseMainWindow() | Out-Null }
    }
    if (-not $DryRun) {
        Log "Waiting up to 6 seconds for graceful shutdown..."
        Start-Sleep -Seconds 6
        foreach ($proc in $candidates) {
            if (Get-Process -Id $proc.Id -ErrorAction SilentlyContinue) {
                Log "  $($proc.ProcessName) is still running (likely has unsaved work or didn't respond) -- leaving it alone."
            }
        }
    }
}

Log "Launching DaVinci Resolve from: $resolveExe"
if (-not $DryRun) {
    if (Test-Path $resolveExe) {
        try {
            Start-Process $resolveExe
            Log "Start-Process succeeded."
        } catch {
            Log "ERROR launching Resolve: $_"
        }
    } else {
        Log "ERROR: Resolve.exe not found at expected path: $resolveExe"
    }
}

Log "Launcher finished."
Start-Sleep -Seconds 3
