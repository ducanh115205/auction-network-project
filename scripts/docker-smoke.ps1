param(
    [string]$ServerHost = 'localhost',
    [int]$TcpPort = 5000,
    [int]$ClientPort = 5173
)

$ErrorActionPreference = 'Stop'

function Read-Exactly($Stream, [int]$Count) {
    $buffer = New-Object byte[] $Count
    $offset = 0
    while ($offset -lt $Count) {
        $received = $Stream.Read($buffer, $offset, $Count - $offset)
        if ($received -eq 0) { throw 'Unexpected TCP EOF' }
        $offset += $received
    }
    return ,$buffer
}

$webUrl = 'http://{0}:{1}' -f $ServerHost, $ClientPort
$response = Invoke-WebRequest -UseBasicParsing -Uri "$webUrl/" -TimeoutSec 10
if ($response.StatusCode -ne 200 -or $response.Content -notmatch 'id="root"') {
    throw 'React index was not served'
}
Write-Output 'PASS: React/Nginx HTTP'

try {
    Invoke-WebRequest -UseBasicParsing -Uri "$webUrl/api/auctions" -TimeoutSec 10 | Out-Null
    throw 'Protected API unexpectedly accepted an unauthenticated request'
} catch {
    if ($null -eq $_.Exception.Response -or [int]$_.Exception.Response.StatusCode -ne 401) { throw }
}
Write-Output 'PASS: REST proxy reaches protected backend (401)'

$tcp = New-Object System.Net.Sockets.TcpClient
try {
    $tcp.Connect($ServerHost, $TcpPort)
    $stream = $tcp.GetStream()
    $stream.ReadTimeout = 5000
    $stream.WriteTimeout = 5000
    $payload = [Text.Encoding]::UTF8.GetBytes('{"type":"REQUEST","requestId":"docker-smoke-tcp","command":"PING","payload":{}}')
    $prefix = [BitConverter]::GetBytes([int]$payload.Length)
    if ([BitConverter]::IsLittleEndian) { [Array]::Reverse($prefix) }
    $stream.Write($prefix, 0, 4)
    $stream.Write($payload, 0, $payload.Length)
    $replyPrefix = Read-Exactly $stream 4
    if ([BitConverter]::IsLittleEndian) { [Array]::Reverse($replyPrefix) }
    $length = [BitConverter]::ToInt32($replyPrefix, 0)
    if ($length -lt 1 -or $length -gt 65536) { throw 'Invalid response frame length' }
    $replyBytes = Read-Exactly $stream $length
    $reply = [Text.Encoding]::UTF8.GetString($replyBytes) | ConvertFrom-Json
    if ($reply.requestId -ne 'docker-smoke-tcp' -or $reply.status -ne 'OK' -or $reply.payload.message -ne 'PONG') {
        throw 'Unexpected TCP PING response'
    }
} finally {
    $tcp.Dispose()
}
Write-Output 'PASS: published TCP port, length-prefixed PING/PONG'

$ws = New-Object System.Net.WebSockets.ClientWebSocket
$cancel = New-Object System.Threading.CancellationTokenSource
$cancel.CancelAfter(10000)
try {
    $ws.Options.SetRequestHeader('Origin', $webUrl)
    $wsUrl = 'ws://{0}:{1}/ws/auction' -f $ServerHost, $ClientPort
    $ws.ConnectAsync([Uri]$wsUrl, $cancel.Token).GetAwaiter().GetResult() | Out-Null
    $bytes = [Text.Encoding]::UTF8.GetBytes('{"type":"REQUEST","requestId":"docker-smoke-ws","command":"PING","payload":{}}')
    $ws.SendAsync([ArraySegment[byte]]::new($bytes), [Net.WebSockets.WebSocketMessageType]::Text,
        $true, $cancel.Token).GetAwaiter().GetResult() | Out-Null
    $buffer = New-Object byte[] 4096
    $body = New-Object IO.MemoryStream
    try {
        do {
            $part = $ws.ReceiveAsync([ArraySegment[byte]]::new($buffer), $cancel.Token).GetAwaiter().GetResult()
            if ($part.MessageType -ne [Net.WebSockets.WebSocketMessageType]::Text) { throw 'Unexpected WebSocket close/binary message' }
            $body.Write($buffer, 0, $part.Count)
        } while (-not $part.EndOfMessage)
        $reply = [Text.Encoding]::UTF8.GetString($body.ToArray()) | ConvertFrom-Json
        if ($reply.requestId -ne 'docker-smoke-ws' -or $reply.status -ne 'OK' -or $reply.payload.message -ne 'PONG') {
            throw 'Unexpected Gateway PING response'
        }
    } finally {
        $body.Dispose()
    }
    $ws.CloseAsync([Net.WebSockets.WebSocketCloseStatus]::NormalClosure, 'Smoke complete', $cancel.Token).GetAwaiter().GetResult() | Out-Null
} finally {
    $ws.Dispose()
    $cancel.Dispose()
}
Write-Output 'PASS: Nginx WebSocket -> Gateway -> TCP Server -> PONG'
