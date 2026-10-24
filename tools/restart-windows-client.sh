#!/usr/bin/env bash
# Push the working tree to the Windows PC and restart the dev client there:
# sync (tools/sync-to-windows.sh) -> stop the running runClient (Gradle wrapper +
# Minecraft JVM; the Gradle daemon stays warm) -> start the scheduled task
# "chemaddon-runclient" (runs Desktop\chemical-addon\run-client.cmd, logs to
# run-client.log) -> wait until the client is up or the build fails.
#
#   tools/restart-windows-client.sh [--no-wait]
#
# Needs `ssh pc` (PowerShell on the Windows side) and the ~/win CIFS mount.
set -euo pipefail

ROOT="$(git -C "$(dirname "$0")/.." rev-parse --show-toplevel)"
LOG="$HOME/win/wangyu/Desktop/chemical-addon/run-client.log"

winps() {
	local enc
	enc=$( (printf '%s\n' "\$ProgressPreference='SilentlyContinue'; [Console]::OutputEncoding=[Text.Encoding]::UTF8"; cat) \
		| iconv -t UTF-16LE | base64 -w0)
	timeout 120 ssh -o BatchMode=yes pc "powershell -NoProfile -EncodedCommand $enc" 2>&1 \
		| grep -v '^#< CLIXML' | sed 's/<Objs.*//'
}

"$ROOT/tools/sync-to-windows.sh" | tail -1

# The Windows PC runs no server, so matching the client's JVMs by command line is safe there.
winps <<'EOF'
schtasks /End /TN chemaddon-runclient | Out-Null
$old = Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" | Where-Object {
  $_.CommandLine -match 'GradleWrapperMain|BootstrapLauncher|forgeclientuserdev|chemical-addon\\build' -and
  $_.CommandLine -notmatch 'GradleDaemon|GradleWorkerMain' }
$old | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue; "stopped $($_.ProcessId)" }
Start-Sleep 2
Remove-Item "$env:USERPROFILE\Desktop\chemical-addon\run-client.log" -ErrorAction SilentlyContinue
schtasks /Run /TN chemaddon-runclient | Out-Null
"started chemaddon-runclient"
EOF

[[ "${1:-}" == "--no-wait" ]] && exit 0
for i in $(seq 1 60); do
	sleep 5
	if grep -q "BUILD FAILED" "$LOG" 2>/dev/null; then
		grep -A15 "What went wrong" "$LOG" | head -20
		echo "client build failed after $((i * 5))s" >&2
		exit 1
	fi
	if grep -q "Sound engine started" "$LOG" 2>/dev/null; then
		echo "client up after $((i * 5))s"
		exit 0
	fi
done
echo "client not up after 300s; see $LOG" >&2
exit 1
