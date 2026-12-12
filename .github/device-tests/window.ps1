# Lists or presses things in PuppeTier's window through Windows accessibility, without touching mouse or keyboard.
param([string]$Click)
Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
$any = [Windows.Automation.Condition]::TrueCondition
$win = [Windows.Automation.AutomationElement]::RootElement.FindAll('Children', $any) | Where-Object { $_.Current.Name -eq 'PuppeTier' } | Select-Object -First 1
if (-not $win) { 'no PuppeTier window'; exit 1 }
$all = $win.FindAll('Descendants', $any)
if ($Click) {
  $e = $all | Where-Object { $_.Current.Name -eq $Click -and $_.Current.ControlType.ProgrammaticName -match 'Button' -and $_.Current.IsEnabled } | Select-Object -First 1
  if (-not $e) { "no button '$Click'"; exit 1 }
  $e.GetCurrentPattern([Windows.Automation.InvokePattern]::Pattern).Invoke(); "pressed $Click"; exit 0
}
$all | Where-Object { $_.Current.Name } | ForEach-Object { "$($_.Current.ControlType.ProgrammaticName -replace 'ControlType\.','') | $($_.Current.Name)" }
