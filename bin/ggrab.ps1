$launcher = Join-Path $PSScriptRoot '..\ggrab.ps1'
if ($MyInvocation.ExpectingInput) {
    $input | & $launcher @args
} else {
    & $launcher @args
}
exit $LASTEXITCODE
