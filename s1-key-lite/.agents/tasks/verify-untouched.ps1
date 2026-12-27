Set-Location 'd:\Ola s1 pro key\s1-key-lite'
$t = 'd:\Ola s1 pro key\s1-key-lite\.agents\tasks'
Get-ChildItem 'd:\Ola s1 pro key\s1-key' -Recurse -File |
  Where-Object { $_.FullName -notmatch '\\(build|\.gradle|\.kotlin)\\' } |
  ForEach-Object { "{0} {1} {2}" -f $_.FullName, $_.Length, $_.LastWriteTimeUtc.Ticks } |
  Set-Content "$t\s1-key-snapshot-after.txt"
$c = Compare-Object (Get-Content "$t\s1-key-snapshot-before.txt") (Get-Content "$t\s1-key-snapshot-after.txt")
$apk = Get-Item 'app\build\outputs\apk\debug\app-debug.apk'
@(
  "SNAPSHOT_LINES=$((Get-Content "$t\s1-key-snapshot-after.txt").Count)",
  "DIFFS=$(@($c).Count)",
  "APK_BYTES=$($apk.Length) APK_TIME=$($apk.LastWriteTime.ToString('o'))"
) + ($c | ForEach-Object { "$($_.SideIndicator) $($_.InputObject)" }) | Set-Content "$t\verify-untouched.txt"
