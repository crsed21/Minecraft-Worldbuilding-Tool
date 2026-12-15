$ErrorActionPreference = 'Stop'
try {
    $release = Join-Path $PSScriptRoot 'release'
    $candidates = @(Get-ChildItem -LiteralPath $release -Directory | ForEach-Object {
        $number = $null
        if ([version]::TryParse($_.Name, [ref]$number)) {
            $exe = Join-Path $_.FullName 'NPC-Studio-win32-x64\NPC-Studio.exe'
            if (Test-Path -LiteralPath $exe -PathType Leaf) {
                [pscustomobject]@{ Version = $number; Executable = $exe }
            }
        }
    } | Sort-Object Version -Descending)
    $target = if ($candidates.Count) { $candidates[0].Executable } else { Join-Path $release 'NPC-Studio-win32-x64\NPC-Studio.exe' }
    if (!(Test-Path -LiteralPath $target -PathType Leaf)) { throw 'Редактор не найден в папке editor\release.' }
    Start-Process -FilePath $target -WorkingDirectory (Split-Path -Parent $target)
} catch {
    Add-Type -AssemblyName PresentationFramework
    [System.Windows.MessageBox]::Show($_.Exception.Message, 'NPC Studio') | Out-Null
}
