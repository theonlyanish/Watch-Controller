# Summarises cursor-flow hop timing from the watch's "Flow" log lines.
#
#   .\tools\hop-stats.ps1                 # read the connected watch's log over adb
#   .\tools\hop-stats.ps1 -LogFile flow.txt
#
# Each successful hop logs connected_ms (arm crossed the edge -> new computer connected) and
# pinned_ms (-> cursor pinned to the entry edge, i.e. usable). Clear the log first with
# `adb logcat -c`, do ~20 hops, then run this.
param(
    [string]$LogFile,
    [string]$Adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
)

$lines = if ($LogFile) { Get-Content $LogFile } else { & $Adb logcat -d -s Flow }

$ok = @(); $failed = 0
foreach ($l in $lines) {
    if ($l -match 'hop ok connected_ms=(\d+) pinned_ms=(\d+)') {
        $ok += [pscustomobject]@{ Connected = [int]$Matches[1]; Pinned = [int]$Matches[2] }
    } elseif ($l -match 'hop failed') {
        $failed++
    }
}

function Get-Percentile([int[]]$values, [double]$p) {
    $s = $values | Sort-Object
    $i = [math]::Min($s.Count - 1, [math]::Max(0, [math]::Ceiling($p * $s.Count) - 1))
    $s[$i]
}

if ($ok.Count -eq 0) { "No hops found ($failed failed)."; return }

$total = $ok.Count + $failed
"Hops: $($ok.Count) ok, $failed failed ($([math]::Round(100 * $ok.Count / $total))% success)"
foreach ($field in 'Connected', 'Pinned') {
    $v = [int[]]($ok | ForEach-Object { $_.$field })
    "{0,-10} median {1,5} ms   p90 {2,5} ms   min {3,5} ms   max {4,5} ms" -f `
        $field, (Get-Percentile $v 0.5), (Get-Percentile $v 0.9),
        ($v | Measure-Object -Minimum).Minimum, ($v | Measure-Object -Maximum).Maximum
}
