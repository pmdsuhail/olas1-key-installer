Set-Location 'd:\Ola s1 pro key\s1-key-lite'
$log = 'd:\Ola s1 pro key\s1-key-lite\.agents\tasks\build.log'
"START $(Get-Date -Format o)" | Set-Content $log
& .\gradlew.bat testDebugUnitTest assembleDebug --console=plain *>> $log
"EXIT=$LASTEXITCODE END $(Get-Date -Format o)" | Add-Content $log
