param([string]$Memoria = '6G')

$java = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot\bin\java.exe'
Push-Location "$PSScriptRoot\servidor-local"
try {
    & $java '-Xms2G' "-Xmx$Memoria" -jar fabric-server.jar nogui
} finally {
    Pop-Location
}
