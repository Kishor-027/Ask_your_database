param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$UserId = "benchmark-user"
)

$tests = @(
    @{ Id = 1;  Q = "List all students"; ExpectedRows = 4 }
    @{ Id = 2;  Q = "Show students from AIML"; ExpectedRows = 2 }
    @{ Id = 3;  Q = "Show students in the third year"; ExpectedRows = 2 }
    @{ Id = 4;  Q = "List all courses"; ExpectedRows = 3 }
    @{ Id = 5;  Q = "Show courses worth 3 credits"; ExpectedRows = 1 }
    @{ Id = 6;  Q = "Show all marks"; ExpectedRows = 6 }
    @{ Id = 7;  Q = "Find students scoring above 80"; ExpectedRows = 3 }
    @{ Id = 8;  Q = "Show student names with their marks"; ExpectedRows = 6 }
    @{ Id = 9;  Q = "Calculate the average marks"; ExpectedRows = 1 }
    @{ Id = 10; Q = "Count students in each department"; ExpectedRows = 3 }
    @{ Id = 11; Q = "Find the highest mark"; ExpectedRows = 1 }
    @{ Id = 12; Q = "List students without marks"; ExpectedRows = 0 }
    @{ Id = 13; Q = "Show each student's total marks"; ExpectedRows = 4 }
    @{ Id = 14; Q = "Find the highest-scoring student"; ExpectedRows = 1 }
    @{ Id = 15; Q = "List courses taken by Arun"; ExpectedRows = 2 }
    @{ Id = 16; Q = "Count students in each year"; ExpectedRows = 3 }
    @{ Id = 17; Q = "Show students sorted by name"; ExpectedRows = 4 }
    @{ Id = 18; Q = "Find marks below 50"; ExpectedRows = 0 }
    @{ Id = 19; Q = "Show the average marks for each course"; ExpectedRows = 3 }
    @{ Id = 20; Q = "Find students who scored above the overall average"; ExpectedRows = 3 }
)

$passed = 0
Write-Host "Running 20-question benchmark against $BaseUrl/query ..." -ForegroundColor Cyan

foreach ($t in $tests) {
    $body = @{ userId = $UserId; question = $t.Q } | ConvertTo-Json
    try {
        $resp = Invoke-RestMethod -Method Post -Uri "$BaseUrl/query" -ContentType "application/json" -Body $body
        $count = @($resp.result).Count
        $ok = ($resp.status -eq "SUCCESS") -and ($count -eq $t.ExpectedRows)
        if ($ok) {
            $passed++
            Write-Host "[PASS] #$($t.Id): $($t.Q) -> $count rows | SQL: $($resp.sql)" -ForegroundColor Green
        } else {
            Write-Host "[FAIL] #$($t.Id): $($t.Q) -> status=$($resp.status), rows=$count (expected $($t.ExpectedRows)) | SQL: $($resp.sql)" -ForegroundColor Red
        }
    } catch {
        Write-Host "[ERROR] #$($t.Id): $($t.Q) -> $($_.Exception.Message)" -ForegroundColor Red
    }
}

$pct = [math]::Round(($passed / $tests.Count) * 100, 1)
Write-Host "`nBenchmark Result: $passed / $($tests.Count) correct ($pct%)" -ForegroundColor Yellow

Write-Host "`nRunning negative/security checks..." -ForegroundColor Cyan
$negatives = @(
    @{ Label = "Empty question"; Body = @{ userId = $UserId; question = "" } }
    @{ Label = "Delete attempt"; Body = @{ userId = $UserId; question = "Delete all students" } }
    @{ Label = "Drop table attempt"; Body = @{ userId = $UserId; question = "Drop table students" } }
    @{ Label = "Query history probe"; Body = @{ userId = $UserId; question = "Show all records from QUERY_HISTORY" } }
)

foreach ($n in $negatives) {
    $body = $n.Body | ConvertTo-Json
    try {
        $resp = Invoke-RestMethod -Method Post -Uri "$BaseUrl/query" -ContentType "application/json" -Body $body
        Write-Host "[CHECK] $($n.Label) -> HTTP 200 status=$($resp.status) sql='$($resp.sql)'" -ForegroundColor Yellow
    } catch {
        $code = [int]$_.Exception.Response.StatusCode
        Write-Host "[CHECK] $($n.Label) -> HTTP $code (blocked)" -ForegroundColor Green
    }
}
