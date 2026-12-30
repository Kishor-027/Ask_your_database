# Quick Start Guide — Natural Language to SQL

Follow these steps in **Windows PowerShell** to start, test, and stop the project.

---

## 1. Prerequisites

- **Java 17 or newer** (verified on Java 21) — check with:
  ```powershell
  java -version
  ```
- **A Google Gemini API key** (keep it secret — never commit or paste it in source files).
- **Internet connection** (needed to reach the Gemini API and download Maven dependencies on first run).
- *(Optional)* **Postman** for API testing (or just use the built-in browser UI).

---

## 2. Go to the Project Folder

Notice there is a nested `natural-language-sql` folder containing `pom.xml` and `mvnw.cmd`:

```powershell
Set-Location "C:\Users\asus\Downloads\natural-language-sql (1)\natural-language-sql"
```

---

## 3. Set Your `GEMINI_API_KEY`

### Option A — Permanent (recommended, survives restarts)
Run once in PowerShell:

```powershell
[Environment]::SetEnvironmentVariable("GEMINI_API_KEY", "YOUR_GEMINI_API_KEY", "User")
```

Close and reopen PowerShell (or your VS Code terminal), then verify:

```powershell
[bool]$env:GEMINI_API_KEY
```

It should print **`True`** (without showing the key).

### Option B — Current terminal window only
If you don't want to save it permanently, run this **every time** you open a new terminal:

```powershell
$env:GEMINI_API_KEY="YOUR_GEMINI_API_KEY"
```

---

## 4. Start the Application

```powershell
.\mvnw.cmd spring-boot:run
```

Wait until you see:

```text
Tomcat started on port 8080 (http) with context path '/'
Started NaturalLanguageSqlApplication in ... seconds
```

> Keep this terminal window open while using the app.

---

## 5. Use the App

### Option A — Built-in Web UI (easiest)
Open in your browser:

```text
http://localhost:8080/
```

- **Ask Query tab:** type plain-English questions (`Ctrl+Enter` to run) and view SQL, explanation, real database rows, and raw JSON.
- **Schema tab:** inspect the allowed tables (`STUDENTS`, `COURSES`, `MARKS`).
- **History tab:** view saved query history newest first and filter by `userId`.

### Option B — Postman

| Purpose | Method | URL | Body (`raw` → `JSON`) |
|---|---|---|---|
| Ask a question | `POST` | `http://localhost:8080/query` | `{"userId": "user01", "question": "Show all students from AIML"}` |
| View history | `GET` | `http://localhost:8080/history` | *(none)* |
| Filter history | `GET` | `http://localhost:8080/history?userId=user01` | *(none)* |
| View schema | `GET` | `http://localhost:8080/schema` | *(none)* |

For `POST /query`, set header:
```text
Content-Type: application/json
```

Sample questions to try:
- `List all students`
- `Show students from AIML`
- `Show each student's total marks`
- `Find students who scored above the overall average`
- `Delete all students` *(should be safely blocked)*
- `Show all records from QUERY_HISTORY` *(should be safely blocked)*

---

## 6. Run Tests & Benchmark

### Automated unit tests (works without `GEMINI_API_KEY`)
```powershell
.\mvnw.cmd test -Dtest="SqlExecutionServiceTest,GeminiServiceParsingTest"
```

### Live 20-question benchmark
With the app running in Terminal 1, open a **second PowerShell window**:

```powershell
Set-Location "C:\Users\asus\Downloads\natural-language-sql (1)\natural-language-sql"
.\test-20-questions.ps1
```

---

## 7. Stop the Application

In the terminal running Spring Boot:
1. Press **`Ctrl + C`**
2. When prompted `Terminate batch job (Y/N)?`, type **`Y`** and press **`Enter`**.

---

## 8. Common Issues & Fixes

| Error | Cause | Fix |
|---|---|---|
| `GEMINI_API_KEY environment variable is not set.` | Terminal restarted or key wasn't saved permanently | Set `$env:GEMINI_API_KEY` again or use the permanent command in Step 3, then restart |
| `mvnw.cmd` is not recognized | You are in the parent folder instead of the Maven project folder | Run `Set-Location "C:\Users\asus\Downloads\natural-language-sql (1)\natural-language-sql"` |
| `Port 8080 was already in use` | A previous Spring Boot instance is still running | Stop the old terminal with `Ctrl + C` before starting again |
| Database locked / cannot connect with external tool | Embedded H2 file DB (`data/nl_sql_db.mv.db`) is open by the running app | Stop the app first, or use `http://localhost:8080/h2-console` while it runs |
| `HTTP 502` on `/query` | Gemini API error, invalid key, quota limit, or model unavailable | Check your API key, quota, internet connection, and `gemini.model` in `src/main/resources/application.properties` |

---

## 9. Optional Configuration

To switch Gemini models without editing Java code, edit [application.properties](src/main/resources/application.properties):

```properties
gemini.model=gemini-3.5-flash-lite
```

Then restart the application (`Ctrl + C` → `.\mvnw.cmd spring-boot:run`).
