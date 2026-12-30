function Test-Endpoint {
    param(
        [string]$Name,
        [string]$Url,
        [string]$Method = "GET",
        [string]$Body = $null
    )

    Write-Host "Testing: $Name"
    try {
        if ($Body) {
            $response = Invoke-RestMethod -Uri $Url -Method $Method -Body $Body -ContentType "application/json" -ErrorAction Stop
        } else {
            $response = Invoke-RestMethod -Uri $Url -Method $Method -ErrorAction Stop
        }
        Write-Host "[PASS] $Name" -ForegroundColor Green
        $response | ConvertTo-Json -Depth 3
    } catch {
        Write-Host "[FAIL] $Name - $($_.Exception.Message)" -ForegroundColor Red
    }
    Write-Host ""
}

Test-Endpoint -Name "Eureka apps" -Url "http://localhost:8761/eureka/apps" -Method GET

Test-Endpoint -Name "Create Wallet 1 (1000 USD)" `
    -Url "http://localhost:8081/api/wallets?userId=00000000-0000-0000-0000-000000000001&initialBalance=1000&currency=USD" `
    -Method POST

Test-Endpoint -Name "Create Wallet 2 (500 USD)" `
    -Url "http://localhost:8081/api/wallets?userId=00000000-0000-0000-0000-000000000002&initialBalance=500&currency=USD" `
    -Method POST

Test-Endpoint -Name "Get Wallet 1" `
    -Url "http://localhost:8081/api/wallets/00000000-0000-0000-0000-000000000001"

Test-Endpoint -Name "Get Wallet 2" `
    -Url "http://localhost:8081/api/wallets/00000000-0000-0000-0000-000000000002"

$transferBody = @{
    senderId = "00000000-0000-0000-0000-000000000001"
    receiverId = "00000000-0000-0000-0000-000000000002"
    amount = 100.00
    clientTransactionId = ([guid]::NewGuid().ToString())
} | ConvertTo-Json

Test-Endpoint -Name "Transfer 100 USD from Wallet 1 to Wallet 2" `
    -Url "http://localhost:8082/api/payments/transfer" `
    -Method POST `
    -Body $transferBody

Test-Endpoint -Name "Get Updated Wallet 1" `
    -Url "http://localhost:8081/api/wallets/00000000-0000-0000-0000-000000000001"

Test-Endpoint -Name "Get Updated Wallet 2" `
    -Url "http://localhost:8081/api/wallets/00000000-0000-0000-0000-000000000002"
