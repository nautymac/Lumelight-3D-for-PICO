# Builds ApolloOttAdd.exe and its setup program, ApolloOttAddSetup.exe, with the C# compiler
# that ships with Windows (.NET Framework 4.x): both run on any Windows 10 or 11 with nothing
# installed, and nothing has to be installed to build them.
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$out = Join-Path $here 'build'
New-Item -ItemType Directory -Force $out | Out-Null

# The icon: a play mark with a plus, drawn here so that no picture file is kept in the tree.
Add-Type -AssemblyName System.Drawing
function New-IconPng([int]$size) {
    $bmp = New-Object Drawing.Bitmap $size, $size
    $g = [Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'
    $g.Clear([Drawing.Color]::Transparent)
    $s = $size / 256.0
    $r = [single](52 * $s)
    $w = [single]($size - 1)
    $path = New-Object Drawing.Drawing2D.GraphicsPath
    $path.AddArc(0, 0, 2 * $r, 2 * $r, 180, 90)
    $path.AddArc($w - 2 * $r, 0, 2 * $r, 2 * $r, 270, 90)
    $path.AddArc($w - 2 * $r, $w - 2 * $r, 2 * $r, 2 * $r, 0, 90)
    $path.AddArc(0, $w - 2 * $r, 2 * $r, 2 * $r, 90, 90)
    $path.CloseFigure()
    $back = New-Object Drawing.Drawing2D.LinearGradientBrush (New-Object Drawing.Rectangle 0, 0, $size, $size),
        ([Drawing.Color]::FromArgb(255, 44, 48, 66)), ([Drawing.Color]::FromArgb(255, 16, 17, 24)), 90
    $g.FillPath($back, $path)
    $play = [Drawing.PointF[]]@(
        (New-Object Drawing.PointF ([single](86 * $s)), ([single](66 * $s))),
        (New-Object Drawing.PointF ([single](86 * $s)), ([single](176 * $s))),
        (New-Object Drawing.PointF ([single](180 * $s)), ([single](121 * $s))))
    $g.FillPolygon([Drawing.Brushes]::White, $play)
    $badge = New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(255, 229, 72, 77))
    $g.FillEllipse($badge, [single](150 * $s), [single](150 * $s), [single](92 * $s), [single](92 * $s))
    $pen = New-Object Drawing.Pen ([Drawing.Color]::White), ([single][Math]::Max(1.5, 16 * $s))
    $g.DrawLine($pen, [single](196 * $s), [single](172 * $s), [single](196 * $s), [single](220 * $s))
    $g.DrawLine($pen, [single](172 * $s), [single](196 * $s), [single](220 * $s), [single](196 * $s))
    $g.Dispose()
    $stream = New-Object IO.MemoryStream
    $bmp.Save($stream, [Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
    , $stream.ToArray()
}
$sizes = 16, 24, 32, 48, 64, 256
$pngs = foreach ($size in $sizes) { , (New-IconPng $size) }
$ico = New-Object IO.MemoryStream
$w = New-Object IO.BinaryWriter $ico
$w.Write([uint16]0); $w.Write([uint16]1); $w.Write([uint16]$sizes.Count)
$offset = 6 + 16 * $sizes.Count
for ($i = 0; $i -lt $sizes.Count; $i++) {
    $w.Write([byte]($sizes[$i] % 256)); $w.Write([byte]($sizes[$i] % 256))
    $w.Write([byte]0); $w.Write([byte]0); $w.Write([uint16]1); $w.Write([uint16]32)
    $w.Write([uint32]$pngs[$i].Length); $w.Write([uint32]$offset)
    $offset += $pngs[$i].Length
}
foreach ($png in $pngs) { $w.Write($png) }
[IO.File]::WriteAllBytes("$out\app.ico", $ico.ToArray())

& $csc /nologo /target:winexe /optimize+ /codepage:65001 /platform:anycpu `
    "/out:$out\ApolloOttAdd.exe" `
    "/win32manifest:$here\app.manifest" "/win32icon:$out\app.ico" `
    "/resource:$here\ott-open.ps1,ott-open.ps1" `
    /r:System.dll /r:System.Core.dll /r:System.Drawing.dll /r:System.Windows.Forms.dll `
    /r:System.ServiceProcess.dll /r:System.Web.Extensions.dll `
    "$here\Program.cs"
if ($LASTEXITCODE -ne 0) { throw "csc failed for the program ($LASTEXITCODE)" }

& $csc /nologo /target:winexe /optimize+ /codepage:65001 /platform:anycpu `
    "/out:$out\ApolloOttAddSetup.exe" `
    "/win32manifest:$here\app.manifest" "/win32icon:$out\app.ico" `
    "/resource:$out\ApolloOttAdd.exe,ApolloOttAdd.exe" `
    /r:System.dll /r:System.Core.dll /r:System.Drawing.dll /r:System.Windows.Forms.dll `
    /r:Microsoft.CSharp.dll `
    "$here\Setup.cs"
if ($LASTEXITCODE -ne 0) { throw "csc failed for the setup program ($LASTEXITCODE)" }
Get-Item "$out\ApolloOttAdd.exe", "$out\ApolloOttAddSetup.exe" | Select-Object Name, Length
