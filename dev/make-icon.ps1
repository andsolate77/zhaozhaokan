param([int]$Size = 256, [string]$Out = '')

# Launcher icon: pink background, big "找" on its own line, smaller "找看" below,
# white anime-style rounded font (HuaWen HuPo). All non-ASCII built from code points
# so Windows PowerShell 5.1 (GBK script reading) cannot corrupt the strings.
Add-Type -AssemblyName System.Drawing
if (-not $Out) { $Out = Join-Path (Split-Path -Parent $PSScriptRoot) 'res/mipmap-xxxhdpi/ic_launcher.png' }

$size = $Size
$zhao = [string][char]0x627E
$kan = [string][char]0x770B
$fontName = ([string][char]0x534E) + ([string][char]0x6587) + ([string][char]0x7425) + ([string][char]0x73C0)

$bmp = New-Object System.Drawing.Bitmap($size, $size)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
$g.Clear([System.Drawing.Color]::Transparent)

$r = [single]($size * 0.22)
$d = 2 * $r
$p = New-Object System.Drawing.Drawing2D.GraphicsPath
$p.AddArc(0, 0, $d, $d, 180, 90)
$p.AddArc($size - $d, 0, $d, $d, 270, 90)
$p.AddArc($size - $d, $size - $d, $d, $d, 0, 90)
$p.AddArc(0, $size - $d, $d, $d, 90, 90)
$p.CloseFigure()
$c1 = [System.Drawing.Color]::FromArgb(255, 253, 133, 165)
$c2 = [System.Drawing.Color]::FromArgb(255, 251, 114, 153)
$brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
    [System.Drawing.Point]::new(0, 0), [System.Drawing.Point]::new(0, $size), $c1, $c2)
$g.FillPath($brush, $p)

$white = [System.Drawing.Color]::White
$shadow = [System.Drawing.Color]::FromArgb(60, 150, 40, 80)
$sf = New-Object System.Drawing.StringFormat
$sf.Alignment = [System.Drawing.StringAlignment]::Center
$sf.LineAlignment = [System.Drawing.StringAlignment]::Center

function Draw-Fit([string]$text, [single]$wantPx, [single]$maxW, [single]$y, [single]$h) {
    $px = $wantPx
    $f = New-Object System.Drawing.Font($script:fontName, $px, [System.Drawing.FontStyle]::Regular, [System.Drawing.GraphicsUnit]::Pixel)
    $m = $script:g.MeasureString($text, $f)
    if ($m.Width -gt $maxW) {
        $px = [single]($px * $maxW / $m.Width)
        $f.Dispose()
        $f = New-Object System.Drawing.Font($script:fontName, $px, [System.Drawing.FontStyle]::Regular, [System.Drawing.GraphicsUnit]::Pixel)
    }
    $w = [single]($script:size - 4)
    $y2 = [single]($y + 3)
    $rect = New-Object System.Drawing.RectangleF(2, $y, $w, $h)
    $rectShadow = New-Object System.Drawing.RectangleF(4, $y2, $w, $h)
    $sb = New-Object System.Drawing.SolidBrush($script:shadow)
    $wb = New-Object System.Drawing.SolidBrush($script:white)
    $script:g.DrawString($text, $f, $sb, $rectShadow, $script:sf)
    $script:g.DrawString($text, $f, $wb, $rect, $script:sf)
    $f.Dispose(); $sb.Dispose(); $wb.Dispose()
}

# Line 1: single big character on its own line
Draw-Fit $zhao ([single]($size * 0.44)) ([single]($size * 0.76)) ([single]($size * 0.04)) ([single]($size * 0.56))
# Line 2: two smaller characters, auto-fitted to width
Draw-Fit ($zhao + $kan) ([single]($size * 0.23)) ([single]($size * 0.72)) ([single]($size * 0.60)) ([single]($size * 0.32))

$bmp.Save($Out, [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $bmp.Dispose(); $p.Dispose(); $brush.Dispose()
Write-Host "Icon written: $Out ($size x $size)"
