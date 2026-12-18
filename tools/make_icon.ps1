Add-Type -AssemblyName System.Drawing

function New-RoundedPath([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $r * 2
    $p.AddArc($x, $y, $d, $d, 180, 90)
    $p.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $p.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90)
    $p.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    return $p
}

$S = 1024
$bmp = New-Object System.Drawing.Bitmap($S, $S, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
$g.Clear([System.Drawing.Color]::Transparent)

# 底板：圆角方形 + 对角渐变
$inset = 40
$radius = 220
$path = New-RoundedPath $inset $inset ($S - 2 * $inset) ($S - 2 * $inset) $radius
$rect = New-Object System.Drawing.RectangleF(0, 0, $S, $S)
$brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
    $rect,
    [System.Drawing.Color]::FromArgb(255, 92, 170, 255),
    [System.Drawing.Color]::FromArgb(255, 24, 84, 196),
    [System.Drawing.Drawing2D.LinearGradientMode]::ForwardDiagonal)
$g.FillPath($brush, $path)

# 内描边（极细白线）
$penEdge = New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(60, 255, 255, 255), 6)
$inner = New-RoundedPath ($inset + 13) ($inset + 13) ($S - 2 * ($inset + 13)) ($S - 2 * ($inset + 13)) ($radius - 11)
$g.DrawPath($penEdge, $inner)

# 中央「久」：白色粗体，居中
$fonts = @('Microsoft YaHei UI', 'Microsoft YaHei', 'SimHei')
$font = $null
foreach ($f in $fonts) {
    $t = New-Object System.Drawing.Font($f, 500, [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel)
    if ($t.Name -eq $f) { $font = $t; break }
    $t.Dispose()
}
if ($null -eq $font) { $font = New-Object System.Drawing.Font('Arial', 470, [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel) }

$sf = New-Object System.Drawing.StringFormat
$sf.Alignment = [System.Drawing.StringAlignment]::Center
$sf.LineAlignment = [System.Drawing.StringAlignment]::Center
$box = New-Object System.Drawing.RectangleF(112, 132, 800, 760)
$g.DrawString('久', $font, [System.Drawing.Brushes]::White, $box, $sf)

$g.Dispose()

$root = Split-Path -Parent $PSScriptRoot
$dir = Join-Path $root 'src\main\resources\icons'
New-Item -ItemType Directory -Path $dir -Force | Out-Null
$png = Join-Path $dir 'app.png'
$bmp.Save($png, [System.Drawing.Imaging.ImageFormat]::Png)

# 多尺寸 ICO（PNG 帧）
$sizes = @(256, 128, 64, 48, 32, 16)
$frames = @()
foreach ($sz in $sizes) {
    $small = New-Object System.Drawing.Bitmap($sz, $sz, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $sg = [System.Drawing.Graphics]::FromImage($small)
    $sg.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $sg.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $sg.DrawImage($bmp, 0, 0, $sz, $sz)
    $sg.Dispose()
    $ms = New-Object System.IO.MemoryStream
    $small.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
    $frames += , $ms.ToArray()
    $ms.Dispose()
    $small.Dispose()
}

$ico = Join-Path $dir 'app.ico'
$fs = [System.IO.File]::Create($ico)
$bw = New-Object System.IO.BinaryWriter($fs)
$bw.Write([UInt16]0)
$bw.Write([UInt16]1)
$bw.Write([UInt16]$sizes.Count)
$offset = 6 + 16 * $sizes.Count
for ($i = 0; $i -lt $sizes.Count; $i++) {
    $sz = $sizes[$i]
    $b = if ($sz -ge 256) { 0 } else { $sz }
    $bw.Write([Byte]$b)
    $bw.Write([Byte]$b)
    $bw.Write([Byte]0)
    $bw.Write([Byte]0)
    $bw.Write([UInt16]1)
    $bw.Write([UInt16]32)
    $bw.Write([UInt32]$frames[$i].Length)
    $bw.Write([UInt32]$offset)
    $offset += $frames[$i].Length
}
foreach ($f in $frames) { $bw.Write($f) }
$bw.Flush(); $bw.Dispose(); $fs.Dispose()

# 预览图：1024 + 256 + 64 + 32 + 16 拼一张，便于检查小尺寸
$prev = New-Object System.Drawing.Bitmap(1024, 200, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$pg = [System.Drawing.Graphics]::FromImage($prev)
$pg.Clear([System.Drawing.Color]::FromArgb(245, 245, 247))
$pg.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$x = 8
foreach ($sz in @(128, 64, 48, 32, 16)) {
    $pg.DrawImage($bmp, $x, (200 - $sz) / 2, $sz, $sz)
    $x += $sz + 16
}
$pg.Dispose()
$prev.Save((Join-Path $env:TEMP 'jiuan-icon-preview.png'), [System.Drawing.Imaging.ImageFormat]::Png)
$prev.Dispose()
$bmp.Dispose()

Get-ChildItem -LiteralPath $dir | Select-Object Name, Length
