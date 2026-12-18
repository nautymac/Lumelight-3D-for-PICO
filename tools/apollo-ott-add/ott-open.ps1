# Opens a streaming site in an Edge app window and puts it in full screen, for an Apollo or
# Sunshine stream. Apollo OTT Add writes this file next to apps.json and points its entries at it.
#   -Url    the site
#   -Id     a short name; the window opened for it is remembered under this name
#   -Check  only says what it would do
param(
    [Parameter(Mandatory = $true)][string]$Url,
    [string]$Id = 'ott',
    [switch]$Check
)
$ErrorActionPreference = 'Stop'
Add-Type @'
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;
public static class OttWin {
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int L, T, R, B; }
    [StructLayout(LayoutKind.Sequential)] public struct MONITORINFO { public int Size; public RECT Monitor; public RECT Work; public int Flags; }
    delegate bool EnumProc(IntPtr h, IntPtr l);
    [DllImport("user32.dll")] static extern bool EnumWindows(EnumProc p, IntPtr l);
    [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetClassName(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll")] static extern int GetWindowThreadProcessId(IntPtr h, out int pid);
    [DllImport("user32.dll")] static extern bool GetWindowRect(IntPtr h, out RECT r);
    [DllImport("user32.dll")] static extern IntPtr MonitorFromWindow(IntPtr h, int flags);
    [DllImport("user32.dll")] static extern bool GetMonitorInfo(IntPtr m, ref MONITORINFO i);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int cmd);
    [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr h);
    [DllImport("user32.dll")] static extern void keybd_event(byte vk, byte scan, int flags, UIntPtr extra);

    // Every Edge window that is on screen. Edge keeps all of them in one process, so the
    // process list shows only one; this walks the windows instead.
    public static long[] EdgeWindows() {
        var found = new List<long>();
        var names = new Dictionary<int, string>();
        EnumWindows(delegate(IntPtr h, IntPtr l) {
            if (!IsWindowVisible(h)) return true;
            var cls = new StringBuilder(64);
            GetClassName(h, cls, 64);
            if (cls.ToString() != "Chrome_WidgetWin_1") return true;
            RECT r; GetWindowRect(h, out r);
            if (r.R - r.L < 200 || r.B - r.T < 200) return true;
            int pid; GetWindowThreadProcessId(h, out pid);
            string name;
            if (!names.TryGetValue(pid, out name)) {
                try { name = Process.GetProcessById(pid).ProcessName; } catch (Exception) { name = ""; }
                names[pid] = name;
            }
            if (string.Equals(name, "msedge", StringComparison.OrdinalIgnoreCase)) found.Add(h.ToInt64());
            return true;
        }, IntPtr.Zero);
        return found.ToArray();
    }
    public static bool Full(IntPtr h) {
        RECT w; GetWindowRect(h, out w);
        MONITORINFO m = new MONITORINFO(); m.Size = Marshal.SizeOf(typeof(MONITORINFO));
        GetMonitorInfo(MonitorFromWindow(h, 2), ref m);
        return w.L <= m.Monitor.L && w.T <= m.Monitor.T && w.R >= m.Monitor.R && w.B >= m.Monitor.B;
    }
    public static void Key(byte vk) { keybd_event(vk, 0, 0, UIntPtr.Zero); keybd_event(vk, 0, 2, UIntPtr.Zero); }
}
'@

function Find-Edge {
    foreach ($key in 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\msedge.exe',
                     'HKCU:\SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\msedge.exe') {
        $path = (Get-ItemProperty $key -ErrorAction SilentlyContinue).'(default)'
        if ($path -and (Test-Path $path)) { return $path }
    }
    foreach ($root in ${env:ProgramFiles(x86)}, $env:ProgramFiles) {
        if ($root) {
            $path = Join-Path $root 'Microsoft\Edge\Application\msedge.exe'
            if (Test-Path $path) { return $path }
        }
    }
    return $null
}

$safe = ($Id -replace '[^A-Za-z0-9_-]', '')
if (-not $safe) { $safe = 'ott' }
$folder = Join-Path $env:LOCALAPPDATA 'ApolloOttAdd'
$note = Join-Path $folder "$safe.window"

# The window opened last time, if it is still there: a second start must not pile up windows.
$window = 0L
if (Test-Path $note) {
    $saved = 0L
    if ([long]::TryParse((Get-Content $note -TotalCount 1), [ref]$saved) -and ([OttWin]::EdgeWindows() -contains $saved)) {
        $window = $saved
    }
}

if ($window -eq 0) {
    $edge = Find-Edge
    if ($Check) {
        if ($edge) { "no window for ${safe}: Edge would open $Url" } else { "no Edge: the default browser would open $Url" }
        return
    }
    if (-not $edge) { Start-Process $Url; return }
    $before = [OttWin]::EdgeWindows()
    Start-Process $edge -ArgumentList "--app=$Url", '--start-fullscreen'
    for ($i = 0; $i -lt 60 -and $window -eq 0; $i++) {
        Start-Sleep -Milliseconds 500
        foreach ($h in [OttWin]::EdgeWindows()) { if ($before -notcontains $h) { $window = $h; break } }
    }
    if ($window -eq 0) { return }
    New-Item -ItemType Directory -Force $folder | Out-Null
    Set-Content -Path $note -Value $window
    Start-Sleep -Seconds 2    # the page is still coming up, and F11 is lost before that
}

$h = [IntPtr]$window
if ($Check) {
    if ([OttWin]::Full($h)) { "the window for $safe is open and full screen" } else { "the window for $safe is open: F11 would be pressed" }
    return
}
for ($try = 0; $try -lt 5; $try++) {
    if ([OttWin]::IsIconic($h)) { [OttWin]::ShowWindow($h, 9) | Out-Null }
    # Windows lets a background program bring a window forward only right after a key press.
    [OttWin]::Key(0x12)
    [OttWin]::SetForegroundWindow($h) | Out-Null
    Start-Sleep -Milliseconds 400
    if ([OttWin]::GetForegroundWindow() -eq $h) {
        if ([OttWin]::Full($h)) { return }
        [OttWin]::Key(0x7A)
        Start-Sleep -Milliseconds 900
        if ([OttWin]::Full($h)) { return }
    }
    Start-Sleep -Milliseconds 600
}
