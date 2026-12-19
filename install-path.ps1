$ErrorActionPreference = 'Stop'
$bin = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot 'bin')).Path
if (-not (Test-Path -LiteralPath "$bin\ggrab.cmd") -or -not (Test-Path -LiteralPath "$PSScriptRoot\target\ggrab.jar")) {
    throw 'Build ggrab with setup.cmd before registering the command.'
}

# Keep unexpanded entries such as %USERPROFILE% intact, including their registry type.
$key = [Microsoft.Win32.Registry]::CurrentUser.OpenSubKey('Environment', $true)
try {
    $old = $key.GetValue('Path', $null, [Microsoft.Win32.RegistryValueOptions]::DoNotExpandEnvironmentNames)
    $kind = if ($null -eq $old) { [Microsoft.Win32.RegistryValueKind]::ExpandString } else { $key.GetValueKind('Path') }
    $entries = [Environment]::ExpandEnvironmentVariables([string]$old).Split(';').TrimEnd('\')
    if ($entries -notcontains $bin) {
        $separator = if ($old -and -not $old.EndsWith(';')) { ';' } else { '' }
        $key.SetValue('Path', "$old$separator$bin", $kind)
    }
} finally {
    $key.Dispose()
}
if ($env:Path.Split(';') -notcontains $bin) { $env:Path += ";$bin" }

if (-not ('GgrabEnvironment' -as [type])) {
    Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public static class GgrabEnvironment {
    [DllImport("user32.dll", CharSet=CharSet.Unicode)]
    public static extern IntPtr SendMessageTimeout(IntPtr hwnd, uint msg, UIntPtr wParam,
        string lParam, uint flags, uint timeout, out UIntPtr result);
}
'@
}
$result = [UIntPtr]::Zero
# Notify Explorer of WM_SETTINGCHANGE so new terminals receive the updated PATH.
[void][GgrabEnvironment]::SendMessageTimeout([IntPtr]0xffff, 0x1a, [UIntPtr]::Zero, 'Environment', 2, 2000, [ref]$result)
Write-Output "User PATH includes $bin"
