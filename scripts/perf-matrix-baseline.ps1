#requires -Version 5.1
<#
  B2 baseline driver: runs MnnPerfMatrixInstrumentedTest N times on the NON-PROFILED
  (MNN_GPU_TIME_PROFILE=OFF) runtime, GPU only, warm-up OFF, cache absent.

  The driver owns everything the harness refuses to mutate:
    - force-stop before every attempt
    - verify (and only if needed, remove) mnn_cachefile.bin; never touches *.opencl.weight
    - temperature gate: start a run only at <= StartTempLimitC; a round whose own
      battery verdict trips, or that heats by more than DeltaTempLimitC, is discarded
      and reported, then repeated
    - exactly one new artifact per accepted run (a stale JSON means a crashed run)
    - per-run latencyValidity must be "clean" and every GPU row must have zero
      inverse-backend (CPU fallback) entries; otherwise the run aborts

  Usage:
    powershell -NoProfile -ExecutionPolicy Bypass -File scripts\perf-matrix-baseline.ps1
#>
param(
  [string]$Serial = 'PZLNMRJNQSBER88T',
  [int]$Runs = 5,
  [int]$Repeats = 5,
  [string]$Backends = 'gpu',
  [double]$StartTempLimitC = 35.0,
  [double]$DeltaTempLimitC = 4.0,
  [int]$CoolWaitMinutes = 25,
  [string]$ReferenceArtifact = 'scratch\perf-matrix\absent-20261125-144811.json'
)

$ErrorActionPreference = 'Stop'
$package = 'com.nous.hub'
$runner = 'com.nous.hub.test/androidx.test.runner.AndroidJUnitRunner'
$testClass = 'com.nous.hub.MnnPerfMatrixInstrumentedTest'
$cacheFile = 'mnn_cachefile.bin'
$projectRoot = Split-Path -Parent $PSScriptRoot
$outRoot = Join-Path $projectRoot 'scratch\perf-matrix-baseline'
New-Item -ItemType Directory -Path $outRoot -Force | Out-Null
$stampStart = Get-Date -Format 'yyyyMMdd-HHmmss'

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
  if (Test-Path -LiteralPath $LocalPath) { Remove-Item -LiteralPath $LocalPath -Force }
  & cmd /c "adb -s $Serial exec-out run-as $package cat $RemotePath > `"$LocalPath`""
  if (-not (Test-Path -LiteralPath $LocalPath)) { throw "could not read $RemotePath" }
}

function Get-Median {
  param([double[]]$Values)
  if ($null -eq $Values -or $Values.Count -eq 0) { return $null }
  $sorted = @($Values | Sort-Object)
  if ($sorted.Count % 2 -eq 1) { return [double]$sorted[[int](($sorted.Count - 1) / 2)] }
  return ([double]$sorted[$sorted.Count / 2 - 1] + [double]$sorted[$sorted.Count / 2]) / 2.0
}

function Format-Num {
  param($Value)
  if ($null -eq $Value) { return 'n/a' }
  return [string][math]::Round([double]$Value, 1)
}

function Wait-ForCoolStart {
  param([double]$LimitC)
  $deadline = (Get-Date).AddMinutes($CoolWaitMinutes)
  while ($true) {
    $t = Get-DeviceTempC
    if ($null -ne $t -and $t -le $LimitC) { return $t }
    if ((Get-Date) -ge $deadline) {
      throw "device did not cool to <= $LimitC C within $CoolWaitMinutes min (last=$t C)"
    }
    Write-Output ("  cooling: temp={0} C > {1} C, waiting 30 s" -f $t, $LimitC)
    Start-Sleep -Seconds 30
  }
}

if (-not (& adb devices | Select-String -Pattern "$Serial\s+device")) {
  throw "device $Serial is not connected"
}

Write-Output "=== baseline start $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') runs=$Runs repeats=$Repeats backends=$Backends"
Write-Output "cacheCondition=absent warmUp=OFF tempGate: start<=$StartTempLimitC C delta<=$DeltaTempLimitC C"

$accepted = New-Object System.Collections.ArrayList
$discards = New-Object System.Collections.ArrayList
$attempt = 0
$maxAttempts = $Runs * 3

while ($accepted.Count -lt $Runs) {
  if ($attempt -ge $maxAttempts) {
    throw "stopped after $attempt attempts with $($accepted.Count)/$Runs accepted runs."
  }
  $attempt++
  Write-Output "--- attempt $attempt (accepted $($accepted.Count)/$Runs) $(Get-Date -Format 'HH:mm:ss')"

  Invoke-Adb @('shell', 'am', 'force-stop', $package) | Out-Null
  Start-Sleep -Seconds 2

  # Cache condition: absent. MNN persists its OpenCL tuning cache from
  # Executor::RuntimeManager::~RuntimeManager() -> updateCache(), i.e. AFTER this harness's
  # final snapshot, when the instrumentation process exits. So a fresh file here is the
  # expected residue of the previous run's teardown, not a run that wrote it mid-flight.
  # Record it (size + SHA-256), then remove only mnn_cachefile.bin.
  $cachePaths = Get-RemoteCachePaths
  if ($cachePaths.Count -gt 0) {
    $preLabel = "attempt$attempt-prerun-cache"
    $preLocal = Join-Path $outRoot "$stampStart-$preLabel.bin"
    Save-RemoteFile -RemotePath $cachePaths[0] -LocalPath $preLocal
    $preBytes = (Get-Item -LiteralPath $preLocal).Length
    $preSha = (Get-FileHash -LiteralPath $preLocal -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-Output "  cacheResidueFromPreviousProcess size=$preBytes sha256=$preSha (removing only $cacheFile)"
    foreach ($path in $cachePaths) {
      Invoke-Adb @('shell', "run-as $package rm -f $path") | Out-Null
    }
    $remaining = Get-RemoteCachePaths
    if ($remaining.Count -gt 0) { throw "cache still present after removal: $($remaining -join ', ')" }
  } else {
    Write-Output "  cacheResidueFromPreviousProcess=absent"
  }
  Write-Output "  cacheStateVerified=absent"

  $startTemp = Wait-ForCoolStart -LimitC $StartTempLimitC
  Write-Output "  startTempC=$startTemp"

  $artifactsBefore = @(& adb -s $Serial shell "run-as $package ls cache/perf-matrix" 2>&1 |
    ForEach-Object { "$_".Trim() } | Where-Object { $_ -like '*.json' })

  $started = Get-Date
  $instrumentOutput = & adb -s $Serial shell am instrument -w -r `
    -e class $testClass `
    -e cacheCondition absent `
    -e repeats $Repeats `
    -e backends $Backends `
    -e startTempLimitC $StartTempLimitC `
    -e deltaTempLimitC $DeltaTempLimitC `
    $runner 2>&1
  $instrumentExit = $LASTEXITCODE
  $wallSeconds = [math]::Round(((Get-Date) - $started).TotalSeconds, 1)
  $logName = "$stampStart-attempt$attempt-instrument.txt"
  $instrumentOutput | Set-Content -LiteralPath (Join-Path $outRoot $logName) -Encoding UTF8
  $sawOk = [bool]($instrumentOutput | Select-String -Pattern '^OK \(')
  $sawFailures = [bool]($instrumentOutput | Select-String -Pattern '\bFAILURES\b|INSTRUMENTATION_FAILED')
  Write-Output "  instrumentExit=$instrumentExit ok=$sawOk failures=$sawFailures wallSeconds=$wallSeconds"

  $endTemp = Get-DeviceTempC
  Write-Output "  endTempC=$endTemp"

  # The tuning cache is persisted by RuntimeManager's destructor, i.e. as this instrumentation
  # process exits, after the artifact's in-run snapshot. Capture it so every run has evidence
  # of the teardown write and of what the next attempt must delete.
  $postCachePaths = Get-RemoteCachePaths
  $postCacheBytes = $null
  $postCacheSha = $null
  if ($postCachePaths.Count -gt 0) {
    $postLocal = Join-Path $outRoot "$stampStart-attempt$attempt-postrun-cache.bin"
    Save-RemoteFile -RemotePath $postCachePaths[0] -LocalPath $postLocal
    $postCacheBytes = (Get-Item -LiteralPath $postLocal).Length
    $postCacheSha = (Get-FileHash -LiteralPath $postLocal -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-Output "  postRunCacheWrittenByTeardown size=$postCacheBytes sha256=$postCacheSha"
  } else {
    Write-Output "  postRunCacheWrittenByTeardown=absent"
  }

  if ($instrumentExit -ne 0 -or -not $sawOk -or $sawFailures) {
    $tail = ($instrumentOutput | Select-Object -Last 25) -join "`n"
    throw "instrumentation failed on attempt ${attempt}:`n$tail"
  }

  $artifactsAfter = @(& adb -s $Serial shell "run-as $package ls cache/perf-matrix" 2>&1 |
    ForEach-Object { "$_".Trim() } | Where-Object { $_ -like '*.json' })
  $newArtifacts = @($artifactsAfter | Where-Object { $artifactsBefore -notcontains $_ })
  if ($newArtifacts.Count -ne 1) {
    throw "expected exactly one new artifact, found $($newArtifacts.Count): $($newArtifacts -join ', ')"
  }
  $artifactName = $newArtifacts[0]
  $localArtifact = Join-Path $outRoot ("run-attempt{0}-{1}.json" -f $attempt, $stampStart)
  Save-RemoteFile -RemotePath "cache/perf-matrix/$artifactName" -LocalPath $localArtifact
  $artifact = Get-Content -LiteralPath $localArtifact -Raw | ConvertFrom-Json

  Write-Output "  artifact=$localArtifact latencyValidity=$($artifact.latencyValidity) runtimeGpuProfile=$($artifact.runtimeGpuProfile)"
  Write-Output "  cacheVerifiedAtStart=$($artifact.cacheConditionVerifiedAtStart) cacheCreatedDuringRun=$($artifact.cacheCreatedDuringRun)"
  Write-Output "  battery startC=$($artifact.battery.startC) endC=$($artifact.battery.endC) deltaC=$($artifact.battery.deltaC) discard=$($artifact.battery.discardRecommended)"

  # Stop conditions (protocol): an artifact that is not clean is never scaled up.
  if ($artifact.latencyValidity -ne 'clean') {
    throw "attempt $attempt produced latencyValidity=$($artifact.latencyValidity); refusing to aggregate."
  }
  if (-not $artifact.cacheConditionVerifiedAtStart) {
    throw "attempt $attempt did not verify cacheCondition=absent at start."
  }
  $fallbacks = @($artifact.samples | Where-Object { $_.backend -eq 'gpu' -and [int]$_.profileFallbackEntries -ne 0 })
  if ($fallbacks.Count -gt 0) {
    throw "attempt $attempt reports $($fallbacks.Count) GPU rows with inverse-backend CPU entries."
  }
  if ($artifact.samples.Count -ne ($Repeats * 8)) {
    throw "attempt $attempt produced $($artifact.samples.Count) samples, expected $($Repeats * 8)."
  }

  $artifactDelta = $null
  if ($null -ne $artifact.battery.deltaC) { $artifactDelta = [double]$artifact.battery.deltaC }
  $driverDelta = $null
  if ($null -ne $startTemp -and $null -ne $endTemp) { $driverDelta = $endTemp - $startTemp }
  $discardRound = $false
  $discardReasons = @()
  if ($artifact.battery.discardRecommended) {
    $discardRound = $true
    $discardReasons += "harness battery verdict: $($artifact.battery.reasons -join ';')"
  }
  if ($null -ne $driverDelta -and $driverDelta -gt $DeltaTempLimitC) {
    $discardRound = $true
    $discardReasons += "driver delta $([math]::Round($driverDelta,1)) C > $DeltaTempLimitC C"
  }

  if ($discardRound) {
    $discards.Add([pscustomobject]@{
      attempt = $attempt; artifact = $localArtifact; startC = $startTemp; endC = $endTemp
      deltaC = $driverDelta; reasons = ($discardReasons -join '; ')
    }) | Out-Null
    Write-Output "  DISCARD: $($discardReasons -join '; ')"
    continue
  }

  $accepted.Add([pscustomobject]@{
    run = $accepted.Count + 1
    attempt = $attempt
    artifact = $localArtifact
    startC = $startTemp
    endC = $endTemp
    deltaC = $driverDelta
    runWallMs = $artifact.runWallMs
    postRunCacheBytes = $postCacheBytes
    postRunCacheSha = $postCacheSha
    data = $artifact
  }) | Out-Null
  Write-Output "  ACCEPTED run $($accepted.Count)/$Runs (prefill totals: $((($artifact.samples | Where-Object { $_.mode -eq 'cold' } | ForEach-Object { "$($_.size)=$($_.prefillMs)" }) -join ', ')))"
}

Write-Output "=== all $Runs runs accepted; aggregating"

$sizes = @('short_30t', 'medium_300t', 'long_2500t', 'calib_mail32_exact')
$modes = @('cold', 'warm')
$summaryRows = New-Object System.Collections.ArrayList

foreach ($size in $sizes) {
  foreach ($mode in $modes) {
    $perRunPrefill = @()
    $perRunDecode = @()
    $perRunTps = @()
    $poolPrefill = @()
    $poolDecode = @()
    foreach ($run in $accepted) {
      $group = @($run.data.samples | Where-Object { $_.size -eq $size -and $_.mode -eq $mode })
      $perRunPrefill += Get-Median -Values @($group | ForEach-Object { [double]$_.prefillMs })
      $perRunDecode += Get-Median -Values @($group | ForEach-Object { [double]$_.decodeMs })
      $tpsValues = @($group | Where-Object { $null -ne $_.tokensPerSecond } | ForEach-Object { [double]$_.tokensPerSecond })
      if ($tpsValues.Count -gt 0) { $perRunTps += Get-Median -Values $tpsValues }
      $poolPrefill += @($group | ForEach-Object { [double]$_.prefillMs })
      $poolDecode += @($group | ForEach-Object { [double]$_.decodeMs })
    }
    $row = [pscustomobject]@{
      size = $size
      mode = $mode
      samplesPerRun = @($accepted[0].data.samples | Where-Object { $_.size -eq $size -and $_.mode -eq $mode }).Count
      runs = $perRunPrefill.Count
      prefillMedianOfRunMedians = Get-Median -Values $perRunPrefill
      prefillRunMin = ($perRunPrefill | Measure-Object -Minimum).Minimum
      prefillRunMax = ($perRunPrefill | Measure-Object -Maximum).Maximum
      prefillPooledMedian = Get-Median -Values $poolPrefill
      decodeMedianOfRunMedians = Get-Median -Values $perRunDecode
      decodeRunMin = ($perRunDecode | Measure-Object -Minimum).Minimum
      decodeRunMax = ($perRunDecode | Measure-Object -Maximum).Maximum
      tpsMedianOfRunMedians = Get-Median -Values $perRunTps
      runMedians = ($perRunPrefill | ForEach-Object { [math]::Round($_, 1) }) -join ','
    }
    $summaryRows.Add($row) | Out-Null
    Write-Output ("{0,-18} {1,-5} prefill runMedians=[{2}] median={3} min={4} max={5} | decode median={6} | tok/s median={7}" -f `
        $row.size, $row.mode, $row.runMedians, (Format-Num $row.prefillMedianOfRunMedians), `
        (Format-Num $row.prefillRunMin), (Format-Num $row.prefillRunMax), `
        (Format-Num $row.decodeMedianOfRunMedians), (Format-Num $row.tpsMedianOfRunMedians))
  }
}

# Comparison with the previous cycle's cache-absent single round (C2). A >15% shift means
# the profiler flag was not the only difference; report it, never scale silently.
$referencePath = Join-Path $projectRoot $ReferenceArtifact
$deviationRows = New-Object System.Collections.ArrayList
if (Test-Path -LiteralPath $referencePath) {
  $reference = Get-Content -LiteralPath $referencePath -Raw | ConvertFrom-Json
  Write-Output "=== deviation vs $ReferenceArtifact (limit 15%)"
  foreach ($row in $summaryRows) {
    $ref = $reference.aggregates | Where-Object { $_.size -eq $row.size -and $_.mode -eq $row.mode } | Select-Object -First 1
    if ($null -eq $ref -or $null -eq $ref.prefillMs.median) { continue }
    $refValue = [double]$ref.prefillMs.median
    $newValue = [double]$row.prefillPooledMedian
    $pct = if ($refValue -gt 0) { [math]::Round((($newValue - $refValue) / $refValue) * 100.0, 1) } else { $null }
    $flag = if ($null -ne $pct -and [math]::Abs($pct) -gt 15.0) { 'OUTSIDE_15PCT' } else { 'within' }
    Write-Output ("  {0,-18} {1,-5} ref={2} new={3} delta={4}% {5}" -f $row.size, $row.mode, (Format-Num $refValue), (Format-Num $newValue), $pct, $flag)
    $deviationRows.Add([pscustomobject]@{
      size = $row.size; mode = $row.mode; referencePrefillMs = $refValue
      baselinePooledPrefillMs = $newValue; deltaPct = $pct; verdict = $flag
    }) | Out-Null
  }
} else {
  Write-Output "=== reference artifact not found at $referencePath; deviation skipped"
}

$summaryPath = Join-Path $outRoot "baseline-summary-$stampStart.json"
$summary = [pscustomobject]@{
  schema = 'nous-mnn-baseline-b2-v1'
  startedAt = $stampStart
  device = $Serial
  runtimeGpuProfile = @($accepted | ForEach-Object { $_.data.runtimeGpuProfile })[0]
  backends = $Backends
  repeats = $Repeats
  cacheCondition = 'absent'
  warmUp = 'disabled'
  startTempLimitC = $StartTempLimitC
  deltaTempLimitC = $DeltaTempLimitC
  acceptedRuns = @($accepted | ForEach-Object {
      [pscustomobject]@{
        run = $_.run; attempt = $_.attempt; artifact = (Split-Path -Leaf $_.artifact)
        startC = $_.startC; endC = $_.endC; deltaC = $_.deltaC
        runWallMs = $_.runWallMs; latencyValidity = $_.data.latencyValidity
        cacheCreatedDuringRun = $_.data.cacheCreatedDuringRun
        postRunCacheBytes = $_.postRunCacheBytes; postRunCacheSha = $_.postRunCacheSha
      }
    })
  discards = @($discards)
  summary = @($summaryRows)
  deviationVsPreviousCycle = @($deviationRows)
}
$summary | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $summaryPath -Encoding UTF8
Write-Output "=== summary=$summaryPath"
Write-Output "=== baseline end $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
