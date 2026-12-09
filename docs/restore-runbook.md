# Restore Runbook — Nelja URQR Grand on Google Cloud

**Project:** `nelja-urqr` · **Region:** `asia-south1` (Mumbai) · **Billing account:** `0135DC-B3AF4F-B80AAB`

This runbook restores the infrastructure that was torn down on **2026-12-09** to take the
monthly spend to ₹0. Nothing in the application code was removed — only cloud resources.

---

## 1. Why it was torn down

The app had a fixed monthly floor of **~₹3,800** that was charged whether or not anyone
used the product, because three resources run continuously and have no free tier:

| Resource | Removed | Was costing / month |
|---|---|---|
| Memorystore Redis (`nelja-redis`, 1 GiB Basic) | yes | **$35.77** (~₹3,000) |
| Cloud SQL (`nelja-db`, db-f1-micro) | yes | $7.67 (~₹650) |
| Cloud SQL 10 GB SSD disk | yes | $1.70 (~₹145) |
| Serverless VPC Access connector (`nelja-conn`) | yes | hourly charge |

Everything else was **kept** and is free or near-free:

| Resource | Status |
|---|---|
| Cloud Run services (`nelja-backend`, `nelja-centrifugo`, `nelja-frontend`) | kept — `min-instances=0`, max 4 / 3 / 4 |
| Container images in Artifact Registry | kept (needed to redeploy) |
| GCP project, billing link, APIs | kept |
| Budget alert `0d8f7224-5685-4b7b-98f5-7b0442a11c84` | **₹5/month**, alerts at 50 / 90 / 100 % |
| All source code and git history | untouched |

> **Budget alerts only notify — they do not stop spending.** The enforcement is the
> `min-instances=0` + `max-instances` caps plus the absence of always-on resources below.

---

## 2. Where the data is

**Primary backup (Google Cloud Storage):**

```
gs://nelja-urqr-backup-955561107270/nelja-db-thoogudeepa-2026-12-09.sql.gz
```

- Size: 13,494 bytes gzipped / 92,285 bytes uncompressed
- Verified: all **20 tables with data** (orders, order_items, kds_tickets, menu_items,
  dining_tables, table_seats, staff_members, payments, settlement_sessions,
  outbox_events, flyway_schema_history, …)
- Format: `pg_dump` COPY format — data is included even though there are no `INSERT`
  statements.
- A local copy also lives in `deploy/backups/` (gitignored, local machines only).

**Credentials** are in `deploy/backend-env.yaml` (gitignored — never committed):
`DB_USERNAME`, `DB_PASSWORD`, JWT RSA keys, `QR_HMAC_SECRET`, `CENTRIFUGO_API_KEY`.

---

## 3. Prerequisites

```powershell
gcloud auth login
gcloud config set project nelja-urqr
```

Every command below assumes `asia-south1`.

---

## 4. Restore Cloud SQL (required — the app cannot run without it)

### 4.1 Recreate the instance

The **instance ID and region must match exactly**, because the connection string baked
into the Cloud Run service references `nelja-urqr:asia-south1:nelja-db`. If the name or
region differs you must also update `DB_URL` on the backend service.

```powershell
gcloud sql instances create nelja-db `
  --database-version=POSTGRES_16 `
  --edition=ENTERPRISE `
  --tier=db-f1-micro `
  --region=asia-south1 `
  --storage-type=PD_SSD `
  --storage-size=10GB `
  --assign-ip `
  --root-password=CHOOSE_A_STRONG_ROOT_PASSWORD
```

### 4.2 Recreate the application database and user

```powershell
gcloud sql databases create thoogudeepa --instance=nelja-db

# password must match DB_PASSWORD in deploy/backend-env.yaml
gcloud sql users create thoogudeepa --instance=nelja-db --password=REPLACE_WITH_DB_PASSWORD
```

### 4.3 Import the dump

```powershell
gcloud sql import sql nelja-db `
  gs://nelja-urqr-backup-955561107270/nelja-db-thoogudeepa-2026-12-09.sql.gz `
  --database=thoogudeepa
```

The dump already contains `flyway_schema_history`, so Flyway will **not** re-run
migrations and will not clash with the restored schema.

### 4.4 Verify

```powershell
# Should return 200 with status UP and database CONNECTED
curl https://nelja-backend-jvsdibp3yq-el.a.run.app/api/v1/health
```

No backend redeploy is needed — all environment variables are still attached to the
Cloud Run service, and `DB_URL` points at the socket factory using the connection name
above (public IP, so no VPC connector is required for the database).

---

## 5. Restore Redis (optional — only if you want shared caching back)

Redis is **optional**. The backend degrades gracefully: `DeviceFingerprintCacheService`
falls back to an in-memory map and every Redis call is wrapped in `try/catch`. What you
lose without it:

- session/denylist/rate-limit state is **per-instance** instead of shared (with
  `max-instances=4` a session cached on one instance is invisible to the others)
- Centrifugo cannot broadcast between instances

**If you skip this step you must also do §5.3.**

### 5.1 Create the instance

```powershell
gcloud redis instances create nelja-redis `
  --region=asia-south1 `
  --size=1 `
  --tier=BASIC `
  --connect-mode=PRIVATE_SERVICE_ACCESS `
  --redis-version=REDIS_7_0 `
  --network=default
```

> Using `--connect-mode=PUBLIC_IP` instead lets you **skip the VPC connector entirely**
> (§6), removing one more hourly charge. You would then also add an authorized network.

### 5.2 Publish the new IP — the address will almost certainly change

```powershell
$IP = gcloud redis instances describe nelja-redis --region=asia-south1 --format="value(host)"
```

Update **both** services — this also **reverts** the "no-Redis" tweaks applied during the
2026-12-09 teardown (`MANAGEMENT_HEALTH_REDIS_ENABLED=false` on the backend,
`CENTRIFUGO_ENGINE=memory` on centrifugo):

```powershell
# backend: restore redis host AND re-enable the redis health indicator
gcloud run services update nelja-backend --region=asia-south1 `
  --update-env-vars="REDIS_HOST=$IP,REDIS_PORT=6379,MANAGEMENT_HEALTH_REDIS_ENABLED=true" `
  --remove-env-vars="MANAGEMENT_HEALTH_REDIS_ENABLED" `
  --max-instances=4

# centrifugo: back to the redis engine and allow >1 instance again
gcloud run services update nelja-centrifugo --region=asia-south1 `
  --update-env-vars="CENTRIFUGO_ENGINE=redis,CENTRIFUGO_REDIS_ADDRESS=redis://${IP}:6379" `
  --max-instances=3
```

> If you prefer, omit `--remove-env-vars` and just set `MANAGEMENT_HEALTH_REDIS_ENABLED=true`
> explicitly — the explicit `true` is what matters.

If you used `--connect-mode=PRIVATE_SERVICE_ACCESS`, recreate and re-attach the VPC
connector (§6) **before** the backend can reach Redis.

### 5.3 If you are NOT restoring Redis

The teardown already left the services in this state — no action needed. For reference,
this is what was applied on 2026-12-09:

```powershell
# without this, the Redis health indicator fails /actuator/health and the
# Cloud Run startup probe kills every revision (10 min timeout)
gcloud run services update nelja-backend --region=asia-south1 `
  --update-env-vars="MANAGEMENT_HEALTH_REDIS_ENABLED=false" `
  --remove-env-vars="REDIS_HOST,REDIS_PORT"

# memory engine cannot sync between instances, so cap at one
gcloud run services update nelja-centrifugo --region=asia-south1 `
  --update-env-vars="CENTRIFUGO_ENGINE=memory" `
  --remove-env-vars="CENTRIFUGO_REDIS_ADDRESS" `
  --max-instances=1
```

---

## 6. Restore the VPC connector (only needed for PRIVATE_SERVICE_ACCESS Redis)

Only required if §5 used `--connect-mode=PRIVATE_SERVICE_ACCESS`.

```powershell
gcloud compute networks vpc-access connectors create nelja-conn `
  --region=asia-south1 `
  --network=default `
  --range=10.8.0.0/28

gcloud run services update nelja-backend    --region=asia-south1 --vpc-connector=projects/nelja-urqr/locations/asia-south1/connectors/nelja-conn
gcloud run services update nelja-centrifugo --region=asia-south1 --vpc-connector=projects/nelja-urqr/locations/asia-south1/connectors/nelja-conn
```

The frontend does not need it.

---

## 7. Full verification checklist

```powershell
# 1. database reachable
curl https://nelja-backend-jvsdibp3yq-el.a.run.app/api/v1/health

# 2. realtime websocket accepts the frontend origin
#    (expect HTTP 101, not 403)

# 3. frontend routes
foreach ($r in @("/", "/kitchen", "/waiter/mobile", "/waiter/tablet", "/manager", "/qr-deck")) {
  (Invoke-WebRequest "https://nelja-frontend-jvsdibp3yq-el.a.run.app$r").StatusCode
}

# 4. scaling caps still in place
gcloud run services describe nelja-backend --region=asia-south1 `
  --format="value(spec.template.metadata.annotations)"
```

---

## 8. Tearing down again (to return to ₹0)

After a restore, the same three resources resume their ~₹3,800/month floor. To go back
to ₹0: export the database first (§9), then delete in this order.

```powershell
# 0. export FIRST — verify the object exists before deleting anything
gcloud storage buckets create gs://nelja-urqr-backup-<UNIQUE> --location=asia-south1 --uniform-bucket-level-access
gcloud sql export sql nelja-db gs://<BUCKET>/nelja-db-$(Get-Date -Format yyyy-MM-dd).sql.gz --database=thoogudeepa

# 1. detach connector from services, then delete it
gcloud run services update nelja-backend    --region=asia-south1 --clear-vpc-connector
gcloud run services update nelja-centrifugo --region=asia-south1 --clear-vpc-connector
gcloud run services update nelja-frontend   --region=asia-south1 --clear-vpc-connector
gcloud compute networks vpc-access connectors delete nelja-conn --region=asia-south1

# 2. delete Redis (no pause option exists for Memorystore)
gcloud redis instances delete nelja-redis --region=asia-south1

# 3. delete Cloud SQL last
gcloud sql instances delete nelja-db --quiet
```

---

## 9. Costs that remain even at "₹0"

These are small but not zero — the ₹5 budget will catch them:

- **Artifact Registry** image storage (a few GB of container images)
- **Cloud Storage** backup bucket (currently ~13 KB, well inside the 5 GB free tier)
- **Cloud Run** usage stays free only while it is inside the always-free quota
  (180,000 vCPU-seconds, 360,000 GiB-seconds, 2 million requests per month)

If you need a hard ₹0, delete the Artifact Registry repository as well — but then you
must rebuild and push all three images before the services can be redeployed.
