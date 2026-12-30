$ErrorActionPreference='Stop'
$missing=Join-Path $env:TEMP ('rounds-missing-sign-'+[guid]::NewGuid().ToString('N'))
try {
    & "$PSScriptRoot\..\build.ps1" -Tools 'not-a-tool' -Platform 'not-a-platform' -Work $missing -ExpectedSignerSha256 'cc25a4c0b28e54c3dce06fb74baba7e1cd48795b87fcff2aee393c20b5739560'
    throw 'Expected release signer guard to reject missing identity'
} catch {
    if($_.Exception.Message -notmatch 'Release signing identity unavailable'){throw}
}
if(Test-Path -LiteralPath $missing){throw 'Release guard created a replacement key directory'}
Write-Output 'PASS missing release identity rejected before build'
