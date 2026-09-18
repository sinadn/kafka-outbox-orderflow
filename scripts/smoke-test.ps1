param(
    [string]$OrderUrl = 'http://localhost:8081',
    [string]$NotificationUrl = 'http://localhost:8082',
    [string]$MailpitUrl = 'http://localhost:8025'
)
$ErrorActionPreference = 'Stop'

function Wait-Until([scriptblock]$Check, [string]$Description) {
    $deadline = (Get-Date).AddSeconds(120)
    do {
        try {
            $result = & $Check
            if ($result) { return $result }
        } catch {
            # Startup and eventual consistency may temporarily return errors.
        }
        Start-Sleep -Seconds 1
    } while ((Get-Date) -lt $deadline)
    throw "Timed out: $Description"
}

Wait-Until { (Invoke-RestMethod "$OrderUrl/actuator/health" -TimeoutSec 5).status -eq 'UP' } 'order health' | Out-Null
Wait-Until { (Invoke-RestMethod "$NotificationUrl/actuator/health" -TimeoutSec 5).status -eq 'UP' } 'notification health' | Out-Null

$recipient = "smoke-$([guid]::NewGuid().ToString('N'))@example.com"
$body = @{
    customerEmail = $recipient
    productName = 'Clean Code'
    quantity = 2
    unitPrice = 25.50
    currency = 'USD'
} | ConvertTo-Json
$order = Invoke-RestMethod "$OrderUrl/api/orders" -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 10
if ($order.totalAmount -ne 51.00) { throw 'Incorrect order total' }

$notification = Wait-Until {
    $email = Invoke-RestMethod "$NotificationUrl/api/notifications/by-order/$($order.id)" -TimeoutSec 5
    if ($email.status -eq 'SENT') { $email }
} 'notification SENT'

$message = Wait-Until {
    $search = [uri]::EscapeDataString("to:$recipient")
    $inbox = Invoke-RestMethod "$MailpitUrl/api/v1/search?query=$search" -TimeoutSec 5
    $inbox.messages | Where-Object { $_.Subject -eq "Order confirmation - $($order.id)" } | Select-Object -First 1
} 'email received by Mailpit'

$content = Invoke-RestMethod "$MailpitUrl/api/v1/message/$($message.ID)" -TimeoutSec 5
if ($content.Text -notmatch [regex]::Escape($order.id) -or $content.Text -notmatch '51.00 USD') {
    throw 'Email does not contain the expected order details'
}
Write-Output "PASS: order $($order.id) -> Kafka -> notification $($notification.id) -> Mailpit"
