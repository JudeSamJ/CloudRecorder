# Closes known resource-heavy background apps (browsers, chat apps, game
# launchers, media players) before launching DaVinci Resolve, so Resolve gets
# more RAM/CPU headroom on this laptop. Deliberately conservative: only ever
# closes processes on the named target list below via CloseMainWindow() (the
# same as clicking an app's own X button, so it can prompt to save unsaved
# work), waits a few seconds, and leaves anything that doesn't close on its
# own alone rather than force-killing it. Never touches anything outside the
# target list -- Explorer, antivirus, Google Drive sync, this terminal/editor,
# and Resolve itself are all left running untouched no matter what.

$ErrorActionPreference = "SilentlyContinue"

$resolveExe = "C:\Program Files\Blackmagic Design\DaVinci Resolve\Resolve.exe"

# Only these specific process names are ever touched. Add more here if you
# want the button to close other apps too -- nothing outside this list is
# ever affected.
$targetNames = @(
    # Web browsers
    "chrome", "msedge", "firefox", "brave", "opera", "opera_gx",
    # Chat / communication apps
    "Discord", "Slack", "Teams", "ms-teams", "WhatsApp",
    # Game launchers
    "Steam", "steamwebhelper", "EpicGamesLauncher", "RiotClientServices",
    "Battle.net", "GalaxyClient", "EADesktop", "Origin",
    # Media apps
    "Spotify", "vlc", "iTunes", "foobar2000"
)

Write-Host "=== DaVinci Resolve Performance Mode ===" -ForegroundColor Cyan
Write-Host "Closing background apps (browsers, chat, game launchers, media players)..."

$askedToClose = @{}
foreach ($name in $targetNames) {
    $procs = Get-Process -Name $name
    foreach ($proc in $procs) {
        if ($proc.MainWindowHandle -ne 0) {
            Write-Host "  Asking $($proc.ProcessName) (PID $($proc.Id)) to close..."
            $proc.CloseMainWindow() | Out-Null
            $askedToClose[$proc.ProcessName] = $true
        }
    }
}

if ($askedToClose.Count -eq 0) {
    Write-Host "  Nothing from the target list has a visible window right now."
} else {
    Write-Host "Waiting up to 6 seconds for graceful shutdown..."
    Start-Sleep -Seconds 6
}

foreach ($name in $targetNames) {
    $stillRunning = Get-Process -Name $name
    if ($stillRunning) {
        if ($askedToClose.ContainsKey($name)) {
            Write-Host "  $name is still running (likely has unsaved work or didn't respond) -- leaving it alone." -ForegroundColor Yellow
        } else {
            Write-Host "  $name is running in the background with no window (e.g. a helper/tray process) -- left untouched, as intended." -ForegroundColor DarkGray
        }
    }
}

Write-Host "Launching DaVinci Resolve..." -ForegroundColor Cyan
if (Test-Path $resolveExe) {
    Start-Process $resolveExe
} else {
    Write-Host "Resolve.exe not found at expected path: $resolveExe" -ForegroundColor Red
}

Start-Sleep -Seconds 3
