$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$inventory = Get-Content "$root/docs/SBOM.cdx.json" -Raw | ConvertFrom-Json
$assemblies = Get-ChildItem "$root/windows/source/Bilesenler" -File -Filter '*.dll'
if (@($assemblies).Count -ne 3) { throw 'Unexpected DLL count' }
foreach ($assembly in $assemblies) {
    $component = $inventory.components | Where-Object name -EQ $assembly.BaseName
    $expected = $component.hashes | Where-Object alg -EQ 'SHA-256'
    if (!$expected -or (Get-FileHash $assembly.FullName).Hash -ne $expected.content) {
        throw "DLL integrity check failed: $($assembly.Name)"
    }
}
$patterns = '-----BEGIN (RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|C:[\\/]Users[\\/][^\\/\s]+'
$roots = 'android','windows','docs','.github' | ForEach-Object { Join-Path $root $_ }
$files = Get-ChildItem -LiteralPath $roots -Recurse -File
foreach ($file in $files) {
    if ($file.Extension -in '.jks','.pfx','.p12','.keystore','.key') { throw "Key file: $($file.Name)" }
    if ($file.Extension -in '.java','.cs','.js','.json','.xml','.ps1','.md','.yml') {
        if (Select-String -LiteralPath $file.FullName -Pattern $patterns -Quiet) {
            throw "Sensitive pattern in $($file.Name)"
        }
    }
}
