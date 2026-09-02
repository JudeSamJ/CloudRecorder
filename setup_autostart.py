#!/usr/bin/env python3
"""Installs/removes companion_app.py as a Windows auto-start item, so it runs
continuously from login onward rather than needing to be launched by hand each
time — this is what makes reconstruct+proxy generation genuinely "automatic
the moment I stop recording" rather than something you have to remember to
start.

Uses the per-user Startup folder (%APPDATA%\\Microsoft\\Windows\\Start
Menu\\Programs\\Startup), not a registry Run key or a Task Scheduler task:
anything placed there runs automatically at login, needs no admin rights (it's
entirely inside the current user's profile), and is trivial to inspect/remove
by hand later (just delete the one file) if you ever want to stop this without
coming back through this script.

The Startup entry is a small VBScript, not a direct .bat/.lnk to pythonw.exe,
specifically so Windows never flashes a console window at login -- a `.bat`
double-clicked or auto-run directly still briefly shows a cmd window even when
it launches pythonw.exe; wrapping the launch in `WScript.Shell.Run(..., 0,
False)` (window style 0 = hidden) avoids that entirely.
"""

import argparse
import sys
from pathlib import Path

PROJECT_DIR = Path(__file__).resolve().parent
COMPANION_SCRIPT = PROJECT_DIR / "companion_app.py"
STARTUP_DIR = Path.home() / "AppData" / "Roaming" / "Microsoft" / "Windows" / "Start Menu" / "Programs" / "Startup"
LAUNCHER_NAME = "CloudRecorderCompanion.vbs"


def _pythonw_path() -> Path:
    """pythonw.exe lives next to the interpreter running this script and
    launches Python with no console window at all -- what a background tray
    app auto-started at login should use (a plain python.exe would leave a
    console window sitting in the taskbar forever)."""
    candidate = Path(sys.executable).with_name("pythonw.exe")
    if not candidate.is_file():
        raise SystemExit(
            f"Could not find pythonw.exe next to {sys.executable}. "
            "Is this a normal CPython install (not a venv missing it)?"
        )
    return candidate


def _launcher_path() -> Path:
    return STARTUP_DIR / LAUNCHER_NAME


def cmd_install(_args: argparse.Namespace) -> int:
    if not COMPANION_SCRIPT.is_file():
        raise SystemExit(f"companion_app.py not found at {COMPANION_SCRIPT}")

    pythonw = _pythonw_path()
    STARTUP_DIR.mkdir(parents=True, exist_ok=True)

    vbs_content = (
        'Set objShell = CreateObject("WScript.Shell")\n'
        f'objShell.Run """{pythonw}"" ""{COMPANION_SCRIPT}""", 0, False\n'
    )
    _launcher_path().write_text(vbs_content, encoding="utf-8")

    print(f"Installed auto-start launcher at:\n  {_launcher_path()}")
    print(f"\nIt will run pythonw.exe on:\n  {COMPANION_SCRIPT}")
    print(f"\nOn every login from now on, the companion app starts automatically")
    print(f"(no console window). Activity is logged to:\n  {PROJECT_DIR / 'companion_app.log'}")
    print("\nTo start it right now without logging out/in, run:")
    print(f'  "{pythonw}" "{COMPANION_SCRIPT}"')
    print("\nTo remove auto-start later: python setup_autostart.py uninstall")
    return 0


def cmd_uninstall(_args: argparse.Namespace) -> int:
    launcher = _launcher_path()
    if launcher.is_file():
        launcher.unlink()
        print(f"Removed {launcher}")
    else:
        print("Not currently installed -- nothing to remove.")
    print("Note: this does not stop an already-running companion app; close it from its tray icon if needed.")
    return 0


def cmd_status(_args: argparse.Namespace) -> int:
    launcher = _launcher_path()
    if launcher.is_file():
        print(f"Auto-start is INSTALLED: {launcher}")
        print(f"Contents:\n{launcher.read_text(encoding='utf-8')}")
    else:
        print("Auto-start is NOT installed.")
    return 0


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Manage whether companion_app.py auto-starts with Windows.",
    )
    subparsers = parser.add_subparsers(dest="command", required=True)
    subparsers.add_parser("install", help="Make companion_app.py start automatically at login").set_defaults(func=cmd_install)
    subparsers.add_parser("uninstall", help="Stop companion_app.py from auto-starting").set_defaults(func=cmd_uninstall)
    subparsers.add_parser("status", help="Check whether auto-start is currently installed").set_defaults(func=cmd_status)
    return parser


def main() -> int:
    args = build_parser().parse_args()
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
