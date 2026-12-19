$jar = Join-Path $PSScriptRoot 'target\ggrab.jar'
if (-not (Test-Path -LiteralPath $jar)) {
    Write-Error 'Run setup.cmd first.'
    exit 1
}
$java = 'java.exe'
foreach ($homeDir in @("$env:ProgramFiles\Java\jdk-21", $env:JAVA_HOME)) {
    if ($homeDir -and (Test-Path -LiteralPath "$homeDir\bin\java.exe")) {
        $java = "$homeDir\bin\java.exe"
    }
}
if ($args.Count -eq 0) { $args = @('--help') }
if ($MyInvocation.ExpectingInput) {
    $OutputEncoding = [System.Text.UTF8Encoding]::new($false)
    $input | & $java -jar $jar @args
} else {
    & $java -jar $jar @args
}
exit $LASTEXITCODE
