# Verify signed local test packages, then scan decompressed entries. Never print matched text.
param([Parameter(Mandatory)][string]$Apk, [string]$Sdk=$env:ANDROID_HOME,
      [hashtable]$ExtraPatterns=@{})
$ErrorActionPreference='Stop'
$tools=Join-Path $Sdk 'build-tools/35.0.0'
& "$tools/apksigner.bat" verify $Apk
if ($LASTEXITCODE) { throw 'Signature verification failed' }
& "$tools/zipalign.exe" -c 4 $Apk
if ($LASTEXITCODE) { throw 'Alignment verification failed' }
$rules=@{
  'legacy signer'='paymentTokensFromAccount|CARD_SECRET|MEMBER_KEY|PAYMENT_IV|AES/CBC/PKCS5Padding|syncPaymentLinks'
  'embedded personal link'='light\.action\?[^\x00\s"]{1,160}username=[A-Za-z0-9%+/=]{16,}'
}
foreach($k in $ExtraPatterns.Keys){ $rules[$k]=$ExtraPatterns[$k] }
$zip=[System.IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Apk).Path)
$issues=0
$dex=0
try {
  foreach($entry in $zip.Entries){
    if ($entry.Name -match '^classes[0-9]*\.dex$') { $dex++ }
    $stream=$entry.Open()
    $ms=[System.IO.MemoryStream]::new()
    try {
      $stream.CopyTo($ms)
      $raw=[Text.Encoding]::Latin1.GetString($ms.ToArray())
      foreach($rule in $rules.Keys) {
        if ($raw -cmatch $rules[$rule]) {
          Write-Output "$($entry.FullName) [$rule]"
          $issues++
        }
      }
    } finally { $stream.Dispose(); $ms.Dispose() }
  }
  Write-Output "entries=$($zip.Entries.Count) dex=$dex findings=$issues"
} finally { $zip.Dispose() }
if (!$dex -or $issues) { throw 'Package inspection failed' }
(Get-FileHash -LiteralPath $Apk).Hash
