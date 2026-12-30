param($Tools="$env:ANDROID_HOME\build-tools\36.0.0",$Platform="$env:ANDROID_HOME\platforms\android-36",$Work="$env:LOCALAPPDATA\CarbonRounds\Build",[ValidatePattern('^$|^[0-9a-fA-F]{64}$')][string]$ExpectedSignerSha256='')
$ErrorActionPreference="Stop"
function Invoke-Checked {
    param([string]$program,[string[]]$arguments)
    & $program @arguments
    if($LASTEXITCODE -ne 0){throw "$program failed ($LASTEXITCODE)"}
}
Set-Location $PSScriptRoot
$manifest=[xml](Get-Content -LiteralPath "$PSScriptRoot\AndroidManifest.xml" -Encoding UTF8 -Raw)
$versionName=$manifest.DocumentElement.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
if($versionName -notmatch '^\d+\.\d+\.\d+$'){throw 'Invalid versionName in AndroidManifest.xml'}
$key=Join-Path $Work 'rounds.p12'
$passwordFile=Join-Path $Work 'password'
if($ExpectedSignerSha256 -and (!(Test-Path -LiteralPath $key -PathType Leaf) -or !(Test-Path -LiteralPath $passwordFile -PathType Leaf))){
    throw 'Release signing identity unavailable; refusing to generate replacement key'
}
$outputDir=Join-Path $PSScriptRoot 'out' 
New-Item -Path $outputDir -ItemType Directory -Force|Out-Null
$destination=Join-Path $outputDir "CarbonRounds-$versionName.apk" 
$jar="$Platform\android.jar"
$buildID=[guid]::NewGuid().ToString()
$b=Join-Path $Work $buildID
New-Item -ItemType Directory -Force -Path "$b\classes","$b\dex","$b\gen"|Out-Null
try {
Invoke-Checked "$Tools\aapt2.exe" @('compile','--dir','res','-o',"$b\res.zip")
Invoke-Checked "$Tools\aapt2.exe" @('link','-A','assets','-I',$jar,'--manifest','AndroidManifest.xml','--java',"$b\gen",'-o',"$b\raw.apk","$b\res.zip")
$src=(Get-ChildItem src,"$b\gen" -Recurse -Filter *.java).FullName
Invoke-Checked javac (@('-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-bootclasspath',"$jar;$Tools\core-lambda-stubs.jar",'-d',"$b\classes")+$src)
$classes=(Get-ChildItem "$b\classes" -Recurse -Filter *.class).FullName
Invoke-Checked java (@('-cp',"$Tools\lib\d8.jar",'com.android.tools.r8.D8','--release','--min-api','28','--lib',$jar,'--output',"$b\dex")+$classes)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$apk=[IO.Compression.ZipFile]::Open("$b\raw.apk",'Update')
try {[IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apk,"$b\dex\classes.dex","classes.dex")|Out-Null} finally {$apk.Dispose()}
Invoke-Checked "$Tools\zipalign.exe" @('-f','4',"$b\raw.apk","$b\aligned.apk")
if(!(Test-Path -LiteralPath $key -PathType Leaf)){
    if($ExpectedSignerSha256){throw 'Release signing identity unavailable; refusing to generate replacement key'}
    $rng=[Security.Cryptography.RandomNumberGenerator]::Create()
    $bytes=New-Object byte[] 32
    $rng.GetBytes($bytes)
    [Convert]::ToBase64String($bytes)|Set-Content "$Work\password" -Encoding ascii
    Invoke-Checked keytool @('-genkeypair','-alias','carbon','-keystore',$key,'-storetype','PKCS12','-storepass:file',"$Work\password",'-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=Carbon Rounds')
}
 $release="$b\signed.apk"
Invoke-Checked java @('-jar',"$Tools\lib\apksigner.jar",'sign','--ks',$key,'--ks-pass',"file:$Work\password",'--v4-signing-enabled','false','--out',$release,"$b\aligned.apk")
$verify=@(& java '-jar' "$Tools\lib\apksigner.jar" 'verify' '--verbose' '--print-certs' $release)
if($LASTEXITCODE -ne 0){throw 'apksigner verify failed'}
$verify|Write-Output
if($ExpectedSignerSha256){
    $certs=@(foreach($line in $verify){if($line -match '(?i)^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-f]{64})\s*$'){$Matches[1]}})
    if($certs.Count -ne 1 -or $certs[0] -ine $ExpectedSignerSha256){throw 'Release APK signer mismatch'}
}
Invoke-Checked "$Tools\zipalign.exe" @('-c','4',$release)
Invoke-Checked "$Tools\aapt.exe" @('dump','badging',$release)

$pending=Join-Path $outputDir (".candidate-"+$buildID+".apk")
Copy-Item -LiteralPath $release -Destination $pending
Move-Item -LiteralPath $pending -Destination $destination -Force
Write-Output "Verified APK: $destination"
} finally {
    $base=(Resolve-Path -LiteralPath $Work -ErrorAction SilentlyContinue).Path
    $resolved=(Resolve-Path -LiteralPath $b -ErrorAction SilentlyContinue).Path
    if($base -and $resolved -and (Split-Path -Leaf $resolved) -eq $buildID -and
       $resolved.StartsWith($base.TrimEnd('\')+'\',[StringComparison]::OrdinalIgnoreCase)){
        Remove-Item -LiteralPath $resolved -Recurse -Force -ErrorAction SilentlyContinue
    }
}
