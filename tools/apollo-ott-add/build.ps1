# Builds ApolloOttAdd.exe with the C# compiler that ships with Windows (.NET Framework 4.x),
# so the program runs on any Windows 10 or 11 with nothing installed.
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$out = Join-Path $here 'build'
New-Item -ItemType Directory -Force $out | Out-Null
& $csc /nologo /target:winexe /optimize+ /codepage:65001 /platform:anycpu `
    "/out:$out\ApolloOttAdd.exe" `
    "/win32manifest:$here\app.manifest" `
    "/resource:$here\ott-open.ps1,ott-open.ps1" `
    /r:System.dll /r:System.Core.dll /r:System.Drawing.dll /r:System.Windows.Forms.dll `
    /r:System.ServiceProcess.dll /r:System.Web.Extensions.dll `
    "$here\Program.cs"
if ($LASTEXITCODE -ne 0) { throw "csc failed ($LASTEXITCODE)" }
Get-Item "$out\ApolloOttAdd.exe" | Select-Object Name, Length
