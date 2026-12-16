$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$type = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
$method = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.IsGenericMethod -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
} | Select-Object -First 1
$task = $method.MakeGenericMethod($type).Invoke($null,@($type::RequestAsync()))
if (!$task.Wait(5000)) { throw 'SMTC timeout' }
$sessions = $task.Result.GetSessions()
"SMTC sessions=$($sessions.Count)"
"CloudMusic playing=$(@($sessions | Where-Object { $_.SourceAppUserModelId -match 'cloudmusic' -and $_.GetPlaybackInfo().PlaybackStatus -eq 'Playing' }).Count)"
