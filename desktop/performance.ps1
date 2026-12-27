param([string]$Root='D:/MiuMiu',[string[]]$Modes=@('tray','idle','main','mini'),[int]$FirstRound=1,[int]$Rounds=3,[switch]$Soak)
$ErrorActionPreference='Stop'
$env:MIUMIU_DATA=Join-Path $Root 'app-data/04b-perf'
$out=Join-Path $Root ('logs/04b-'+(Get-Date -Format yyyyMMdd-HHmmss))
New-Item -ItemType Directory $out | Out-Null
Write-Output $out
$category=[Diagnostics.PerformanceCounterCategory]::new('Process')
$cores=[Environment]::ProcessorCount
$lib=Join-Path $PSScriptRoot 'build/install/miumiu/lib/*'
function Read-MiuCounters($proc) {
    $rows=$category.ReadCategory()
    $ids=$rows['ID Process']
    $parents=$rows['Creating Process ID']
    $names=@{}
    foreach($key in $ids.Keys) {
        $id=$ids[$key].Sample.RawValue
        if($id -eq $proc.Id -or $parents[$key].Sample.RawValue -eq $proc.Id){ $names[$id]=$key }
    }
    if(!$names.ContainsKey([long]$proc.Id)){ throw 'No live root counter' }
    if($names.Count -gt 1) {
        do {
            $before=$names.Count
            foreach($key in $ids.Keys) {
                if($names.ContainsKey($parents[$key].Sample.RawValue)){ $names[$ids[$key].Sample.RawValue]=$key }
            }
        } while($names.Count -gt $before)
    }
    $sum=0L
    $cpu=0L
    foreach($key in $names.Values) {
        $sum+=$rows['Working Set - Private'][$key].Sample.RawValue
        $cpu+=$rows['% Processor Time'][$key].Sample.RawValue
    }
    $proc.Refresh()
    return @{mb=$sum/1e6;cpu=$cpu/1e7;handles=$proc.HandleCount;count=$names.Count}
}
function Measure-MiuMode([string]$mode,[int]$round) {
    $base="$out/$mode-$round"
    $argsJvm=@('-Xms16m','-XX:+UseSerialGC','-Xmn12m','-XX:TieredStopAtLevel=1','-XX:MinHeapFreeRatio=10','-XX:MaxHeapFreeRatio=25','-cp',('"'+$lib+'"'),'miumiu.MainKt','--performance',$mode)
    $proc=Start-Process java -ArgumentList $argsJvm -WindowStyle Hidden -RedirectStandardOutput "$base.log" -RedirectStandardError "$base.err" -PassThru
    try {
        $timer=[Diagnostics.Stopwatch]::StartNew()
        while(!(Select-String -Path "$base.log" -Pattern '^READY ' -Quiet)) {
            if($proc.HasExited -or $timer.Elapsed.TotalSeconds -gt 45){throw "startup failed $mode"}
            Start-Sleep -Milliseconds 200
        }
        $timer.Restart()
        $warm=if($mode -eq 'soak'){0}else{60}
        $n=if($mode -eq 'soak'){1800}else{300}
        Write-Output "$(Get-Date -Format HH:mm:ss) $mode $round ready"
        $data=[Collections.Generic.List[object]]::new()
        for($i=0;$i -le $n;$i++) {
            $wait=($i+$warm)*1000-$timer.ElapsedMilliseconds
            if($wait -gt 0){Start-Sleep -Milliseconds $wait}
            if($proc.HasExited){ throw "premature process exit $mode, see $base.err" }
            $now=Read-MiuCounters $proc
            $t=$timer.Elapsed.TotalSeconds
            if($i) {
                $data.Add([pscustomobject]@{sec=$t;mb=$now.mb;cpu=100*($now.cpu-$prev.cpu)/($t-$last)/$cores;handles=$now.handles;processes=$now.count})
            }
            $prev=$now
            $last=$t
        }
        $data | Export-Csv "$base.csv"
        if(!$proc.WaitForExit(18000) -or $proc.ExitCode -ne 0 -or !(Select-String "$base.log" -Pattern '^COMPLETE ' -Quiet)) {throw "exit failed $mode"}
        $summary=[ordered]@{mode=$mode;round=$round;exit=$proc.ExitCode;samples=$data.Count;processes=($data.processes|Measure-Object -Maximum).Maximum}
        foreach($metric in 'mb','cpu','handles') {
            $values=$data.$metric
            $stats=$values|Measure-Object -Average -Maximum
            $summary[$metric]=[math]::Round($stats.Average,3)
            $summary["${metric}95"]=[math]::Round(($values|Sort-Object)[[int]($n*.95)-1],3)
            $summary["${metric}Peak"]=[math]::Round($stats.Maximum,3)
            $summary["${metric}Delta"]=[math]::Round(($values[-30..-1]|Measure-Object -Average).Average-($values[0..29]|Measure-Object -Average).Average,3)
        }
        $line=$summary|ConvertTo-Json -Compress
        $line|Add-Content "$out/summary.jsonl"
        Write-Output $line
    } finally {
        if(!$proc.HasExited) { [void]$proc.CloseMainWindow(); if(!$proc.WaitForExit(6000)){$proc.Kill()} }
        $proc.Dispose()
    }
}
for($round=$FirstRound;$round -le $Rounds;$round++) {
    foreach($mode in $Modes) { Measure-MiuMode $mode $round }
}
if($Soak){ Measure-MiuMode soak 1 }
