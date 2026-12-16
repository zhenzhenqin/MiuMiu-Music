# PowerShell 7, Windows x64, JDK 21. Plays a quiet 100 ms tone.
param([string]$Root = 'D:/MiuMiu')
$ErrorActionPreference = 'Stop'
$Root = [IO.Path]::GetFullPath($Root)
$sdk = Join-Path $Root 'sdk'
$out = Join-Path $Root 'logs'
New-Item -ItemType Directory -Force $sdk,$out | Out-Null
$pins = @{
    'lwjgl-3.3.3-natives-windows.jar' = '5EE63A19187EFE5BB8747FD24F7B13257DB348DF5AD641113A3695E43F213959'
    'lwjgl-3.3.3.jar' = 'DC9C7B2D48E8396D68895F8902FFA01E46253DE44DFE927533FF09457EBFEEC4'
    'lwjgl-glfw-3.3.3-natives-windows.jar' = '98155B451DFC6F585089DEC77A12F9C05789C4DCEB8DA472F9D308160101A70D'
    'lwjgl-glfw-3.3.3.jar' = 'BEDC757FD2B1B255146DB26B74B9CBD1FCF5644B89B47B104FA721C741604259'
    'lwjgl-opengl-3.3.3-natives-windows.jar' = 'F45E5F60596B03B2E3D8B98A123C855EBD0B5154C8155DC2A56B890CCC907477'
    'lwjgl-opengl-3.3.3.jar' = '5062DA750E5F7EC89E27E8B67B7D40FA8C4B16890159E35F828116CE6C8ECA1E'
}
$jars = foreach ($file in $pins.Keys) {
    $path = Join-Path $sdk $file
    if (!(Test-Path -LiteralPath $path)) {
        $artifact = ($file -split '-3\.3\.3')[0]
        Invoke-WebRequest "https://repo.maven.apache.org/maven2/org/lwjgl/$artifact/3.3.3/$file" -OutFile $path
    }
    if ((Get-FileHash $path).Hash -ne $pins[$file]) { throw "SHA256 mismatch $file" }
    $path
}
$cp = ($jars + $out) -join ';'
Push-Location "$PSScriptRoot/.."
try {
    javac -cp $cp -d $out desktop-spike/Probe.java
    if ($LASTEXITCODE) { throw "javac exit=$LASTEXITCODE" }
    $failed = @()
    foreach ($mode in 'gl','audio','smtc') {
        $log = Join-Path $out "$mode.log"
        if ($mode -eq 'smtc') {
            powershell.exe -NoProfile -NonInteractive -File desktop-spike/smtc.ps1 2>&1 | Tee-Object $log
        } else {
            java "-Dorg.lwjgl.system.SharedLibraryExtractPath=$sdk/native" -cp $cp Probe $mode "$out/shape.png" 2>&1 | Tee-Object $log
        }
        $code = $LASTEXITCODE
        "exit=$code" | Tee-Object -Append $log
        if ($code) { $failed += $mode }
    }
    if ($failed.Count) { throw "Failed probes $failed" }
} finally { Pop-Location }
