param([switch]$Trace,[string]$Song,[string]$Root='D:/MiuMiu')
$ErrorActionPreference='Stop'
$env:MIUMIU_DATA=Join-Path $Root 'app-data/desktop'
$logs=Join-Path $Root 'logs'
New-Item -ItemType Directory -Force $logs | Out-Null
Add-Type @"
using System;
using System.Runtime.InteropServices;
public static class MiuWindow {
    [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr hwnd,uint msg,int w,int l);
    [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr hwnd);
}
"@
$flags=@()
if ($Trace) {
    jfr configure --input default.jfc 'jdk.FileRead#threshold=0ms' 'jdk.FileWrite#threshold=0ms' 'jdk.SocketRead#threshold=0ms' 'jdk.SocketWrite#threshold=0ms' --output "$logs/access.jfc"
    if ($LASTEXITCODE) { throw 'JFR configuration failed' }
    $flags+='"-XX:StartFlightRecording=settings='+$logs+'/access.jfc,filename='+$logs+'/desktop.jfr,dumponexit=true"'
}
$flags+=@('-cp', ('"'+$PSScriptRoot+'/build/install/miumiu/lib/*"'),'miumiu.MainKt')
if($Song) { Write-Output "Song mode: WS_MB = private working set (psutil USS)"; $flags+=('"'+$Song+'"') }
$p=Start-Process java -ArgumentList $flags -PassThru -WindowStyle Hidden -RedirectStandardOutput "$logs/normal.log" -RedirectStandardError "$logs/normal.err"
try {
    for ($i=0;$i -lt 100;$i++) {
        Start-Sleep -Milliseconds 200
        $p.Refresh()
        if ($p.HasExited) { throw 'Unexpected exit' }
        if ($p.MainWindowTitle -eq 'miumiu') { break }
    }
    $handle=$p.MainWindowHandle
    if (!$handle -or $p.MainWindowTitle -ne 'miumiu') { throw 'No miumiu window' }
    Start-Sleep -Seconds 4
    foreach ($state in 'moving','static','minimized') {
        if ($state -eq 'static' -or ($Song -and $state -eq 'minimized')) {
            if ($Song) {
                [void][MiuWindow]::PostMessage($handle,256,32,0x390001)
                [void][MiuWindow]::PostMessage($handle,257,32,-1070006271)
            } else {
            [void][MiuWindow]::PostMessage($handle,256,66,0x300001)
            [void][MiuWindow]::PostMessage($handle,257,66,-1070596095)
            }
        }
        if ($state -eq 'minimized') { [void][MiuWindow]::PostMessage($handle,274,0xf020,0) }
        Start-Sleep -Milliseconds 1200
        if ([MiuWindow]::IsIconic($handle) -ne ($state -eq 'minimized')) { throw 'Iconify state mismatch' }
        $p.Refresh()
        $cpu=$p.TotalProcessorTime.TotalSeconds
        $timer=[Diagnostics.Stopwatch]::StartNew()
        $ws=1..16 | ForEach-Object {
            Start-Sleep -Milliseconds 250
            $p.Refresh()
            if($Song) {
                [double](python -c "import psutil; print(psutil.Process($($p.Id)).memory_full_info().uss/1e6)")
            } else { $p.WorkingSet64/1e6 }
        }
        $pct=($p.TotalProcessorTime.TotalSeconds-$cpu)*100/$timer.Elapsed.TotalSeconds/[Environment]::ProcessorCount
        '{0} WS_MB={1:N1} CPU={2:N2}% seconds={3:N2}' -f $state,($ws | Measure-Object -Average).Average,$pct,$timer.Elapsed.TotalSeconds
    }
} finally {
    if (!$p.HasExited) {
        [void]$p.CloseMainWindow()
        if (!$p.WaitForExit(15000)) { throw 'Window close timeout' }
    }
    Get-Content "$logs/normal.log"
    if ($p.ExitCode) { throw "exit=$($p.ExitCode)" }
}
