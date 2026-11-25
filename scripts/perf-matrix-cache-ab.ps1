#requires -Version 5.1
<#
  Runs ONE controlled cache round of MnnPerfMatrixInstrumentedTest.

  The harness never mutates the cache. This driver owns the condition:
    -Condition present : force-stop, then measure with the existing mnn_cachefile.bin
    -Condition absent  : force-stop, remove ONLY mnn_cachefile.bin, verify absence, measure

  It never touches *.opencl.weight (the 2 GB GPU weight upload).
  A round only counts if it produced exactly one new artifact: a crashed run can leave a stale
  JSON behind, so pre-existing artifacts are never accepted.

  Example:
    powershell -NoProfile -File scripts\perf-matrix-cache-ab.ps1 -Condition present
    powershell -NoProfile -File scripts\perf-matrix-cache-ab.ps1 -Condition absent
#>
param(
  [Parameter(Mandatory = $true)][ValidateSet('present', 'absent')][string]$Condition,
  [int]$Repeats = 1,
  [string]$Backends = 'gpu',
  [string]$Serial = 'PZLNMRJNQSBER88T'
)

$ErrorActionPreference = 'Continue'
$package = 'com.nous.hub'
$runner = 'com.nous.hub.test/androidx.test.runner.AndroidJUnitRunner'
$testClass = 'com.nous.hub.MnnPerfMatrixInstrumentedTest'
$cacheFile = 'mnn_cachefile.bin'
$projectRoot = Split-Path -Parent $PSScriptRoot
$outRoot = Join-Path $projectRoot 'scratch\perf-matrix'
New-Item -ItemType Directory -Path $outRoot -Force | Out-Null

function Invoke-Adb {
  param([string[]]$AdbArgs)
  $result = & adb -s $Serial @AdbArgs 2>&1
  if ($LASTEXITCODE -ne 0) { throw "adb $($AdbArgs -join ' ') failed: $result" }
  return $result
}

function Get-DeviceTempC {
  $battery = & adb -s $Serial shell dumpsys battery 2>&1
  $match = [regex]::Match(($battery -join "`n"), 'temperature:\s*(\d+)')
  if (-not $match.Success) { return $null }
  return [double]$match.Groups[1].Value / 10.0
}

function Get-RemoteCachePaths {
  $list = & adb -s $Serial shell "run-as $package find cache -name $cacheFile" 2>&1
  return @($list | ForEach-Object { "$_".Trim() } | Where-Object { $_ -like "*$cacheFile" })
}

# cmd redirection keeps the byte stream intact; PowerShell `>` would re-encode it.
function Save-RemoteFile {
  param([string]$RemotePath, [string]$LocalPath)
  if (Test-Path $LocalPath) { Remove-Item -LiteralPath $LocalPath -Force }
  & cmd /c "adb -s $Serial exec-out run-as $package cat $RemotePath > `"$LocalPath`""
  if (-not (Test-Path $LocalPath)) { throw "could not read $RemotePath" }
}

function Get-RemoteFileInfo {
  param([string[]]$RemotePaths, [string]$Label, [string]$Stamp)
  if ($RemotePaths.Count -eq 0) { return [pscustomobject]@{ Present = $false; Size = 0; Sha256 = $null } }
  $local = Join-Path $outRoot "$Stamp-$Label-cache.bin"
  Save-RemoteFile -RemotePath $RemotePaths[0] -LocalPath $local
  return [pscustomobject]@{
    Present = $true
    Size    = (Get-Item -LiteralPath $local).Length
    Sha256  = (Get-FileHash -LiteralPath $local -Algorithm SHA256).Hash.ToLowerInvariant()
  }
}

Write-Output "=== round start condition=$Condition repeats=$Repeats backends=$Backends $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"

$devices = & adb devices
if (-not ($devices | Select-String -Pattern "$Serial\s+device")) { throw "device $Serial is not connected" }

$tempCBefore = Get-DeviceTempC
$cachePathsBefore = Get-RemoteCachePaths
Write-Output "batteryBeforeC=$tempCBefore"
Write-Output "cachePathsBefore=[$($cachePathsBefore -join ', ')]"

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$before = Get-RemoteFileInfo -RemotePaths $cachePathsBefore -Label 'before' -Stamp $stamp
if ($before.Present) {
  Write-Output "cacheBefore size=$($before.Size) sha256=$($before.Sha256)"
} else {
  Write-Output "cacheBefore absent"
}

Invoke-Adb @('shell', 'am', 'force-stop', $package) | Out-Null
Start-Sleep -Seconds 2

if ($Condition -eq 'absent') {
  foreach ($path in $cachePathsBefore) {
    Invoke-Adb @('shell', "run-as $package rm -f $path") | Out-Null
  }
  $remaining = Get-RemoteCachePaths
  if ($remaining.Count -gt 0) { throw "cache still present after removal: $($remaining -join ', ')" }
  Write-Output "cacheStateVerified=absent"
} else {
  if (-not $before.Present) {
    throw "condition=present but no $cacheFile exists. Run the absent round first so one is created."
  }
  Write-Output "cacheStateVerified=present"
}

$artifactsBefore = @(& adb -s $Serial shell "run-as $package ls cache/perf-matrix" 2>&1 |
  ForEach-Object { "$_".Trim() } | Where-Object { $_ -like '*.json' })

$started = Get-Date
$instrumentOutput = & adb -s $Serial shell am instrument -w -r `
  -e class $testClass `
  -e cacheCondition $Condition `
  -e repeats $Repeats `
  -e backends $Backends `
  $runner 2>&1
$instrumentExit = $LASTEXITCODE
$wallSeconds = [math]::Round(((Get-Date) - $started).TotalSeconds, 1)
$instrumentOutput | Set-Content -LiteralPath (Join-Path $outRoot "$stamp-instrument-$Condition.txt") -Encoding UTF8
Write-Output "instrumentExit=$instrumentExit wallSeconds=$wallSeconds"
$instrumentOutput | Select-String -Pattern 'OK \(|\bFAILURES\b|INSTRUMENTATION_' | ForEach-Object { "  " + $_.Line }

$tempCAfter = Get-DeviceTempC
$cachePathsAfter = Get-RemoteCachePaths
$after = Get-RemoteFileInfo -RemotePaths $cachePathsAfter -Label 'after' -Stamp $stamp
Write-Output "batteryAfterC=$tempCAfter"
if ($after.Present) {
  Write-Output "cacheAfter size=$($after.Size) sha256=$($after.Sha256)"
} else {
  Write-Output "cacheAfter absent"
}

$artifactsAfter = @(& adb -s $Serial shell "run-as $package ls cache/perf-matrix" 2>&1 |
  ForEach-Object { "$_".Trim() } | Where-Object { $_ -like '*.json' })
$newArtifacts = @($artifactsAfter | Where-Object { $artifactsBefore -notcontains $_ })
if ($newArtifacts.Count -ne 1) {
  throw "expected exactly one new artifact, found $($newArtifacts.Count): $($newArtifacts -join ', '). Round is not trustworthy (possible crash with a stale artifact)."
}
$artifactName = $newArtifacts[0]
$localArtifact = Join-Path $outRoot "$Condition-$stamp.json"
Save-RemoteFile -RemotePath "cache/perf-matrix/$artifactName" -LocalPath $localArtifact
$artifact = Get-Content -LiteralPath $localArtifact -Raw | ConvertFrom-Json

Write-Output "artifact=$localArtifact bytes=$((Get-Item -LiteralPath $localArtifact).Length)"
Write-Output "artifact.condition=$($artifact.condition) declaredCacheCondition=$($artifact.declaredCacheCondition)"
Write-Output "artifact.cacheConditionVerifiedAtStart=$($artifact.cacheConditionVerifiedAtStart) cacheCreatedDuringRun=$($artifact.cacheCreatedDuringRun)"
Write-Output "artifact.latencyValidity=$($artifact.latencyValidity)"
Write-Output "artifact.battery discardRecommended=$($artifact.battery.discardRecommended) reasons=$($artifact.battery.reasons -join '|')"
Write-Output "artifact.cacheAtStart sha256=$($artifact.cacheAtStart.sha256 -join ',') size=$($artifact.cacheAtStart.sizeBytes -join ',')"
Write-Output "artifact.cacheAtEnd   sha256=$($artifact.cacheAtEnd.sha256 -join ',') size=$($artifact.cacheAtEnd.sizeBytes -join ',')"

foreach ($row in $artifact.samples) {
  $rate = if ($null -eq $row.tokensPerSecond) { 'n/a' } else { [math]::Round([double]$row.tokensPerSecond, 2) }
  Write-Output ("sample {0,-16} {1,-4} promptTokens={2,-5} prefill={3,-6} decode={4,-5} ttft={5,-6} tok/s={6,-7} observed={7,-6} fallback={8}" -f `
      $row.size, $row.mode, $row.promptTokens, $row.prefillMs, $row.decodeMs, $row.ttftMs, `
      $rate, $row.observedBackend, $row.profileFallbackEntries)
}

Write-Output "reproduction withinBounds=$($artifact.reproduction.withinBounds) summary=$($artifact.reproduction.summary)"
Write-Output "=== round end"
