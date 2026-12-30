& "$PSScriptRoot\mvnw.cmd" clean package -B -DskipTests
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}
Write-Host "Build succeeded. Run 'docker compose up -d --build' to start the stack."
