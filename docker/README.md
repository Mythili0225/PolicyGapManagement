# Local Docker services

PostgreSQL and Azurite for local PolicyGapManagement development. Use fictional data only.

| Service | Image | Address on this PC | Volume |
| --- | --- | --- | --- |
| PostgreSQL | `postgres:17` | `127.0.0.1:5433` | `policygapmanagement_postgres_data` |
| Azurite (Blob only) | `azurite:3.38.0` | `127.0.0.1:10000` | `policygapmanagement_azurite_data` |

Database: `policygapmanagement_db`. User: `policygap_user`. Both ports accept connections from this PC only.

Run every command below in Windows PowerShell from the repository root, with Docker Desktop running.

## First-time setup

Skip this if `docker/.env` already exists.

```powershell
Copy-Item docker/.env.example docker/.env
```

Open `docker/.env` and replace the placeholder password with a long random value of letters and digits. Git ignores this file. Never commit it.

## Start

```powershell
docker compose -f docker/compose.yaml up -d --wait
```

The command returns once both services are healthy.

## Check

```powershell
# Status: both services should show (healthy)
docker compose -f docker/compose.yaml ps

# PostgreSQL: runs a query inside the container
docker compose -f docker/compose.yaml exec postgres psql -U policygap_user -d policygapmanagement_db -c "SELECT version();"

# Host ports: TcpTestSucceeded should be True
Test-NetConnection 127.0.0.1 -Port 5433
Test-NetConnection 127.0.0.1 -Port 10000

# Azurite: 403 is expected, because the request is not signed
curl.exe -s -o NUL -w "%{http_code}\n" "http://127.0.0.1:10000/devstoreaccount1?comp=list"

# Logs
docker compose -f docker/compose.yaml logs --tail 50
```

The `psql` command above does not test the password, because connections inside the container are trusted. Connections through port 5433 require it.

## Stop

```powershell
# Pause the services and keep the containers
docker compose -f docker/compose.yaml stop

# Or remove the containers and network. The data volumes are kept.
docker compose -f docker/compose.yaml down
```

Adding `-v` to `down` permanently deletes the database and all stored blobs.

## Notes

- PostgreSQL reads the database name, user and password only when its volume is first created. Editing `docker/.env` later does not change the existing database password.
- The services restart with Docker Desktop unless you stopped them.
- `docker compose config` prints the password. Add `--quiet` to validate without showing it.
- The backend stores simulated test reports in the private container `evidence` and creates it when needed. See [backend/README.md](../backend/README.md#simulate-the-it-response-a09).
- Azurite uses Microsoft's published development account, `devstoreaccount1`. It is not a secret, so never store real data here.
