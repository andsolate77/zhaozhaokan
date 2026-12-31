param([string]$Match = "", [switch]$List, [int]$Wait = 0, [switch]$Shot, [string]$ShotName = "shot")
$adb = 'E:\ds\work\toolchain\android-sdk\platform-tools\adb.exe'
$env:TEMP = 'E:\ds\work\adb-tmp'; $env:TMP = 'E:\ds\work\adb-tmp'; $env:ANDROID_ADB_SERVER_PORT = '5038'
$out = 'E:\ds\zhaoju-player\out\device'
New-Item -ItemType Directory -Force -Path $out | Out-Null
if ($Wait) { Start-Sleep -Milliseconds $Wait }
& $adb -s 68cb309b shell uiautomator dump /sdcard/zz_ui.xml *> $null
& $adb -s 68cb309b pull /sdcard/zz_ui.xml "$out\ui.xml" *> $null
try { [xml]$x = Get-Content "$out\ui.xml" -Raw -Encoding UTF8 } catch { Write-Output 'dump parse failed'; exit 1 }
$nodes = $x.SelectNodes('//node[@text!=""]')
if ($List) { $nodes | ForEach-Object { '{0} | {1}' -f $_.text, $_.bounds }; exit 0 }
if ($Shot) {
    & $adb -s 68cb309b shell screencap -p /sdcard/zz_shot.png *> $null
    & $adb -s 68cb309b pull /sdcard/zz_shot.png "$out\$ShotName.png" *> $null
    Write-Output "shot: $out\$ShotName.png"
}
if ($Match) {
    $n = $nodes | Where-Object { $_.text -match $Match } | Select-Object -First 1
    if (-not $n) { Write-Output "NOT FOUND: $Match"; exit 2 }
    $b = $n.bounds
    if ($b -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
        $cx = [int](([int]$Matches[1] + [int]$Matches[3]) / 2)
        $cy = [int](([int]$Matches[2] + [int]$Matches[4]) / 2)
        & $adb -s 68cb309b shell input tap $cx $cy
        Write-Output "TAP '$($n.text)' at $cx,$cy"
    }
}
