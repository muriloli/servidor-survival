$javaHomeAnterior = $env:JAVA_HOME
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
try {
    & "$PSScriptRoot\gradlew.bat" @args
} finally {
    $env:JAVA_HOME = $javaHomeAnterior
}
exit $LASTEXITCODE
