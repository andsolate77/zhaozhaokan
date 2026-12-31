param([int]$Size = 256, [string]$Out = '')

# Launcher icon: pink rounded background, single white "找" character, centered and auto-fitted.
# Font: Microsoft YaHei Bold (the modern sans family bilibili uses in its CSS font stack /
# brand guidelines Noto Sans family). All non-ASCII built from code points so Windows
# PowerShell 5.1 (GBK script reading) cannot corrupt the strings.
Add-Type -AssemblyName System.Drawing
if (-not $Out) { $Out = Join-Path (Split-Path -Parent $PSScriptRoot) 'res/mipmap-xxxhdpi/ic_launcher.png' }

$size = $Size
$zhao = [string][char]0x627E
$fontName = ([string][char]0x5FAE) + ([string][char]0x8F6F) + ([string][char]0x96C5) + ([string][char]0x9ED1) # 微软雅黑

$bmp = New-Object System.Drawing.Bitmap($size, $size)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
$g.Clear([System.Drawing.Color]::Transparent)

# Bilibili-pink rounded square with a subtle vertical gradient.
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
$sf = New-Object System.Drawing.StringFormat
$sf.Alignment = [System.Drawing.StringAlignment]::Center
$sf.LineAlignment = [System.Drawing.StringAlignment]::Center

function Draw-Fit([string]$text, [single]$wantPx, [single]$maxW, [single]$maxH) {
    $px = $wantPx
    $f = New-Object System.Drawing.Font($script:fontName, $px, [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel)
    $m = $script:g.MeasureString($text, $f)
    $scale = [Math]::Min(1.0, [Math]::Min($maxW / $m.Width, $maxH / $m.Height))
    if ($scale -lt 1.0) {
        $px = [single]($px * $scale)
        $f.Dispose()
        $f = New-Object System.Drawing.Font($script:fontName, $px, [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel)
    }
    $rect = New-Object System.Drawing.RectangleF(0, 0, [single]$script:size, [single]$script:size)
    $wb = New-Object System.Drawing.SolidBrush($script:white)
    $script:g.DrawString($text, $f, $wb, $rect, $script:sf)
    $f.Dispose(); $wb.Dispose()
}

# One character only, centered, auto-fitted to both canvas width and height.
Draw-Fit $zhao ([single]($size * 0.80)) ([single]($size * 0.80)) ([single]($size * 0.78))

$bmp.Save($Out, [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $bmp.Dispose(); $p.Dispose(); $brush.Dispose()
Write-Host "Icon written: $Out ($size x $size)"
