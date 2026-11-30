# AGENTS.md

## Project overview

A single-module Spring Boot 4 (WebFlux) app on Java 21 that streams live Twitch
and Kick chat to the browser over SSE. See `README.md` for how it works.

- `src/main/java/io/meyer1994/feeds/`: `App` (Twitch chat + Kick Pusher beans),
  `Twitch` and `Kick` (each owns a channel -> sink map and exposes
  `subscribe(channel)`),
  `ChatStore` (saves each message to Postgres via R2DBC,
  non-blocking), `Routes` (landing `/`, `/sidebyside`, `/merged`, and `/events` SSE merging all channels).
- `src/main/java/io/meyer1994/feeds/models/`: `ChatMessage` (sealed),
  `ChatMessageTwitch`, `ChatMessageKick`, `Source` enum.
- `src/main/resources/templates/`: `layout.html` (shared head, navbar, add form
  and the `chat-message` fragment sent over SSE), `index.html` (landing),
  `sidebyside.html`, `merged.html`.
- `src/main/resources/static/board.js`: the Alpine.js `board` component both
  layouts use (channels in the URL, one `EventSource`).

## Commands

```sh
mvn test                 # unit tests
mvn verify               # tests + Spotless check (CI runs this)
mvn spotless:apply       # format Java sources
mvn spring-boot:run      # run on http://localhost:8080
docker compose up --build  # app + postgres (trust auth) + jaeger (UI :16686)
```

## Development notes

- Use Java 21 or newer.
- Run `mvn spotless:apply` before committing; `verify` fails on formatting.
- Check the existing working tree before editing; preserve unrelated user
  changes.


## Commands

## jq

```sh
# Pretty-print JSON
cat file.json | jq

# Extract a field
jq '.name' file.json

# Extract nested fields
jq '.user.profile.email' file.json

# Select array elements
jq '.items[]' file.json

# Filter by value
jq '.users[] | select(.role == "admin")'

# Multiple conditions
jq '.users[] | select(.active and .age > 18)'

# Return multiple fields
jq '.users[] | {id, name, email}'

# Sort
jq 'sort_by(.timestamp)'

# Count items
jq '.items | length'

# Unique values
jq 'unique'

# Group by field
jq 'group_by(.status)'

# Search for text
jq '.. | strings | select(test("search_term"; "i"))'

# Find objects containing text
jq '.. | objects | select(tostring | test("search_term"; "i"))'

# Convert JSON to TSV
jq -r '.[] | [.id, .name] | @tsv'

# Convert JSON to CSV
jq -r '.[] | [.id, .name] | @csv'
```

## DuckDB

```sql
-- Query CSV directly
duckdb -c "SELECT * FROM 'data.csv' LIMIT 10;"

-- Query Parquet
duckdb -c "SELECT * FROM 'data.parquet';"

-- Search text
SELECT *
FROM read_csv_auto('data.csv')
WHERE description ILIKE '%search_term%';

-- Find schema
DESCRIBE SELECT * FROM read_csv_auto('data.csv');

-- Count rows
SELECT COUNT(*)
FROM read_csv_auto('data.csv');

-- Aggregate
SELECT status, COUNT(*)
FROM read_csv_auto('data.csv')
GROUP BY status
ORDER BY COUNT(*) DESC;

-- Join files
SELECT *
FROM read_csv_auto('users.csv') u
JOIN read_csv_auto('orders.csv') o
ON u.id = o.user_id;

-- Read all Parquet files
SELECT *
FROM read_parquet('logs/*.parquet');

-- Search JSON
SELECT *
FROM read_json_auto('events.json')
WHERE payload::VARCHAR ILIKE '%error%';

-- Export results
COPY (
    SELECT *
    FROM read_csv_auto('data.csv')
) TO 'output.parquet';

-- List tables
SHOW TABLES;

-- Show columns
DESCRIBE table_name;
```

## GitHub CLI (gh)

```sh
# Clone repository
gh repo clone owner/repo

# Search repositories
gh search repos "vector database language:go stars:>1000"

# Search code
gh search code "OpenAI client language:typescript"

# Search code in a repository
gh search code "TODO repo:owner/repo"

# Search issues
gh search issues "panic is:open repo:owner/repo"

# Search pull requests
gh search prs "authentication is:merged repo:owner/repo"

# View issue
gh issue view 123

# List issues
gh issue list

# View pull request
gh pr view 42

# Checkout pull request
gh pr checkout 42

# List pull requests
gh pr list

# View workflow runs
gh run list

# View workflow logs
gh run view RUN_ID --log

# List releases
gh release list

# View latest release
gh release view

# Open repository in browser
gh browse

# Repository metadata
gh repo view --json name,description,defaultBranchRef,licenseInfo,languages

# List repository contents
gh api repos/OWNER/REPO/contents/

# Read a file
gh api repos/OWNER/REPO/contents/path/to/file

# List workflow files
gh api repos/OWNER/REPO/actions/workflows

# Search commits
gh api search/commits -f q="bugfix repo:OWNER/REPO"

# Latest workflow logs
gh run view --log
```

## Combining Tools

```sh
# Search GitHub code and inspect with jq
gh search code "OpenAI repo:owner/repo" --json path,repository \
  | jq

# Search issues and extract title + URL
gh search issues "bug repo:owner/repo" --json title,url \
  | jq -r '.[] | "\(.title)\t\(.url)"'

# Export GitHub data and query with DuckDB
gh search issues "bug repo:owner/repo" --json number,title,state > issues.json

duckdb -c "
SELECT *
FROM read_json_auto('issues.json')
WHERE state = 'OPEN';
"

# Query GitHub API and filter with jq
gh api repos/OWNER/REPO/issues \
  | jq '.[] | {number, title, state}'

# Search every JSON file recursively
find . -name "*.json" -print0 \
  | xargs -0 jq '.. | strings | select(test("search_term"; "i"))'

# Query every CSV recursively
duckdb -c "
SELECT filename, *
FROM read_csv_auto('**/*.csv', filename=true)
WHERE * ILIKE '%search_term%';
"

# Query every Parquet file recursively
duckdb -c "
SELECT *
FROM read_parquet('**/*.parquet')
WHERE message ILIKE '%error%';
"
```
