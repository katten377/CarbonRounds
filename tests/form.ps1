param($Browser="C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe")
$ErrorActionPreference='Stop'
$tmp=Join-Path $env:TEMP ([guid]::NewGuid().ToString())
New-Item $tmp -ItemType Directory|Out-Null
$html=(Get-Content -Raw -Encoding utf8 "$PSScriptRoot\form.html").Replace('ACCOUNT_SCRIPT',(Get-Content -Raw -Encoding utf8 "$PSScriptRoot\..\assets\account.js"))
$css=(Get-Content -Raw -Encoding utf8 "$PSScriptRoot\..\assets\flux.css")+"`n"+(Get-Content -Raw -Encoding utf8 "$PSScriptRoot\..\assets\mobile.css")
$html=$html.Replace("THEME_SCRIPT",(Get-Content -Raw -Encoding utf8 "$PSScriptRoot\..\assets\theme.js")).Replace("CSS_LITERAL",(ConvertTo-Json -Compress -InputObject $css))
$html|Set-Content "$tmp\test.html" -Encoding utf8
$url=([Uri]"$tmp\test.html").AbsoluteUri
$p=Start-Process -FilePath $Browser -WindowStyle Hidden -ArgumentList "--headless=new --disable-background-networking --no-first-run --disable-gpu --user-data-dir=`"$tmp\profile`" --dump-dom `"$url`"" -PassThru -RedirectStandardOutput "$tmp\result.txt" -RedirectStandardError "$tmp\stderr.txt"
if(!$p.WaitForExit(30000)){throw "Timeout"}
for($i=0;$i -lt 50 -and !(Get-Item "$tmp\result.txt").Length;$i++){Start-Sleep -Milliseconds 100}
if(!(Test-Path "$tmp\result.txt") -or !(Get-Item "$tmp\result.txt").Length){
    throw "Edge did not return the DOM (exit $($p.ExitCode)). See $tmp\stderr.txt"
}
$result=[regex]::Match((Get-Content "$tmp\result.txt" -Raw),'<output>(.*?)</output>').Groups[1].Value
if(!$result.StartsWith('PASS')){Get-Content "$tmp\stderr.txt" -Tail 4;throw "DOM test: $result"}
Write-Output $result
