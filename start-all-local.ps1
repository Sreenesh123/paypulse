if (-not $env:DB_PASSWORD) {
    Write-Warning "DB_PASSWORD is not set; wallet-service and payment-service will use an empty password."
}

$root = $PSScriptRoot
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root'; .\mvnw.cmd -pl eureka-server spring-boot:run"
Start-Sleep -Seconds 15

Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root'; .\mvnw.cmd -pl wallet-service spring-boot:run"
Start-Sleep -Seconds 15

Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$root'; .\mvnw.cmd -pl payment-service spring-boot:run"

Write-Host "Started Eureka (8761), wallet-service (8081), and payment-service (8082)."
