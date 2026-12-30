# Natural Language to SQL (Spring Boot + Gemini + H2)

A Spring Boot REST API and built-in web UI that accepts plain-English questions, uses **Google Gemini** to generate structured SQL (`{"sql", "explanation"}`), validates and executes only **read-only `SELECT` queries** against an **H2** database using a restricted read-only database user, returns real database records as JSON, and stores query history.

---

## Tech Stack

- **Java 17** (tested on JDK 21) & **Spring Boot 4.2.1**
- **Maven Wrapper** (`mvnw` / `mvnw.cmd`)
- **Google GenAI Java SDK** (`com.google.genai:google-genai:2.12.0`)
- **H2 Database** (`2.5.252`, file-based `./data/nl_sql_db`)
- **Spring Data JPA** (for `QUERY_HISTORY`) + **JDBC** (for safe dynamic query execution)
- **Built-in Web UI** (`src/main/resources/static/index.html`) + **Postman**

---

## Architecture

```mermaid
flowchart LR
    U["Browser UI or Postman"] -->|HTTP JSON| C["QueryController / SchemaController"]
    C -->|"1. Allowed schema + FKs + hints"| SS["SchemaService"]
    C -->|"2. Question + schema"| GS["GeminiService (GenAI SDK)"]
    GS -->|"{sql, explanation}"| C
    C -->|"3. Validate & execute"| SE["SqlExecutionService (NL_READONLY)"]
    SE -->|"SELECT only (max 100 rows, 5s timeout)"| H2[("H2 Database")]
    C -->|"4. Save history"| HR["QueryHistoryRepository (JPA)"]
    HR -->|"Admin DataSource"| H2
    DS["DataSeeder (idempotent)"] -->|"Seeds once if empty"| H2
```

### Security (Defense in Depth)
Generated SQL is treated as untrusted input and protected by four layers:
1. **Schema & Prompt Isolation:** Gemini only receives `STUDENTS`, `COURSES`, and `MARKS` metadata, foreign keys, and non-sensitive value hints. It never receives `QUERY_HISTORY`, user tables, or passwords.
2. **SQL Validation (`SqlExecutionService`):** Accepts a single `SELECT` statement only; strips at most one trailing `;`; rejects stacked statements, SQL comments (`--`, `/* */`), `@` variables, quoted identifiers, `WITH` CTEs, blocked keywords (`INSERT`, `UPDATE`, `DELETE`, `DROP`, `ALTER`, `CREATE`, `MERGE`, `TRUNCATE`, `GRANT`, `REVOKE`, `CALL`, `SET`, etc.), `INFORMATION_SCHEMA`, `PG_CATALOG`, `QUERY_HISTORY`, and unauthorized tables (including comma joins and subqueries).
3. **Resource Limits:** Enforces `LIMIT 100` / caps `FETCH FIRST/NEXT` to `100`, JDBC `setMaxRows(100)`, and `setQueryTimeout(5)` seconds.
4. **Database-Level Privileges:** Executes AI-generated SQL through a separate H2 user **`NL_READONLY`** created at startup with a random in-memory password, `connection.setReadOnly(true)`, and `SELECT`-only grants on `PUBLIC.STUDENTS`, `PUBLIC.COURSES`, and `PUBLIC.MARKS`.

---

## Database Schema & Seed Data

Tables are created automatically via [schema.sql](src/main/resources/schema.sql) and seeded idempotently by [DataSeeder.java](src/main/java/com/example/naturallanguagesql/config/DataSeeder.java) if empty:

- **`STUDENTS`** (`ID`, `NAME`, `DEPARTMENT`, `YEAR_OF_STUDY`) — 4 rows (`Arun`, `Priya`, `Kavin`, `Divya` across `AIML`, `CSE`, `IT`)
- **`COURSES`** (`ID`, `COURSE_NAME`, `CREDITS`) — 3 rows (`Java Programming`, `Database Systems`, `Machine Learning`)
- **`MARKS`** (`ID`, `STUDENT_ID`, `COURSE_ID`, `MARKS`) — 6 rows linking students and courses
- **`QUERY_HISTORY`** (`ID`, `USER_ID`, `QUESTION`, `SQL_QUERY`, `STATUS`, `CREATED_AT`) — stores every query attempt (`SUCCESS`, `REJECTED`, `NOT_ANSWERABLE`, `ERROR`)

> `QUERY_HISTORY` is **not** exposed by `GET /schema` and cannot be queried via `POST /query`.

---

## Project Structure

```text
src/main/
├── java/com/example/naturallanguagesql/
│   ├── NaturalLanguageSqlApplication.java
│   ├── SchemaController.java                  # GET /schema
│   ├── config/
│   │   └── DataSeeder.java                    # Idempotent startup seeding
│   ├── controller/
│   │   ├── QueryController.java               # POST /query, GET /history
│   │   ├── GeminiTestController.java          # Optional /ai-test endpoint
│   │   └── GlobalExceptionHandler.java        # Clean 400 on malformed JSON
│   ├── dto/
│   │   ├── QueryRequest.java
│   │   ├── QueryResponse.java
│   │   └── GeminiSqlResult.java               # {sql, explanation} record
│   ├── entity/
│   │   └── QueryHistory.java
│   ├── repository/
│   │   └── QueryHistoryRepository.java
│   └── service/
│       ├── GeminiService.java                 # Structured JSON + retry support
│       ├── SchemaService.java                 # Dynamic allowed schema builder
│       ├── SqlExecutionService.java           # Validation + NL_READONLY execution
│       └── SqlExecutionException.java
└── resources/
    ├── application.properties                 # H2, server port, gemini.model
    ├── schema.sql                             # Table definitions
    └── static/
        └── index.html                         # Built-in web frontend
```

---

## Setup & Running (Windows PowerShell)

### 1. Set your Gemini API key
Never hardcode your API key in source files. Set it in your PowerShell session:

```powershell
$env:GEMINI_API_KEY="YOUR_GEMINI_API_KEY"
```

Verify it is set (prints `True` without revealing the key):

```powershell
[bool]$env:GEMINI_API_KEY
```

### 2. Configure the Gemini model (optional)
In [application.properties](src/main/resources/application.properties):

```properties
gemini.model=gemini-3.5-flash-lite
```

You can change this property to any Gemini model enabled for your API account.

### 3. Run the application

```powershell
.\mvnw.cmd spring-boot:run
```

The server starts at `http://localhost:8080`.

### 4. Open the built-in Web UI
Visit `http://localhost:8080/` in your browser to use the **Ask Query**, **Schema**, and **History** tabs without needing Postman.

---

## API Reference (Postman)

### `POST /query`
Converts a plain-English question to SQL, validates it, executes it as `NL_READONLY`, saves history, and returns real rows.

- **URL:** `http://localhost:8080/query`
- **Headers:** `Content-Type: application/json`
- **Body (`raw` → `JSON`):**
  ```json
  {
    "userId": "user01",
    "question": "Show all students from AIML"
  }
  ```
- **Example Response (`200 OK`):**
  ```json
  {
    "question": "Show all students from AIML",
    "sql": "SELECT ID, NAME, DEPARTMENT, YEAR_OF_STUDY FROM STUDENTS WHERE LOWER(DEPARTMENT) = LOWER('AIML') ORDER BY ID LIMIT 100",
    "explanation": "Lists all students in the AIML department.",
    "result": [
      { "ID": 1, "NAME": "Arun", "DEPARTMENT": "AIML", "YEAR_OF_STUDY": 3 },
      { "ID": 3, "NAME": "Kavin", "DEPARTMENT": "AIML", "YEAR_OF_STUDY": 2 }
    ],
    "status": "SUCCESS"
  }
  ```
- **Status values & HTTP codes:**
  - `200 OK` — `SUCCESS` (query ran) or `NOT_ANSWERABLE` (disallowed or unanswerable question; `sql` is `""`)
  - `400 Bad Request` — `INVALID_REQUEST` (empty question, malformed JSON, or `userId` > 100 chars) or `REJECTED` (blocked SQL)
  - `422 Unprocessable Content` — `ERROR` (generated SQL failed in H2 even after 1 self-correction retry)
  - `502 Bad Gateway` — `ERROR` (Gemini API or JSON parsing failure)

### `GET /history`
Returns saved query history ordered newest first (`createdAt DESC, id DESC`).

- **All history:** `GET http://localhost:8080/history`
- **Filtered by user:** `GET http://localhost:8080/history?userId=user01`

### `GET /schema`
Returns the permitted table and column metadata (`STUDENTS`, `COURSES`, and `MARKS` only).

- **URL:** `GET http://localhost:8080/schema`

### `GET` / `POST /ai-test` *(optional debug endpoint)*
Generates structured `sql` and `explanation` from Gemini **without** executing the SQL.

- **URL:** `POST http://localhost:8080/ai-test`
- **Body:** `{"question": "List all students"}`

---

## Testing & Verification

### Automated Unit Tests (no API key required)
Tests `DataSeeder` idempotency, `SchemaService` filtering, Gemini JSON parsing, single trailing semicolon handling, row-limit capping, all blocked SQL patterns, and all 20 benchmark SQL queries against an isolated in-memory H2 database:

```powershell
.\mvnw.cmd test -Dtest="SqlExecutionServiceTest,GeminiServiceParsingTest"
```

Last recorded result: **12 tests run, 0 failures, 0 errors**.

### Live 20-Question Benchmark (app must be running with `GEMINI_API_KEY`)
```powershell
.\test-20-questions.ps1
```

- Last recorded live run (prior to updating the distinct-student prompt rule for question #20): **19 / 20 correct (95%)**, with all 4 negative/security checks blocked (`Empty question` → HTTP 400; `Delete`, `Drop table`, and `QUERY_HISTORY` attempts → `NOT_ANSWERABLE` with empty SQL).
- After restarting with the updated [GeminiService.java](src/main/java/com/example/naturallanguagesql/service/GeminiService.java), re-run `.\test-20-questions.ps1` to record the updated live score.

---

## Important Notes for Production

This project is designed for local learning and demos:
- H2 console (`/h2-console`) is enabled and the local admin `sa` user has an empty password in `application.properties`.
- `userId` in `POST /query` and `GET /history` is client-supplied and is **not** authentication.
- For production use, add proper authentication/authorization, disable the H2 console, set strong database credentials, remove the temporary `/ai-test` endpoint, and switch from embedded file-based H2 to a server database such as PostgreSQL or MySQL.
