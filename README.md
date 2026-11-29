<div align="center">

# 🪙 Kotlin Trading Engine

**A persistent, thread-safe order matching engine, real-time WebSocket broadcaster, and secured REST API built with Kotlin 2.0, Ktor, PostgreSQL, and Docker.**

A production-minded exchange core implementing a continuous double-auction order book (`TreeMap` + FIFO queues), deterministic order execution (Limit, Market, Stop-Loss, Take-Profit, OCO), balance escrow accounting (Free vs. Locked), BCrypt authentication, atomic database transactions (ACID), live Binance stream ingestion, and Dockerized deployment.

> 🚀 **Project Status: Advanced Exchange Backend**  
> This project demonstrates exchange mechanics, algorithmic order matching, thread-safe concurrency, real-time streaming, and clean domain-driven architecture on the JVM.

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![JVM](https://img.shields.io/badge/JVM-Java%2021-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://adoptium.net/)
[![Ktor](https://img.shields.io/badge/Ktor-2.3.8-black?style=flat-square&logo=ktor&logoColor=white)](https://ktor.io/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Exposed-336791?style=flat-square&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white)](https://www.docker.com/)
[![CI](https://img.shields.io/badge/CI-GitHub%20Actions-2088FF?style=flat-square&logo=github-actions&logoColor=white)](.github/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)

</div>

---

## 📑 Table of Contents

- [Overview](#-overview)
- [How It Works (System Architecture)](#-how-it-works-system-architecture)
- [Order Lifecycle & Financial Escrow](#-order-lifecycle--financial-escrow)
  - [Supported Order Types](#supported-order-types)
  - [OCO (One-Cancels-the-Other) Orchestration](#oco-one-cancels-the-other-orchestration)
  - [Balance Escrow (Free vs. Locked Balance)](#balance-escrow-free-vs-locked-balance)
- [Technical Deep Dive & Concurrency](#-technical-deep-dive--concurrency)
  - [1. Algorithmic Complexity of OrderBook (`TreeMap` + `ArrayDeque`)](#1-algorithmic-complexity-of-orderbook-treemap--arraydeque)
  - [2. Thread Safety & Synchronization](#2-thread-safety--synchronization)
  - [3. Atomic Database Transactions (ACID)](#3-atomic-database-transactions-acid)
  - [4. Precision & Arithmetic](#4-precision--arithmetic)
- [Real Market Data Ingestion (Binance Stream)](#-real-market-data-ingestion-binance-stream)
- [Project Directory Structure](#-project-directory-structure)
- [REST & WebSocket API Specification](#-rest--websocket-api-specification)
- [Docker & Local Setup](#-docker--local-setup)
- [End-to-End Walkthrough](#-end-to-end-walkthrough)
- [Testing & Benchmarking](#-testing--benchmarking)
- [Roadmap & Planned Next Steps](#-roadmap--planned-next-steps)
- [License](#-license)

---

## 📌 Overview

This project is a high-integrity **Order Matching & Trading Engine** designed to mirror the operational mechanics of institutional exchanges and modern cryptocurrency spot markets.

The core matching logic, red-black tree price bucketing, balance ledgers, conditional trigger monitors, and WebSocket streams are developed natively in pure Kotlin, backed by PostgreSQL persistence via JetBrains Exposed, containerized with Docker Compose, and verified with automated concurrency test suites.

### Key Highlights
- **Financial Integrity:** Strict escrow model separating Free and Locked balances to eliminate double-spending risks.
- **BCrypt Authentication & JWT:** Secure credential storage using salted BCrypt hashes and stateless JWT Bearer authorization.
- **Thread Safety:** Synchronization across Netty worker threads preventing race conditions and corrupted order books.
- **ACID Settlement:** Atomic database transactions ensuring trades, order statuses, and wallet balance adjustments commit as a single unit of work.
- **Live Binance Feed:** Background WebSocket client ingesting live trades from Binance (`wss://stream.binance.com:9443/ws/btcusdt@trade`) to trigger conditional Stop-Loss and Take-Profit orders.
- **Tooling & CI:** Multi-stage `Dockerfile`, `docker-compose.yml` with healthchecks, and GitHub Actions CI workflow.

---

## 🏗️ How It Works (System Architecture)

The system is organized into modular layers: the **Gateway & Security Layer** (Ktor REST, JWT, Rate Limiting, StatusPages), the **Matching Engine** (OrderBook, Trigger Monitor, Escrow Ledger), the **Live Feed Connector** (Binance WebSocket client), and the **Persistence Layer** (PostgreSQL/H2 via Exposed).

```mermaid
graph TD
    subgraph Client Layer
        C1[Trading Bot / HTTP Client]
        C2[WebSocket Market Stream Client]
        BN[Binance Public Feed]
    end

    subgraph Transport & Security Layer [Ktor + Netty]
        AUTH["BCrypt & JWT Authentication"]
        RATE["Rate Limiter (Token Bucket)"]
        API["REST Endpoints (/api/v1)"]
        WS["WebSocket Broadcaster (/ws/trades)"]
        MKT["BinanceMarketDataService"]
    end

    subgraph Core Trading Engine
        TE["TradingEngine (ReentrantLock)"]
        OB["OrderBook (TreeMap + FIFO Queues)"]
        TRG["Trigger Monitor (Stop-Loss / TP / OCO)"]
        PORT["UserPortfolio (Free vs Locked Balances)"]
    end

    subgraph Persistence Layer [JetBrains Exposed]
        DB[(PostgreSQL / H2 Database)]
    end

    C1 -->|HTTP JSON + Bearer JWT| AUTH --> RATE --> API --> TE
    BN -.->|wss://stream.binance.com| MKT -->|Price Updates| TE
    TE -->|1. Lock Escrow Funds| PORT
    TE -->|2. Insert Order| OB
    OB -->|3. Match Orders & Emit Trades| TE
    TE -->|4. Settle Balances Atomically| PORT
    TE -->|5. Evaluate Trigger Prices| TRG
    TRG -.->|6. Execute Conditional Order| TE
    TE -->|7. Atomic Transaction Commit| DB
    TE -->|8. Broadcast Live Trades| WS --> C2
```

---

## 🛡️ Order Lifecycle & Financial Escrow

### Supported Order Types

- **`LIMIT`**: A price-capped order. Rest in the `TreeMap` book until matched against opposing orders at the limit price or better.
- **`MARKET`**: Aggressive liquidity-taking order. Sweeps opposing orders immediately at current market depth.
- **`STOP_LOSS`**: Conditional risk mitigation order. Stored off-book until an executed trade crosses the stop price threshold, then fires as a `MARKET` order:
  - *Sell Stop-Loss:* Fires when $\text{Market Price} \le \text{Stop Price}$.
  - *Buy Stop-Loss:* Fires when $\text{Market Price} \ge \text{Stop Price}$.
- **`TAKE_PROFIT`**: Conditional profit-securing order:
  - *Sell Take-Profit:* Fires when $\text{Market Price} \ge \text{Target Price}$.
  - *Buy Take-Profit:* Fires when $\text{Market Price} \le \text{Target Price}$.

### OCO (One-Cancels-the-Other) Orchestration

An OCO group connects two conditional orders (e.g., Take-Profit and Stop-Loss) under a shared `ocoGroupId`:

```
                 ┌────────────────────────────────┐
                 │       OCO Order Pair Placed    │
                 │  (Take-Profit + Stop-Loss)     │
                 └───────────────┬────────────────┘
                                 │
                     Market Price Changes
                                 │
         ┌───────────────────────┴───────────────────────┐
         ▼                                               ▼
┌──────────────────────────────┐                ┌──────────────────────────────┐
│  Take-Profit Price Triggered │                │   Stop-Loss Price Triggered  │
├──────────────────────────────┤                ├──────────────────────────────┤
│ 1. Fire Market Order         │                │ 1. Fire Market Order         │
│ 2. Remove linked Stop-Loss   │                │ 2. Remove linked Take-Profit │
└──────────────────────────────┘                └──────────────────────────────┘
```

When either order triggers or is manually cancelled, the matching engine purges the counterpart order from both memory and the database.

### Balance Escrow (Free vs. Locked Balance)

To prevent double-spending attacks, the system maintains two balance buckets per asset:

1. **Order Placement (Locking Funds):**
   - **Buy Limit Order:** Locks $\text{Price} \times \text{Quantity}$ USD (`free -= cost`, `locked += cost`).
   - **Sell Limit Order:** Locks $\text{Quantity}$ of base asset (`free -= qty`, `locked += qty`).
   - If free balance is insufficient, the order is rejected immediately with an error.
2. **Trade Settlement (Deducting Locked Funds):**
   - Buyer: Locked USD is deducted, acquired base asset is credited to free balance. If the order filled at a price better than limit, any excess locked funds are unlocked back to free USD.
   - Seller: Locked base asset is deducted, acquired USD is credited to free balance.
3. **Order Cancellation (Unlocking Funds):**
   - Any unfilled portion of a resting order is returned from locked balance back to free balance.

---

## ⚖️ Technical Deep Dive & Concurrency

### 1. Algorithmic Complexity of OrderBook (`TreeMap` + `ArrayDeque`)

- **Best Bid / Best Ask Retrieval:**  
  $\mathcal{O}(\log P)$ where $P$ is the number of distinct price levels. In Java's `TreeMap` (a Red-Black binary search tree), `firstEntry()` must traverse down from the root to the leftmost leaf node.
- **Price Level Insertion:**  
  $\mathcal{O}(\log P)$ to locate or create the price node in the Red-Black tree, plus $\mathcal{O}(1)$ to append the order to the end of the `ArrayDeque`.
- **Level 2 Depth Serialization:**  
  `bids.values.flatten()` and `asks.values.flatten()` transform the nested queues into flat order lists for HTTP responses. When an order is completely filled, its price key is removed from the `TreeMap` to prevent empty queues from remaining in the tree.

### 2. Thread Safety & Synchronization

Netty handles incoming HTTP connections concurrently across a thread pool. To prevent race conditions, corrupted tree pointers, and `ConcurrentModificationException`:
- Order book insertions, matching cycles, and cancellations inside `TradingEngine` are guarded by a dedicated `ReentrantLock`.
- User portfolios and active order books are stored in `ConcurrentHashMap`.

### 3. Atomic Database Transactions (ACID)

Trade execution involves multiple persistence operations:
1. Inserting trade records into `trades`.
2. Updating remaining quantities and statuses in `orders`.
3. Updating buyer and seller balances in `portfolios`.

All operations execute inside an atomic Exposed `transaction { ... }` block, guaranteeing that if any query fails, the entire transaction rolls back cleanly.

### 4. Precision & Arithmetic

- All financial calculations employ `java.math.BigDecimal` with scale 8 precision to eliminate floating-point rounding errors.
- Decimal comparisons in test suites use `compareTo == 0` rather than `.equals()` to avoid scale mismatch false failures.

---

## 🌐 Real Market Data Ingestion (Binance Stream)

The engine features an asynchronous Ktor WebSocket client (`BinanceMarketDataService`) that subscribes to the Binance public trade stream:

```
wss://stream.binance.com:9443/ws/btcusdt@trade
```

Incoming JSON ticks are decoded asynchronously, converting market prices into the engine's internal coordinate system to evaluate and trigger Stop-Loss and Take-Profit orders automatically.

The live stream can be enabled by setting the environment variable:
```bash
ENABLE_BINANCE_FEED=true
```

---

## 📁 Project Directory Structure

```
TradingEngine/
├── .github/
│   └── workflows/
│       └── ci.yml                      # GitHub Actions automated test workflow
├── src/
│   ├── main/
│   │   └── kotlin/
│   │       ├── Main.kt                 # Application entry point, DB init & Netty server
│   │       ├── database/
│   │       │   ├── DatabaseFactory.kt  # HikariCP pool, DB config & schema creation
│   │       │   └── Tables.kt           # Users, Portfolios, Orders, Trades tables
│   │       ├── dto/
│   │       │   └── OrderDtos.kt        # DTO models, validation & domain mappers
│   │       ├── engine/
│   │       │   ├── Order.kt            # Order domain model & execution enums
│   │       │   ├── OrderBook.kt        # TreeMap + FIFO order book & matching logic
│   │       │   ├── Trade.kt            # Executed trade transaction record
│   │       │   ├── TradingEngine.kt    # Thread-safe coordinator, triggers & recovery
│   │       │   └── UserPortfolio.kt    # Escrow ledger (Free vs Locked)
│   │       ├── marketdata/
│   │       │   └── BinanceMarketDataService.kt # Binance public trade WebSocket client
│   │       ├── repository/
│   │       │   ├── OrderRepository.kt  # Active & trigger order persistence
│   │       │   ├── PortfolioRepository.kt # Free & locked wallet persistence
│   │       │   ├── TradeRepository.kt  # Trade history persistence
│   │       │   └── UserRepository.kt   # User registration & BCrypt hash lookups
│   │       ├── routes/
│   │       │   ├── Routing.kt          # REST endpoints, register, login, StatusPages
│   │       │   ├── Security.kt         # BCrypt password hashing & JWT authentication
│   │       │   └── WebSockets.kt       # Real-time trade broadcaster (/ws/trades)
│   │       └── util/
│   │           └── CurrencyUtils.kt    # Symbol & currency parsing helpers
│   └── test/
│       └── kotlin/
│           ├── ConcurrencyTest.kt      # Multi-threaded double-spend & race condition tests
│           ├── OrderBookTest.kt        # Matching, FIFO priority & TreeMap tests
│           ├── TradeTest.kt            # Trade value computation tests
│           ├── TradingEngineTest.kt    # Integration tests (Stop-Loss, TP, OCO, recovery)
│           ├── UserPortfolioTest.kt    # Free/locked balance transition tests
│           └── benchmark/
│               └── OrderBookBenchmark.kt # JMH microbenchmark suite
├── Dockerfile                          # Multi-stage container build
├── docker-compose.yml                  # Stack compose with PostgreSQL & Healthcheck
├── build.gradle.kts                    # Gradle build configuration
├── gradle.properties                   # JVM & compiler settings
├── settings.gradle.kts                 # Project settings
└── README.md                           # Documentation
```

---

## 📡 REST & WebSocket API Specification

**Base URL:** `http://localhost:8081/api/v1`  
**WebSocket Feed:** `ws://localhost:8081/ws/trades`

### Endpoints

| Method | Endpoint | Auth Required | Description | Status Codes |
| :---: | :--- | :---: | :--- | :---: |
| `POST` | `/register` | No | Register a new user with username and password | `201`, `400`, `409` |
| `POST` | `/login` | No | Authenticate user and receive a JWT Bearer token | `200`, `400`, `401` |
| `GET` | `/orderbook/{symbol}` | No | Fetch current depth of bids and asks | `200`, `400` |
| `POST` | `/orders` | **JWT** | Submit order (LIMIT, MARKET, STOP_LOSS, TP, OCO) | `201`, `400`, `401` |
| `DELETE` | `/orders/{symbol}/{id}` | **JWT** | Cancel active order or pending trigger | `200`, `400`, `401`, `404` |
| `POST` | `/wallet/deposit` | **JWT** | Deposit funds into free balance | `200`, `400`, `401` |
| `GET` | `/wallet` | **JWT** | Retrieve free and locked balances | `200`, `401` |
| `GET` | `/trades` | **JWT** | Retrieve executed trade history | `200`, `401` |
| `WS` | `/ws/trades` | No | Real-time JSON stream of executed trades | `101` |

---

### Request & Response Examples

#### 1. Register User

`POST /api/v1/register`

```json
{
  "username": "alice",
  "password": "supersecretpassword"
}
```

Response `201 Created`:

```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "userId": "USR-a1b2c3d4"
}
```

#### 2. Login User

`POST /api/v1/login`

```json
{
  "username": "alice",
  "password": "supersecretpassword"
}
```

Response `200 OK`:

```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "userId": "USR-a1b2c3d4"
}
```

#### 3. Deposit Funds

`POST /api/v1/wallet/deposit`  
Header: `Authorization: Bearer <TOKEN>`

```json
{
  "amount": "100000.00",
  "currency": "USD"
}
```

Response `200 OK`: `"Deposit successful."`

#### 4. Submit Limit Order (Locks Funds in Escrow)

`POST /api/v1/orders`  
Header: `Authorization: Bearer <TOKEN>`

```json
{
  "symbol": "BTC",
  "price": "60000.00",
  "quantity": "1.50",
  "side": "BUY",
  "execution": "LIMIT"
}
```

Response `201 Created`:

```json
{
  "orderId": "ORD-1729510000000",
  "status": "ACCEPTED",
  "message": "Order accepted. Trades created: 0"
}
```

#### 5. View Balances (Free vs. Locked)

`GET /api/v1/wallet`  
Header: `Authorization: Bearer <TOKEN>`

Response `200 OK`:

```json
{
  "userId": "USR-a1b2c3d4",
  "balances": {
    "USD": {
      "free": "10000.00000000",
      "locked": "90000.00000000"
    },
    "BTC": {
      "free": "0.00000000",
      "locked": "0.00000000"
    }
  }
}
```

---

## 🐳 Docker & Local Setup

### Run with Docker Compose (Recommended)

Start PostgreSQL and the Trading Engine with a single command:

```bash
docker-compose up --build
```

The PostgreSQL database initializes with a healthcheck, and the Trading Engine binds to port `8081`.

### Local Manual Setup

1. **Prerequisites:** JDK 21 and a running PostgreSQL instance (`trading_db`).
2. **Build and Test:**
```bash
./gradlew build
./gradlew test
```
3. **Run Application:**
```bash
./gradlew run
```

---

## 🧪 End-to-End Walkthrough

### PowerShell (Windows)

```powershell
$ALICE_TOKEN = (curl.exe -s -X POST http://localhost:8081/api/v1/register -H "Content-Type: application/json" -d '{\"username\":\"alice\",\"password\":\"alicepassword\"}' | ConvertFrom-Json).token
$BOB_TOKEN = (curl.exe -s -X POST http://localhost:8081/api/v1/register -H "Content-Type: application/json" -d '{\"username\":\"bob\",\"password\":\"bobpassword\"}' | ConvertFrom-Json).token

curl.exe -X POST http://localhost:8081/api/v1/wallet/deposit -H "Content-Type: application/json" -H "Authorization: Bearer $ALICE_TOKEN" -d '{\"amount\":\"100000.00\",\"currency\":\"USD\"}'
curl.exe -X POST http://localhost:8081/api/v1/wallet/deposit -H "Content-Type: application/json" -H "Authorization: Bearer $BOB_TOKEN" -d '{\"amount\":\"2.00\",\"currency\":\"BTC\"}'

curl.exe -X POST http://localhost:8081/api/v1/orders -H "Content-Type: application/json" -H "Authorization: Bearer $ALICE_TOKEN" -d '{\"symbol\":\"BTC\",\"price\":\"60000.00\",\"quantity\":\"1.50\",\"side\":\"BUY\",\"execution\":\"LIMIT\"}'
curl.exe -X POST http://localhost:8081/api/v1/orders -H "Content-Type: application/json" -H "Authorization: Bearer $BOB_TOKEN" -d '{\"symbol\":\"BTC\",\"price\":\"60000.00\",\"quantity\":\"1.50\",\"side\":\"SELL\",\"execution\":\"LIMIT\"}'

curl.exe http://localhost:8081/api/v1/wallet -H "Authorization: Bearer $ALICE_TOKEN"
curl.exe http://localhost:8081/api/v1/wallet -H "Authorization: Bearer $BOB_TOKEN"
```

### Bash (Linux / macOS)

```bash
ALICE_TOKEN=$(curl -s -X POST http://localhost:8081/api/v1/register -H "Content-Type: application/json" -d '{"username":"alice","password":"alicepassword"}' | jq -r .token)
BOB_TOKEN=$(curl -s -X POST http://localhost:8081/api/v1/register -H "Content-Type: application/json" -d '{"username":"bob","password":"bobpassword"}' | jq -r .token)

curl -s -X POST http://localhost:8081/api/v1/wallet/deposit -H "Content-Type: application/json" -H "Authorization: Bearer $ALICE_TOKEN" -d '{"amount":"100000.00","currency":"USD"}'
curl -s -X POST http://localhost:8081/api/v1/wallet/deposit -H "Content-Type: application/json" -H "Authorization: Bearer $BOB_TOKEN" -d '{"amount":"2.00","currency":"BTC"}'

curl -s -X POST http://localhost:8081/api/v1/orders -H "Content-Type: application/json" -H "Authorization: Bearer $ALICE_TOKEN" -d '{"symbol":"BTC","price":"60000.00","quantity":"1.50","side":"BUY","execution":"LIMIT"}'
curl -s -X POST http://localhost:8081/api/v1/orders -H "Content-Type: application/json" -H "Authorization: Bearer $BOB_TOKEN" -d '{"symbol":"BTC","price":"60000.00","quantity":"1.50","side":"SELL","execution":"LIMIT"}'

curl -s http://localhost:8081/api/v1/wallet -H "Authorization: Bearer $ALICE_TOKEN"
curl -s http://localhost:8081/api/v1/trades -H "Authorization: Bearer $ALICE_TOKEN"
```

---

## 🔬 Testing & Benchmarking

Execute the automated test suite:

```bash
./gradlew test
```

- **`ConcurrencyTest`**: Validates race condition immunity and double-spend prevention under concurrent execution.
- **`OrderBookTest`**: Validates price ordering, FIFO execution priority, and partial order fills.
- **`TradingEngineTest`**: Integration tests covering Stop-Loss, Take-Profit, OCO linked cancellations, and database crash recovery.
- **`UserPortfolioTest`**: Tests balance transitions between Free and Locked states.
- **`TradeTest`**: Tests precision arithmetic and trade value calculations.
- **`OrderBookBenchmark`**: JMH throughput microbenchmark for order matching cycles.

---

## 🔮 Roadmap & Planned Next Steps

- [x] **Data Structure Refactoring:** Replaced `mutableListOf` with `TreeMap<BigDecimal, ArrayDeque<Order>>`.
- [x] **Real-Time Market Data Feeds:** Live WebSocket trade stream (`/ws/trades`).
- [x] **REST API & Validation:** Input validation and Ktor `StatusPages` error mapping.
- [x] **Security & Authentication:** BCrypt password hashing, user registration, JWT Bearer tokens, and IP Token Bucket rate limiting.
- [x] **Database & Persistence:** PostgreSQL and H2 persistence via Exposed ORM with startup crash recovery.
- [x] **Financial Integrity (Escrow):** Split Free and Locked balance accounting to eliminate double-spending.
- [x] **Thread Safety & ACID:** ReentrantLock synchronization and atomic database transactions.
- [x] **Live Binance Connector:** Background WebSocket client for Binance trade stream ingestion.
- [x] **Containerization & CI:** Multi-stage `Dockerfile`, `docker-compose.yml`, and GitHub Actions CI workflow.
- [ ] **Fixed-Point Primitive Accounting:** Migration from `BigDecimal` to 64-bit integer fixed-point units (`Long`) to minimize GC allocations.
- [ ] **Single-Writer Ring Buffer:** Implementation of an LMAX Disruptor / Coroutine Channel architecture to achieve zero lock contention.

---

## 📄 License

This project is licensed under the **MIT License** — see the [LICENSE](LICENSE) file for details.

---

<div align="center">
  <sub>Developed by <a href="https://github.com/botacz">botacz</a>.</sub>
</div>
