# Drives Microsoft PowerPoint on Windows through its automation (COM) interface.
# server.js starts this once and sends one JSON command per line on stdin; one JSON reply per line comes back.
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$script:deckKey = ''
$script:thumbDir = Join-Path $env:TEMP 'pptier-thumbs'

function Get-PowerPoint {
  try { return [Runtime.InteropServices.Marshal]::GetActiveObject('PowerPoint.Application') } catch { return $null }
}

function Get-SlideTitle($slide) {
  try {
    foreach ($sh in $slide.Shapes) {
      if ($sh.Type -eq 14 -and $sh.HasTextFrame) {
        $t = $sh.PlaceholderFormat.Type
        if ($t -eq 1 -or $t -eq 3) { $txt = $sh.TextFrame.TextRange.Text.Trim(); if ($txt) { return ($txt -replace '\s+', ' ') } }
      }
    }
    foreach ($sh in $slide.Shapes) {
      if ($sh.HasTextFrame -and $sh.TextFrame.HasText) { $txt = $sh.TextFrame.TextRange.Text.Trim(); if ($txt) { return ($txt -replace '\s+', ' ') } }
    }
  } catch {}
  return "Slide $($slide.SlideIndex)"
}

function Get-SlideNotes($slide) {
  try {
    foreach ($sh in $slide.NotesPage.Shapes) {
      if ($sh.Type -eq 14 -and $sh.PlaceholderFormat.Type -eq 2 -and $sh.HasTextFrame) { return $sh.TextFrame.TextRange.Text.Trim() }
    }
  } catch {}
  return ''
}

function Get-State($pp, [bool]$withDeck) {
  if (-not $pp) { return @{ running = $false } }
  if ($pp.Presentations.Count -eq 0) { return @{ running = $true; hasPresentation = $false } }

  $inShow = $pp.SlideShowWindows.Count -gt 0
  if ($inShow) {
    $win = $pp.SlideShowWindows.Item(1)
    $pres = $win.Presentation
    $view = $win.View
    $index = $view.CurrentShowPosition
    $clickIndex = 0; $clickCount = 0
    try { $clickIndex = $view.GetClickIndex(); $clickCount = $view.GetClickCount() } catch {}
    $blank = ($view.State -eq 3 -or $view.State -eq 4)
    if ($view.State -eq 5) { $index = $pres.Slides.Count; $ended = $true } else { $ended = $false }
  } else {
    $pres = $pp.ActivePresentation
    $index = 1
    try { $index = $pp.ActiveWindow.View.Slide.SlideIndex } catch {}
    $clickIndex = 0; $clickCount = 0; $blank = $false; $ended = $false
  }

  $total = $pres.Slides.Count
  $index = [Math]::Max(1, [Math]::Min($index, [Math]::Max(1, $total)))
  $key = "$($pres.FullName)|$total"
  $s = @{
    running = $true; hasPresentation = $true; inShow = $inShow; ended = $ended
    name = $pres.Name; key = $key; total = $total; slide = $index
    clickIndex = $clickIndex; clickCount = $clickCount; blank = $blank
    notes = if ($total -gt 0) { Get-SlideNotes $pres.Slides.Item($index) } else { '' }
  }
  if ($withDeck -or $key -ne $script:deckKey) {
    $script:deckKey = $key
    $s.titles = @(for ($i = 1; $i -le $total; $i++) { Get-SlideTitle $pres.Slides.Item($i) })
  }
  return $s
}

function Get-Show($pp) {
  if (-not $pp) { throw 'Open PowerPoint and your presentation on the laptop first.' }
  if ($pp.Presentations.Count -eq 0) { throw 'Open your presentation in PowerPoint first.' }
  if ($pp.SlideShowWindows.Count -eq 0) { throw 'Start the slideshow first (tap Start on the phone).' }
  return $pp.SlideShowWindows.Item(1).View
}

function Export-Thumbs($pp) {
  $pres = if ($pp.SlideShowWindows.Count -gt 0) { $pp.SlideShowWindows.Item(1).Presentation } else { $pp.ActivePresentation }
  $hash = [BitConverter]::ToString([Security.Cryptography.MD5]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes("$($pres.FullName)|$($pres.Slides.Count)"))).Replace('-', '').Substring(0, 12)
  $dir = Join-Path $script:thumbDir $hash
  New-Item -ItemType Directory -Force -Path $dir | Out-Null
  $w = 640
  $h = [int]([Math]::Round($w * $pres.PageSetup.SlideHeight / $pres.PageSetup.SlideWidth))
  for ($i = 1; $i -le $pres.Slides.Count; $i++) {
    $f = Join-Path $dir "$i.png"
    if (-not (Test-Path $f)) { $pres.Slides.Item($i).Export($f, 'PNG', $w, $h) }
  }
  return @{ dir = $dir; count = $pres.Slides.Count }
}

while ($true) {
  $line = [Console]::In.ReadLine()
  if ($null -eq $line) { break }
  $reply = @{ ok = $true }
  try {
    $msg = $line | ConvertFrom-Json
    $pp = Get-PowerPoint
    switch ($msg.cmd) {
      'next'  { (Get-Show $pp).Next() }
      'back'  { (Get-Show $pp).Previous() }
      'goto'  { (Get-Show $pp).GotoSlide([int]$msg.slide) }
      'blank' { $v = Get-Show $pp; if ($v.State -eq 3) { $v.State = 1 } else { $v.State = 3 } }
      'start' {
        if (-not $pp -or $pp.Presentations.Count -eq 0) { throw 'Open your presentation in PowerPoint first.' }
        if ($pp.SlideShowWindows.Count -eq 0) { $null = $pp.ActivePresentation.SlideShowSettings.Run() }
      }
      'stop'   { if ($pp -and $pp.SlideShowWindows.Count -gt 0) { $pp.SlideShowWindows.Item(1).View.Exit() } }
      'thumbs' { if ($pp -and $pp.Presentations.Count -gt 0) { $reply.thumbs = Export-Thumbs $pp } }
      'state'  {}
    }
    $reply.state = Get-State (Get-PowerPoint) ([bool]$msg.withDeck)
  } catch {
    $reply.ok = $false
    $reply.error = $_.Exception.Message
    try { $reply.state = Get-State (Get-PowerPoint) $false } catch { $reply.state = @{ running = $false } }
  }
  [Console]::Out.WriteLine(($reply | ConvertTo-Json -Compress -Depth 5))
  [Console]::Out.Flush()
}
