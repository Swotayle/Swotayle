param(
  [Parameter(Mandatory)][string]$BuildTools,
  [Parameter(Mandatory)][string]$AndroidJar,
  [Parameter(Mandatory)][string]$Jdk,
  [Parameter(Mandatory)][string]$OutputDirectory
)
$ErrorActionPreference = 'Stop'
$a = $PSScriptRoot
$b = (Resolve-Path $BuildTools).Path
$j = (Resolve-Path $AndroidJar).Path
$jdk = (Resolve-Path $Jdk).Path
$o = (New-Item -ItemType Directory -Force $OutputDirectory).FullName
$r = (New-Item -ItemType Directory (Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString()))).FullName
$c = (New-Item -ItemType Directory "$r/classes").FullName
function Check {if($LASTEXITCODE -ne 0){throw "Komut başarısız: $LASTEXITCODE"}}
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -classpath $j -d $c "$a\Home.java" "$a\Desk.java" "$a\NativeRfb.java" "$a\LiveAvc.java"
Check
$classes=@(Get-ChildItem $c -Filter *.class -Recurse|ForEach-Object FullName)
& "$jdk\bin\java.exe" -cp "$b\lib\d8.jar" com.android.tools.r8.D8 --lib $j --min-api 26 --output "$r\dex.zip" @classes
Check
& "$b\aapt2.exe" compile --dir "$a\res" -o "$r\res.zip"
Check
& "$b\aapt2.exe" link -I $j --manifest "$a\AndroidManifest.xml" -o "$r\base.apk" "$r\res.zip"
Check
Add-Type -AssemblyName System.IO.Compression.FileSystem
$src=[IO.Compression.ZipFile]::OpenRead("$r\dex.zip");$dst=[IO.Compression.ZipFile]::Open("$r\base.apk",[IO.Compression.ZipArchiveMode]::Update)
try{
foreach($e in $src.Entries){$in=$e.Open();$out=$dst.CreateEntry($e.Name).Open();try{$in.CopyTo($out)}finally{$in.Dispose();$out.Dispose()}}
$assets="$a\assets\"
foreach($file in Get-ChildItem $assets -File -Recurse){
 $name='assets/'+$file.FullName.Substring($assets.Length).Replace('\','/')
 [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($dst,$file.FullName,$name)|Out-Null
}
}finally{$src.Dispose();$dst.Dispose()}
& "$b\zipalign.exe" -f 4 "$r\base.apk" "$r\aligned.apk"
Check
Copy-Item "$r/aligned.apk" "$o/Swotayle-Unsigned.apk"
