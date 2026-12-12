# Uses the Windows app like a person would, with the pretend phone (tools/link-test). Run by .github/workflows/devices.yml.
param([string]$Exe, [switch]$Impress)
$ErrorActionPreference = 'Continue'
$here = $PSScriptRoot; $kit = Join-Path $here '..\..\tools\link-test'; $failed = @()
New-Item -ItemType Directory -Force shots | Out-Null
function Check($name, $ok, $note = '') {
  "$(if ($ok) {'PASS'} else {'FAIL'})  $name  $note"
  "- $(if ($ok) {[char]0x2705} else {[char]0x274C}) $name" | Out-File $env:GITHUB_STEP_SUMMARY -Append -Encoding utf8
  if (-not $ok) { $script:failed += $name }
}
function Snap($name) {
  $signal = [Threading.EventWaitHandle]::OpenExisting('PPTier.Windows.Snapshot'); $signal.Set() | Out-Null; Start-Sleep 3
  Copy-Item "$env:TEMP\PuppeTier\window-full.png" "shots\$name.png" -ErrorAction SilentlyContinue
  Copy-Item "$env:TEMP\PuppeTier\window.png" "shots\$name-in-view.png" -ErrorAction SilentlyContinue
}
$os = Get-CimInstance Win32_OperatingSystem
"### $($os.Caption) $($os.Version), $env:PROCESSOR_ARCHITECTURE" | Out-File $env:GITHUB_STEP_SUMMARY -Append -Encoding utf8
"$($os.Caption) $($os.Version) $env:PROCESSOR_ARCHITECTURE, language $((Get-Culture).Name), Bluetooth: $([bool](Get-PnpDevice -Class Bluetooth -PresentOnly -ErrorAction SilentlyContinue))"

# A folder with spaces and other letters, like many people's user folder.
$env:PUPPETIER_DATA = Join-Path $env:RUNNER_TEMP ("Test user " + [char]0x0986 + [char]0x00E9)
Start-Process $Exe; Start-Sleep 15
$window = & "$here\window.ps1"; $window
Snap 'window-first'
Check 'Opens and shows its window' ($window -match 'THIS LAPTOP IS')
Check 'Without Bluetooth it says so and points to the other way' ($window -match 'Use Wi-Fi, hotspot or USB cable below')
Check 'Without Bluetooth it shows every other way, without a click' (($window -match 'The same Wi-Fi') -and ($window -match "Your phone's hotspot") -and ($window -match 'A USB cable') -and ($window -match "This laptop's hotspot"))
Check 'Ready over the network' ($window -match 'Ready on ')
Check 'Says where to get the phone app' ($window -match 'github.com/Sayandeep1013/PuppeTier')
Check 'Settings are saved in a folder with other letters' (Test-Path (Join-Path $env:PUPPETIER_DATA 'settings.json'))

foreach ($b in 'Open Windows Wi-Fi settings', 'Open Windows mobile hotspot settings') {
  Get-Process SystemSettings -ErrorAction SilentlyContinue | Stop-Process -Force; Start-Sleep 2
  & "$here\window.ps1" -Click $b; Start-Sleep 8
  Check "The button '$b' works" ([bool](Get-Process SystemSettings -ErrorAction SilentlyContinue))
}
Get-Process SystemSettings -ErrorAction SilentlyContinue | Stop-Process -Force

$allow = Start-Job { param($d) for ($i = 0; $i -lt 150; $i++) { Start-Sleep 1; $r = & "$d\window.ps1" -Click Allow; if ($r -match 'pressed') { return $r } }; 'never asked' } -ArgumentList $here
$steps = if ($Impress) { 'wait:view,start,next,next,next,back,goto:1,thumbs,blank,blank,stop' } else { 'wait:view,timer,wait:2' }
if ($Impress) {
  python "$here\make_deck.py" deck.pptx --square
  $office = "$env:ProgramFiles\LibreOffice\program\soffice.exe"
  Start-Process $office '--norestore', '--nologo', '--impress', (Resolve-Path deck.pptx); Start-Sleep 45
}
$said = node "$kit\fake-phone.js" --state phone.json --do $steps 2>&1 | Out-String; $code = $LASTEXITCODE; $said
Receive-Job $allow -Wait
Check 'A phone connects and is allowed' ($said -match 'auth: ok')
Check $(if ($Impress) { 'Slides, notes, pictures and commands work in LibreOffice Impress' } else { 'Commands are answered' }) ($code -eq 0)
if ($Impress) { Check 'The hidden slide is skipped' ($said -match 'next: Slide 5') }
Snap 'window-connected'
$again = node "$kit\fake-phone.js" --state phone.json --do 'wait:view' 2>&1 | Out-String; $again
Check 'The second time it connects without a question' ($again -match 'auth: ok' -and $again -notmatch 'pending')
Check 'Still running' ([bool](Get-Process PuppeTier -ErrorAction SilentlyContinue))
$rule = Get-NetFirewallApplicationFilter -ErrorAction SilentlyContinue | Where-Object Program -like '*PuppeTier*'
Check 'Needed no firewall rule' (-not $rule)
Get-Content (Join-Path $env:PUPPETIER_DATA 'pptier.log') -Tail 40
Get-Process PuppeTier, soffice, soffice.bin -ErrorAction SilentlyContinue | Stop-Process -Force
if ($failed) { "FAILED: $($failed -join '; ')"; exit 1 }
exit 0
