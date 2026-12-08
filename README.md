# Nelja — UrQr Enterprise Suite — Production Architecture (v2.0)

Complete restaurant operations platform for **Nelja Grand** (34 Tables, 133 Seats, 22 Canonical Dishes) with a fully separated **Java 17 / Spring Boot 3.4** backend and an optimized **Next.js 15** frontend across all 4 interfaces: **Customer**, **Kitchen (KDS)**, **Waiter (Mobile & Tablet)**, and **Manager (M1–M15)**.

## Architecture & Directory Structure

```text
thoogudeepa-enterprise-suite/
├── docker-compose.yml              # PostgreSQL 16 + Redis 7 + Spring Boot Backend + Next.js Frontend
├── .env.example                    # Environment configuration template
├── AUDIT_AND_MIGRATION_REPORT.md   # Full code review & list of fixes applied
├── docs/                           # Test plans & team guides
├── backend/                        # Standalone Java 17 / Spring Boot 3.4 REST + WebSocket/STOMP API
│   ├── pom.xml                     # Spring Web, JPA, Security (JWT), WebSocket, Flyway, PostgreSQL, H2, ZXing, OpenAPI
│   ├── Dockerfile                  # Multi-stage Maven + Eclipse Temurin 17 JRE image
│   └── src/
│       ├── main/java/com/thoogudeepa/enterprise/
│       │   ├── config/             # SecurityConfig, WebSocketConfig, OpenApiConfig, AppProperties
│       │   ├── security/           # JwtService, JwtAuthenticationFilter, QrSignatureService (constant-time HMAC)
│       │   ├── domain/enums/       # 12 canonical domain enums
│       │   ├── domain/entity/      # 15 normalized JPA entities
│       │   ├── repository/         # 15 Spring Data JPA repositories (with pessimistic locking)
│       │   ├── dto/                # Java 17 request/response & WebSocket event records
│       │   ├── service/            # 12 transactional services (Auth, Session, Menu, Order, KDS, Table, Payment, Settlement, Ping, Receipt, Manager, Realtime)
│       │   ├── controller/         # 13 REST controllers under /api/v1/*
│       │   └── exception/          # GlobalExceptionHandler & BusinessException
│       └── main/resources/
│           ├── application.yml     # PostgreSQL production profile
│           ├── application-dev.yml # Zero-setup H2 in-memory local dev profile
│           └── db/migration/       # Flyway V1__initial_schema.sql & V2__seed_venue_data.sql
└── frontend/                       # Pure Next.js 15 frontend (ZERO Next.js API routes, ZERO Supabase)
    ├── Dockerfile
    ├── package.json
    ├── public/                     # Cleaned & WebP-compressed static assets (reduced 41.7 MB -> ~5.7 MB)
    └── src/
        ├── app/                    # Customer (/), Kitchen (/kitchen), Waiter (/waiter/mobile, /waiter/tablet), Manager (/manager), QR Deck (/qr-deck)
        ├── components/             # Visual UI/UX preserved 100%, logic fixed, dead components removed
        ├── services/               # apiClient.ts (JWT REST), realtimeClient.ts (STOMP/WS), endpoints.ts
        ├── store/                  # Cleaned Zustand stores
        ├── hooks/                  # Single WebSocket/STOMP useBridgeSync + live menu/order hooks
        ├── lib/                    # pricing.ts (canonical GST), waiterOutbox.ts, device-fingerprint.ts, generatePdfBill.ts
        ├── data/                   # Canonical 22-dish menu & quick codes
        └── types/                  # Normalized TypeScript interfaces
```

## Quick Start

### Option 1: Local Zero-Setup Development (H2 In-Memory DB)
1. **Start Backend** (Java 17 + Maven):
   ```bash
   cd backend
   mvn spring-boot:run -Dspring-boot.run.profiles=dev
   ```
   - API runs on `http://localhost:8080`
   - Swagger UI: `http://localhost:8080/swagger-ui.html`
   - H2 Console: `http://localhost:8080/h2-console`

2. **Start Frontend** (Node 20+):
   ```bash
   cd frontend
   cp .env.example .env.local
   npm install
   npm run dev
   ```
   - Customer Portal: `http://localhost:3001/?table=T-01&seat=1`
   - Kitchen Display (KDS): `http://localhost:3001/kitchen`
   - Waiter Mobile / Tablet: `http://localhost:3001/waiter/mobile` | `/waiter/tablet`
   - Manager Portal (All 14 Screens): `http://localhost:3001/manager`
   - Printable QR Deck: `http://localhost:3001/qr-deck`

### Option 2: Full Production Stack (Docker Compose + PostgreSQL 16 + Redis 7)
```bash
cp .env.example .env
docker compose up --build -d
```

## Default Seeded Staff PINs (Hashed with BCrypt on First Login)
| Role | Name | PIN | Section |
|---|---|---|---|
| Manager | Darshan (Floor Manager) | `1234` | ALL |
| Admin | Admin Owner | `9999` | ALL |
| Kitchen | Chef Venkatesh (KDS Master) | `1234` | KITCHEN |
| Captain | Ramesh / Suresh / Nayana / Suhas | `1111` / `2222` / `3333` / `4444` | Assigned Halls |
| Waiter | Manja (Steward) | `5555` | Grand Feast Hall |
