param([Parameter(Mandatory)][string]$OutputDirectory)
$ErrorActionPreference='Stop'
$compiler=Join-Path $env:windir 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
$destination=(New-Item -ItemType Directory -Force $OutputDirectory).FullName
$parts=Join-Path $PSScriptRoot 'Bilesenler'
$deps=foreach($name in @('RemoteViewing.dll','RemoteViewing.Windows.Forms.dll','WindowsInput.dll')){
  $path=Join-Path $parts $name
  "/r:$path"
  "/resource:$path,$name"
}
$sources=(Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.cs').FullName
& $compiler /nologo "/win32icon:$PSScriptRoot/Swotayle.ico" "/resource:$PSScriptRoot/Swotayle-Logo.png,Swotayle.Logo" "/win32manifest:$PSScriptRoot/Swotayle.manifest" /target:winexe /optimize+ /main:Entry "/out:$destination/Swotayle-Windows.exe" /r:System.Drawing.dll /r:System.Windows.Forms.dll /r:System.Security.dll /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll @deps @sources
if($LASTEXITCODE -ne 0){throw 'Windows derlemesi başarısız.'}
