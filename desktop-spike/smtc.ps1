$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$type = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
$method = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.IsGenericMethod -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
} | Select-Object -First 1
$task = $method.MakeGenericMethod($type).Invoke($null,@($type::RequestAsync()))
if (!$task.Wait(5000)) { throw 'SMTC timeout' }
[Console]::OutputEncoding=[Text.Encoding]::UTF8
$props=[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties]
for ($i=1;$i -le 3;$i++) {
    $sessions=$task.Result.GetSessions()
    "sample=$i time=$(Get-Date -Format HH:mm:ss.fff) count=$($sessions.Count)"
    foreach($s in $sessions) {
        $row=[ordered]@{SourceAppUserModelId=$s.SourceAppUserModelId}
        try {
            $info=$s.GetPlaybackInfo()
            $row.PlaybackStatus=[string]$info.PlaybackStatus
            $row.Controls=$info.Controls | Select-Object IsPlayEnabled,IsPauseEnabled,IsPlayPauseToggleEnabled,IsNextEnabled,IsPreviousEnabled,IsPlaybackPositionEnabled
            $tl=$s.GetTimelineProperties()
            $row.TimelineProperties=@{startMs=$tl.StartTime.TotalMilliseconds;endMs=$tl.EndTime.TotalMilliseconds;positionMs=$tl.Position.TotalMilliseconds;minMs=$tl.MinSeekTime.TotalMilliseconds;maxMs=$tl.MaxSeekTime.TotalMilliseconds;updated=[string]$tl.LastUpdatedTime}
            $read=$method.MakeGenericMethod($props).Invoke($null,@($s.TryGetMediaPropertiesAsync()))
            if(!$read.Wait(3000)){throw 'Metadata timeout'}
            $meta=$read.Result
            $row.Title=$meta.Title
            $row.Artist=$meta.Artist
            $row.AlbumTitle=$meta.AlbumTitle
            $row.Thumbnail=$null -ne $meta.Thumbnail
        } catch { $row.Error=$_.Exception.Message }
        $row | ConvertTo-Json -Compress -Depth 4
    }
    if($i -lt 3){Start-Sleep -Seconds 2}
}
