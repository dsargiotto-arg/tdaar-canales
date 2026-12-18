# Compila la APK desde este repo y deja SIEMPRE una sola APK actual en .\apk\
# Uso:  .\build-apk.ps1 -Version 9
param([int]$Version = 0)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot'
$env:JAVA_TOOL_OPTIONS = '-Djavax.net.ssl.trustStoreType=WINDOWS-ROOT'
Set-Content "$root\android\local.properties" 'sdk.dir=C\:\\Android\\sdk'
if ($Version -gt 0) {   # sube la version de la lista
    $j = Get-Content "$root\channels.json" -Raw -Encoding UTF8
    $j = [regex]::Replace($j, '"version":\s*\d+', "`"version`": $Version", 1)
    [IO.File]::WriteAllText("$root\channels.json", $j, (New-Object Text.UTF8Encoding $false))
}
Copy-Item "$root\channels.json" "$root\android\app\src\main\assets\channels.json" -Force
Push-Location "$root\android"
& 'C:\Android\gradle\gradle-8.7\bin\gradle.bat' --no-daemon -q assembleDebug
$ok = $LASTEXITCODE
Pop-Location
if ($ok -ne 0) { throw 'La compilacion fallo: no se toco la carpeta apk' }
$v = ((Get-Content "$root\channels.json" -Raw -Encoding UTF8) | Select-String '"version":\s*(\d+)').Matches[0].Groups[1].Value
Get-ChildItem "$root\apk\*.apk" | Remove-Item -Force
Copy-Item "C:\Android\build\tdaar\app\outputs\apk\debug\app-debug.apk" "$root\apk\Emint360-TV-v$v.apk"
"Listo: apk\Emint360-TV-v$v.apk"
