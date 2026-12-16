# Windows hardware run after installDist and fixtures.ps1. Test audio only.
param([string]$Root='D:/MiuMiu')
$ErrorActionPreference='Stop'
$logs=Join-Path $Root 'logs'
$env:MIUMIU_DATA=Join-Path $Root 'app-data/audio-test/window-soak'
$wave=Join-Path $Root 'app-data/audio-test/long.wav'
if (!(Test-Path -LiteralPath $wave)) { throw 'Generate the test WAV first' }
New-Item -ItemType Directory -Force $logs | Out-Null
$log=Join-Path $logs 'soak.log'
$lib=Join-Path $PSScriptRoot '../build/install/miumiu/lib/*'
$proc=Start-Process java -ArgumentList '-cp',('"'+$lib+'"'),'miumiu.MainKt','--soak',('"'+$wave+'"') -WindowStyle Hidden -PassThru -RedirectStandardOutput $log -RedirectStandardError "$logs/soak.err"
$watch=[Diagnostics.Stopwatch]::StartNew()
$samples=while(!$proc.HasExited) {
    $proc.Refresh()
    $cpu=$proc.TotalProcessorTime.TotalSeconds
    $t=$watch.Elapsed.TotalSeconds
    if ($t -gt 660) {
        [void]$proc.CloseMainWindow()
        throw 'Audio test timeout'
    }
    Start-Sleep -Milliseconds 1000
    $proc.Refresh()
    if(!$proc.HasExited) {
        $line=Get-Content $log -Tail 1
        if ($line -match 'sec=(\d+) .*minimized=(\w+)') {
            [pscustomobject]@{
                sec=[int]$Matches[1]
                min=$Matches[2]
                ws=$proc.WorkingSet64/1e6
                cpu=($proc.TotalProcessorTime.TotalSeconds-$cpu)*100/($watch.Elapsed.TotalSeconds-$t)/[Environment]::ProcessorCount
            }
        }
    }
}
$samples | Export-Csv "$logs/soak.csv" -NoTypeInformation
# Use interior windows only. The app publishes a line every ten seconds.
$fg=@($samples | Where-Object { $_.sec -in 10,20 -and $_.min -eq 'false' })
$bg=@($samples | Where-Object { $_.sec -ge 60 -and $_.sec -le 570 -and $_.min -eq 'true' })
foreach ($group in $fg,$bg) {
    "minimized=$($group[0].min) count=$($group.Count) WS_MB=$(($group | Measure-Object ws -Average).Average) CPU_percent=$(($group | Measure-Object cpu -Average).Average)"
}
if ($proc.ExitCode -or $fg.Count -lt 10 -or $bg.Count -lt 450 -or
    !(Select-String -Path $log -Pattern '^audio sec=60[0-9] .*minimized=false' -Quiet) -or
    !(Select-String -Path $log -Pattern 'live=0 errors=0' -Quiet)) { throw 'Soak evidence incomplete' }
