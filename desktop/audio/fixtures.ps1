# Test authoring only. Supply an existing encoder, never shipped or invoked by the player.
param([Parameter(Mandatory)][string]$Encoder,[string]$Dir='D:/MiuMiu/app-data/audio-test')
$ErrorActionPreference='Stop'
New-Item -ItemType Directory -Force $Dir | Out-Null
foreach($name in 'short.wav','tone.mp3','tone.flac','tone.ogg','long.wav','晨光 · Morning.wav') {
    $seconds=switch($name){'long.wav'{615} 'short.wav'{1} '晨光 · Morning.wav'{12} default{3}}
    $gain=if($seconds -gt 60){'0.0005'}else{'0.03'}
    $codec=if($name.EndsWith('.ogg')){'libvorbis'}elseif($name.EndsWith('.mp3')){'libmp3lame'}elseif($name.EndsWith('.flac')){'flac'}else{'pcm_s16le'}
    & $Encoder -loglevel error -n -f lavfi -i "sine=frequency=330:sample_rate=44100:duration=$seconds" -af "volume=$gain" -ac 2 -c:a $codec (Join-Path $Dir $name)
    if($LASTEXITCODE){throw $name}
}
