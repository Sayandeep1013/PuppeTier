# Signs a file with the PuppeTier code-signing certificate (from the WINDOWS_PFX_B64 / WINDOWS_PFX_PASSWORD secrets).
# With -Required it fails when the secret is missing; otherwise it only warns, so test builds still work.
param([Parameter(Mandatory)][string]$File, [switch]$Required)
$ErrorActionPreference = 'Stop'

if (-not $env:PFX_B64) {
    if ($Required) { throw 'WINDOWS_PFX_B64 is not set: a release must be signed.' }
    Write-Host '::warning::WINDOWS_PFX_B64 is not set, so this build is unsigned. Its in-app updates are switched off.'
    exit 0
}

$pfx = Join-Path $env:RUNNER_TEMP 'codesign.pfx'
[IO.File]::WriteAllBytes($pfx, [Convert]::FromBase64String($env:PFX_B64))
try {
    $signtool = Get-ChildItem 'C:\Program Files (x86)\Windows Kits\10\bin\*\x64\signtool.exe' |
        Sort-Object { [version]($_.Directory.Parent.Name) } | Select-Object -Last 1
    if (-not $signtool) { throw 'signtool.exe not found' }

    # Timestamped, so the signature stays valid after the certificate expires. Retry: timestamp servers hiccup.
    $servers = 'http://timestamp.digicert.com', 'http://timestamp.sectigo.com', 'http://timestamp.globalsign.com/tsa/r6advanced1'
    $ok = $false
    foreach ($ts in $servers) {
        & $signtool.FullName sign /fd SHA256 /f $pfx /p $env:PFX_PASSWORD /tr $ts /td SHA256 /d PuppeTier $File
        if ($LASTEXITCODE -eq 0) { $ok = $true; break }
        Write-Host "Timestamp server $ts failed, trying the next one."
    }
    if (-not $ok) { throw 'Signing failed' }

    $sig = Get-AuthenticodeSignature $File
    Write-Host "Signed by $($sig.SignerCertificate.Subject), thumbprint $($sig.SignerCertificate.Thumbprint)"
}
finally {
    Remove-Item $pfx -Force -ErrorAction SilentlyContinue
}
