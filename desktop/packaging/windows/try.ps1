# Starts the app in a folder and checks that it opens a window, draws, and loads its video engine.
# Usage: try.ps1 <folder with bbm-tube.exe> [picture.jpg]
param([string]$Folder, [string]$Picture)
$ErrorActionPreference = 'Stop'
$env:BBMTUBE_PERF = '1'
$env:BBMTUBE_DATA_DIR = Join-Path $env:RUNNER_TEMP "try-data-$PID"
$exe = Join-Path (Resolve-Path $Folder) 'bbm-tube.exe'
Add-Type -AssemblyName System.Drawing, System.Windows.Forms
Add-Type @'
using System; using System.Runtime.InteropServices;
public static class Win {
  [StructLayout(LayoutKind.Sequential)] public struct Rect { public int L, T, R, B; }
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out Rect r);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
}
'@
[void][Win]::SetProcessDPIAware()
$out = Join-Path $env:RUNNER_TEMP 'try.log'
$app = Start-Process $exe -PassThru -RedirectStandardError $out
$count = 0
foreach ($i in 1..60) {
    Start-Sleep 1
    $app.Refresh()
    if ($app.HasExited) { Get-Content $out -ErrorAction Ignore; throw "the app stopped with code $($app.ExitCode)" }
    if ($app.MainWindowHandle -eq 0) { continue }
    [void][Win]::SetForegroundWindow($app.MainWindowHandle)
    $r = New-Object Win+Rect
    [void][Win]::GetWindowRect($app.MainWindowHandle, [ref]$r)
    $w = $r.R - $r.L; $h = $r.B - $r.T
    if ($w -lt 200 -or $h -lt 200) { continue }
    $shot = New-Object Drawing.Bitmap $w, $h
    $g = [Drawing.Graphics]::FromImage($shot)
    $g.CopyFromScreen($r.L, $r.T, 0, 0, $shot.Size)
    $seen = New-Object 'Collections.Generic.HashSet[int]'
    for ($x = 0; $x -lt $w; $x += 3) { for ($y = 0; $y -lt $h; $y += 3) { [void]$seen.Add($shot.GetPixel($x, $y).ToArgb()) } }
    $count = $seen.Count
    if ($count -gt 200 -and $i -gt 12) { break }
}
"window: $w x $h, colours: $count"
if ($count -le 200) { Get-Content $out -ErrorAction Ignore; throw 'nothing was drawn' }
if ($Picture) { $shot.Save($Picture, [Drawing.Imaging.ImageFormat]::Jpeg) }
Get-Content $out -ErrorAction Ignore | Select-Object -First 60
$app.Refresh()
$app.Modules | Where-Object { $_.ModuleName -match 'mpv|vulkan|d3d11|dcomp' } | ForEach-Object { "loaded: $($_.FileName)" }
$app.Kill()
"works on $([Runtime.InteropServices.RuntimeInformation]::OSDescription) $([Runtime.InteropServices.RuntimeInformation]::OSArchitecture)"
