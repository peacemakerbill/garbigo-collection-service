<p align="center">
  <img src="docs/assets/banner.svg" width="100%" alt="Garbigo Collection Service: pickups, septic services, routes and collector tracking"/>
</p>

<div align="center">

[![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot 4.x](https://img.shields.io/badge/Spring_Boot-4.x-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![MongoDB Spring Data](https://img.shields.io/badge/MongoDB-Spring_Data-47A248?style=for-the-badge&logo=mongodb&logoColor=white)](https://www.mongodb.com)
[![RabbitMQ events](https://img.shields.io/badge/RabbitMQ-events-FF6600?style=for-the-badge&logo=rabbitmq&logoColor=white)](https://www.rabbitmq.com)
[![Google Maps Places and Routes](https://img.shields.io/badge/Google_Maps-Places_and_Routes-4285F4?style=for-the-badge&logo=googlemaps&logoColor=white)](https://developers.google.com/maps)

![Redis token revocation](https://img.shields.io/badge/Redis-token_revocation-DC382D?style=flat-square&logo=redis&logoColor=white)
[![OpenAPI Swagger UI](https://img.shields.io/badge/OpenAPI-Swagger_UI-85EA2D?style=flat-square&logo=swagger&logoColor=black)](http://localhost:8081/docs)
![Maven wrapper](https://img.shields.io/badge/Maven-wrapper-C71A36?style=flat-square&logo=apachemaven&logoColor=white)
[![Postman collection](https://img.shields.io/badge/Postman-collection-FF6C37?style=flat-square&logo=postman&logoColor=white)](#console-and-postman)
![Port 8081](https://img.shields.io/badge/Port-8081-D9962B?style=flat-square)
[![Last commit](https://img.shields.io/github/last-commit/peacemakerbill/garbigo-collection-service?style=flat-square&color=0C7A5B)](https://github.com/peacemakerbill/garbigo-collection-service/commits/main)
[![Issues](https://img.shields.io/github/issues/peacemakerbill/garbigo-collection-service?style=flat-square&color=0C7A5B)](https://github.com/peacemakerbill/garbigo-collection-service/issues)
[![Stars](https://img.shields.io/github/stars/peacemakerbill/garbigo-collection-service?style=flat-square&color=0C7A5B)](https://github.com/peacemakerbill/garbigo-collection-service/stargazers)

**[Quick start](#quick-start)** &nbsp;|&nbsp; **[Platform](#platform)** &nbsp;|&nbsp; **[Requests](#how-a-request-moves)** &nbsp;|&nbsp; **[API](#api-reference)** &nbsp;|&nbsp; **[Maps](#google-maps-and-navigation)** &nbsp;|&nbsp; **[Messenger](#chat-with-the-collector)** &nbsp;|&nbsp; **[Configuration](#configuration-reference)** &nbsp;|&nbsp; **[Troubleshooting](#troubleshooting)**

</div>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

**Garbigo Collection Service** is the business core of the Garbigo smart waste platform. Clients book garbage pickups and septic services, choose a collector, agree a price and pay from their wallet. Collectors accept jobs, follow an optimised route and mark work done. Operations, support and finance staff watch everything, assign work and settle disputes. It is a Spring Boot service on port **8081** that trusts the account system of the Garbigo auth service and pays through the Garbigo wallet service.

<img src="docs/assets/platform.svg" width="100%" alt="The Garbigo platform: the Flutter app talks to the auth, collection, messenger, wallet and C2B services. The collection service is highlighted."/>

<img src="docs/assets/icons/target.svg" width="30" height="30" align="top" alt=""/> **At a glance**

| | |
|---|---|
| **Service** | `garbigo-collection-service` |
| **Port** | `8081`. Console at `/console/`, Swagger UI at `/docs`, OpenAPI JSON at `/api-docs` |
| **Stack** | Java 21, Spring Boot 4.2, Spring Security, Spring Data MongoDB, Redis, RabbitMQ, OpenFeign, Thymeleaf emails |
| **Data** | MongoDB database `garbigo_collection`. A read only mirror of users, kept current from auth events |
| **Identity** | Garbigo JWT from the auth service. The `JWT_SECRET` must match. Revoked tokens are checked in the same Redis |
| **Calls out to** | Auth (`AUTH_SERVICE_URL`), Wallet (`WALLET_SERVICE_URL`), Messenger (`MESSENGER_SERVICE_URL`), Google Maps or OpenStreetMap |
| **Used by** | `garbigo_flutter_frontend` for every role. The console in `test-client/` for developers |
| **Roles** | `CLIENT`, `COLLECTOR`, `ADMIN`, `OPERATIONS`, `FINANCE`, `SUPPORT` |

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="quick-start"></a>

## <img src="docs/assets/icons/rocket.svg" width="30" height="30" align="top" alt=""/> Quick start

<img src="docs/assets/quickstart.svg" width="100%" alt="Three steps: clone, configure, run"/>

### What you need

| Tool | Version | Check with |
|---|---|---|
| Java | 21 or newer | `java -version` |
| Maven | the wrapper `./mvnw` is included | `./mvnw -v` |
| MongoDB | 6 or newer | `mongosh --eval "db.runCommand({ping:1})"` |
| Redis | 7 or newer, the same one the auth service uses | `redis-cli ping` |
| RabbitMQ | 3.12 or newer, the same broker the auth service uses | `rabbitmqctl status` |
| Garbigo auth service | running on `8080` | `curl http://localhost:8080/actuator/health` |

Start MongoDB, Redis and RabbitMQ with Docker if you do not have them:

```bash
docker run -d --name garbigo-mongo  -p 27017:27017 mongo:8
docker run -d --name garbigo-redis  -p 6379:6379 redis:7
docker run -d --name garbigo-rabbit -p 5672:5672 -p 15672:15672 rabbitmq:3-management
```

### Run it

```bash
git clone https://github.com/peacemakerbill/garbigo-collection-service.git
cd garbigo-collection-service
cp .env.example .env        # then edit .env, see the next table
./mvnw spring-boot:run
```

Open <http://localhost:8081/console/> for the built in console, or <http://localhost:8081/docs> for Swagger UI.

### Values that must match the rest of the platform

| `.env` variable | Must equal | Why |
|---|---|---|
| `JWT_SECRET` | `JWT_SECRET` in `garbigo_auth-service` | Every request carries a token the auth service signed. A different secret returns `401` |
| `INTERNAL_API_KEY` | the same name in auth, wallet and messenger | Service to service calls send it as `X-Internal-Api-Key` |
| `REDIS_HOST`, `REDIS_PORT` | the auth service's Redis | A token revoked at logout must be refused here too |
| `RABBITMQ_*` and `RABBITMQ_QUEUE_USER_CREATED` | the auth service's broker and queue | New accounts arrive as events and become the local user mirror |

Generate a secret once with `openssl rand -base64 32` and paste the same value into every service.

### Check that it works

```bash
curl http://localhost:8081/actuator/health          # {"status":"UP"}
curl -i http://localhost:8081/api/v1/maps/status    # 401 without a token, which proves the filter is on
```

Sign in through the auth service to get a token, then call any endpoint with `Authorization: Bearer <token>`. The [console](#console-and-postman) does this for you.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="how-a-request-moves"></a>

## <img src="docs/assets/icons/route.svg" width="30" height="30" align="top" alt=""/> How a request moves

A pickup (`/collections`) and a septic service (`/sewage-requests`) share the same life cycle and the same API shape.

```mermaid
stateDiagram-v2
    [*] --> PENDING: client creates
    PENDING --> ASSIGNED: client chooses a collector
    ASSIGNED --> ACCEPTED: collector accepts
    ASSIGNED --> PENDING: collector declines
    ACCEPTED --> IN_PROGRESS: collector starts
    IN_PROGRESS --> COMPLETED: collector marks complete
    COMPLETED --> COMPLETED: client confirms and pays
    COMPLETED --> DISPUTED: client disputes
    PENDING --> CANCELLED: client cancels
    ASSIGNED --> CANCELLED: client cancels
    ACCEPTED --> CANCELLED: client cancels
```

| Step | Who | Call | What happens |
|---|---|---|---|
| 1 | Client | `POST /api/v1/collections` | Creates the request with a location and a time. Status `PENDING`, payment `UNPAID` |
| 2 | Client | `PUT /{id}/assign` | Picks a collector from `GET /api/v1/collectors` or `/collectors/nearby`. The collector is emailed and a chat opens between the two |
| 3 | Client or collector | `PUT /{id}/quote` | A price is set. The client can change it until the job starts |
| 4 | Collector | `PUT /{id}/accept` or `/decline` | Accepting makes the job part of the collector's route |
| 5 | Collector | `PUT /{id}/status?status=IN_PROGRESS` | The client can now follow the collector on the map |
| 6 | Collector | `PUT /{id}/status?status=COMPLETED` | The client is asked to confirm |
| 7 | Client | `POST /{id}/pay` | The wallet service moves the money from client to collector. A refusal marks the request `FAILED` and returns the wallet's reason |
| 8 | Client | `PUT /{id}/confirm` or `/dispute`, `POST /{id}/rating` | Closes the job, or raises a dispute for staff, and leaves a rating |

**Enums.** `WasteType`: `GENERAL`, `ORGANIC`, `RECYCLABLE`, `HAZARDOUS`, `ELECTRONIC`, `BULK`. `PaymentStatus`: `UNPAID`, `PENDING`, `PAID`, `FAILED`, `REFUNDED`. `SewageUrgency`: `STANDARD`, `URGENT`. `ScheduleFrequency`: `DAILY`, `WEEKLY`, `BIWEEKLY`, `MONTHLY`. `ComplaintCategory`: `MISSED_PICKUP`, `DAMAGE`, `RUDE_BEHAVIOR`, `BILLING`, `OTHER`. `ComplaintStatus`: `OPEN`, `IN_REVIEW`, `RESOLVED`.

### Repeating pickups

A client can set a standing arrangement with `POST /api/v1/schedules`. A job in `RecurringScheduleRunner` turns each active schedule into a real request every day at `RECURRING_REQUESTS_RUN_AT_HOUR_UTC` and `RECURRING_REQUESTS_RUN_AT_MINUTE_UTC` (UTC). Staff can pause or delete schedules.

### The user mirror

The service keeps a local, read only copy of the people it needs to show (name, email, role). It fills from the `user-created` event on RabbitMQ and is topped up by `UserDirectorySyncRunner`, which pulls the auth directory on start and every `USER_DIRECTORY_SYNC_INTERVAL_MINUTES`. An admin can force a refresh with `POST /api/v1/users/resync`.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="api-reference"></a>

## <img src="docs/assets/icons/code.svg" width="30" height="30" align="top" alt=""/> API reference

Every endpoint below needs `Authorization: Bearer <token>` unless noted. The path prefix is `/api/v1`. Open <http://localhost:8081/docs> for request and response shapes, and use [Postman](#console-and-postman) to try them.

### Pickups `/collections` and septic services `/sewage-requests`

| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/collections` | CLIENT | Create a pickup |
| GET | `/collections/mine` | CLIENT | The client's own pickups, with filters and paging |
| GET | `/collections/assigned` | COLLECTOR | Jobs assigned to the collector |
| GET | `/collections/nearby` | COLLECTOR | Open pickups near a point (`lat`, `lng`, `radiusKm`) |
| GET | `/collections/{id}` | any signed in | One request. Only its client, its collector or staff may read it |
| PUT | `/collections/{id}` | CLIENT | Edit while still pending |
| PUT | `/collections/{id}/assign` | CLIENT | Choose a collector |
| PUT | `/collections/{id}/quote` | CLIENT | Set the price |
| PUT | `/collections/{id}/accept` | COLLECTOR | Accept the job |
| PUT | `/collections/{id}/decline` | COLLECTOR | Decline with an optional reason |
| PUT | `/collections/{id}/status` | COLLECTOR | Move to `IN_PROGRESS` or `COMPLETED` with `?status=` |
| POST | `/collections/{id}/pay` | CLIENT | Pay the collector from the client's wallet |
| PUT | `/collections/{id}/confirm` | CLIENT | Confirm the work is done |
| PUT | `/collections/{id}/dispute` | CLIENT | Dispute with a reason |
| POST | `/collections/{id}/rating` | CLIENT | Rate the collector from 1 to 5 |
| DELETE | `/collections/{id}` | CLIENT | Cancel, until the cancellation cut off |

The `/sewage-requests` routes are identical, with the same roles. A septic request adds `tankVolumeLiters`, `urgency` and `accessNotes`.

### Collectors, saved places, schedules and complaints

| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/collectors` | CLIENT | Verified collectors with rating and distance |
| GET | `/collectors/nearby` | CLIENT | Collectors close to a point |
| POST | `/saved-locations` | CLIENT | Save an address (home, office) for reuse |
| GET | `/saved-locations/mine` | any | The caller's saved places |
| DELETE | `/saved-locations/{id}` | owner | Remove one |
| POST | `/schedules` | CLIENT | Create a repeating pickup |
| GET | `/schedules/mine` | any | The caller's schedules |
| PUT, DELETE | `/schedules/{id}` | owner | Change or remove |
| POST | `/complaints` | CLIENT, COLLECTOR | Report a problem on a request |
| GET | `/complaints/mine` | any | Complaints the caller filed |
| PUT | `/complaints/{id}/resolve` | ADMIN, SUPPORT | Resolve a complaint |

### Staff `/admin`

| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/admin/collections`, `/admin/sewage-requests` | ADMIN, OPERATIONS, SUPPORT, FINANCE | Search every request |
| POST | `/admin/collections`, `/admin/sewage-requests` | ADMIN, OPERATIONS | Create a request for a client |
| PUT | `/admin/{kind}/{id}/assign` | ADMIN, OPERATIONS | Assign a collector |
| PUT | `/admin/{kind}/{id}/status` | ADMIN, OPERATIONS | Force a status |
| PUT | `/admin/{kind}/{id}/quote` | ADMIN, OPERATIONS | Set a price |
| PUT | `/admin/{kind}/{id}/payment-status` | ADMIN, FINANCE | Fix a payment status after reconciliation |
| GET | `/admin/complaints`, `/admin/complaints/{id}` | ADMIN, SUPPORT, OPERATIONS | Review complaints |
| PUT | `/admin/complaints/{id}/status` | ADMIN, SUPPORT | Move a complaint along |
| GET | `/admin/schedules` | ADMIN, OPERATIONS, SUPPORT | Every repeating pickup |
| PUT, DELETE | `/admin/schedules/{id}` | ADMIN, OPERATIONS | Pause, resume or delete |
| GET, DELETE | `/admin/ratings`, `/admin/ratings/{id}` | ADMIN | Review and remove ratings |
| GET | `/admin/users`, `/admin/users/{id}` | staff | The user mirror with activity |
| GET | `/admin/stats`, `/stats/revenue`, `/stats/requests-per-day`, `/stats/collectors`, `/stats/complaints` | staff by report | Dashboard numbers |
| POST | `/users/resync` | ADMIN | Pull the auth directory now |
| GET | `/admin/analytics/overview?days=30` | ADMIN, OPERATIONS, FINANCE | Trends, breakdowns, clients, ratings and the needs attention list for the last 1 to 365 days, each compared with the period before |
| GET | `/admin/ops/live` | ADMIN, OPERATIONS, SUPPORT | Collectors with a live position and every open job, for the admin live map |
| GET | `/admin/system/health` | ADMIN | MongoDB, Redis, RabbitMQ and the auth, wallet, messenger and M-Pesa services, with data sizes |
| GET | `/admin/audit?page=0&size=30` | ADMIN | Every change made through the admin routes, newest first |

`{kind}` is `collections` or `sewage-requests`.

### Maps `/maps`

See [Google Maps and navigation](#google-maps-and-navigation) for what each call returns.

| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/maps/status` | any | Which provider is active |
| GET | `/maps/places/suggest` | any | Address suggestions while typing |
| GET | `/maps/places/details` | any | Coordinates and address for a suggestion |
| GET | `/maps/geocode`, `/maps/geocode/reverse` | any | Address to point and point to address |
| POST | `/maps/directions` | any | Route between two points, with turns and links |
| POST | `/maps/route/optimize` | any | Best order for up to 25 stops |
| GET | `/maps/collections/{id}/directions` | client, collector, staff | Route from where you are to a pickup |
| GET | `/maps/collections/{id}/eta` | client, collector, staff | Where the collector is and when they arrive |
| GET | `/maps/collector/route` | COLLECTOR | The day's open jobs in visiting order |

### Errors

Errors are JSON: `{"message": "..."}` with the status code that fits. `400` bad input or a refused payment, `401` missing or invalid token, `403` wrong role or someone else's request, `404` not found, `429` rate limit (`RATE_LIMIT_REQUESTS_PER_MINUTE` per client IP), `503` the wallet or another service is down.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="google-maps-and-navigation"></a>

## <img src="docs/assets/icons/map.svg" width="30" height="30" align="top" alt=""/> Google Maps and navigation

Every address box, route and ETA in the Garbigo apps goes through this service, so the Google key never leaves the server.

| Provider | When it is used | Cost |
|---|---|---|
| Google Maps Platform | `GOOGLE_MAPS_API_KEY` is set. Places (New) for search, Geocoding, Routes API with waypoint optimisation and live traffic | Billed by Google, with a monthly free credit |
| OpenStreetMap | No key, or Google failed and `MAPS_FALLBACK_TO_OSM=true`. Nominatim for search and geocoding, OSRM for routes | Free, fair use limits on the public servers |
| Straight line estimate | Both routers failed. The answer carries `"estimated": true` | Free |

Every route comes back as a Google encoded polyline with five digits of precision, whichever provider drew it, so the app has one decoder. Results are cached for `MAPS_CACHE_TTL_SECONDS` so repeated searches cost nothing.

### Turn Google on

1. In the Google Cloud console create a project and enable **Places API (New)**, **Geocoding API** and **Routes API**.
2. Create an API key. Restrict it to those three APIs and to your server's IP address.
3. Put it in `.env`: `GOOGLE_MAPS_API_KEY=<your key>`. Restart the service.
4. Check: `GET /api/v1/maps/status` answers `"googleConfigured": true`.

The mobile and web apps need their own keys for drawing the map tiles. Those are separate from this one and are described in the Flutter README. **Never commit a key.** `.env` is ignored by git.

### What the calls do

```bash
TOKEN=...   # from the auth service

# Address suggestions near Nairobi while the user types
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8081/api/v1/maps/places/suggest?q=westlands&lat=-1.2641&lng=36.8021"

# Coordinates and a clean address for the chosen suggestion
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8081/api/v1/maps/places/details?placeId=ChIJ..."

# Route with turns, plus Google Maps, Waze and Apple Maps links
curl -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"origin":{"lat":-1.2921,"lng":36.8219},"destination":{"lat":-1.2641,"lng":36.8021},"mode":"driving"}' \
  http://localhost:8081/api/v1/maps/directions

# Best order for a collector's stops
curl -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"origin":{"lat":-1.2921,"lng":36.8219},"returnToOrigin":false,"stops":[{"id":"a","label":"Stop A","lat":-1.30,"lng":36.80},{"id":"b","label":"Stop B","lat":-1.25,"lng":36.85}]}' \
  http://localhost:8081/api/v1/maps/route/optimize
```

`mode` is `driving`, `walking`, `bicycling` or `transit`. A directions answer holds `distanceMeters`, `durationSeconds`, `polyline`, `legs`, `steps` (instruction, maneuver, distance, polyline), `waypointOrder`, `links` (`google`, `waze`, `apple`, `geo`) and `estimated`.

### Collector tools

* `GET /maps/collector/route?fromLat=..&fromLng=..` takes the collector's jobs in `ASSIGNED`, `ACCEPTED` and `IN_PROGRESS`, orders them (Google optimises waypoints, OSRM uses its trip solver, a nearest neighbour fallback otherwise) and returns the stops with the leg distance and time, plus the road for the whole trip.
* `GET /maps/collections/{id}/eta` reads the collector's live location from the auth service and answers distance, time and the line still to drive. `collectorLocationKnown` is `false` until the collector has shared a position.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="chat-with-the-collector"></a>

## <img src="docs/assets/icons/chat.svg" width="30" height="30" align="top" alt=""/> Chat with the collector

When a client assigns a collector, `PickupChatOpener` asks the [messenger service](https://github.com/peacemakerbill/garbigo-messenger-service) to open a private chat between the two with `POST /internal/chats/direct`, so they can agree access, send a photo of the bin or share a live location. It runs after the assignment is saved, so a messenger that is down never blocks an assignment, and a repeat assignment reuses the same chat.

| Setting | Meaning |
|---|---|
| `MESSENGER_SERVICE_URL` | Address of the messenger, `http://localhost:8082` by default |
| `MESSENGER_CHAT_ON_ASSIGN` | `true` (default) opens the chat on assignment. Set `false` to switch it off |
| `INTERNAL_API_KEY` | Must equal the messenger's value |

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="payments"></a>

## <img src="docs/assets/icons/wallet.svg" width="30" height="30" align="top" alt=""/> Payments

Payment is a call to the [wallet service](https://github.com/peacemakerbill/garbigo-wallet-service): `POST /internal/transfer` moves the quoted price from the client's wallet to the collector's. Set `WALLET_SERVICE_URL` (default `http://localhost:8084`) and make `INTERNAL_API_KEY` identical in both. The wallet is in USD, so keep `PAYMENTS_CURRENCY=USD`. A refused payment marks the request `FAILED` and returns the wallet's own reason as a `400`. An unreachable wallet returns `503` and the request stays `UNPAID`. Staff can correct a status with `PUT /admin/.../payment-status` after checking the ledger.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="configuration-reference"></a>

## <img src="docs/assets/icons/sliders.svg" width="30" height="30" align="top" alt=""/> Configuration reference

Settings are read from environment variables, or from a `.env` file in the folder you run from. `.env.example` lists every one.

### Core

| Variable | Default | What it does |
|---|---|---|
| `SERVER_PORT` | `8081` | HTTP port |
| `MONGODB_URI` | `mongodb://localhost:27017/garbigo_collection` | This service's own database. Do not point it at the auth database |
| `REDIS_HOST`, `REDIS_PORT` | `localhost`, `6379` | The same Redis as the auth service, so revoked tokens are refused here |
| `JWT_SECRET` | none | Base64 secret shared with the auth service |
| `INTERNAL_API_KEY` | none | Shared key for service to service calls |
| `AUTH_SERVICE_URL` | `http://localhost:8080` | Auth service address, for profiles and the directory |
| `CORS_ALLOWED_ORIGINS` | empty | Extra browser origins, comma separated. Any `localhost` port is always allowed |
| `RATE_LIMIT_REQUESTS_PER_MINUTE` | see `.env.example` | Per client IP before `429` |

### Messaging and email

| Variable | Default | What it does |
|---|---|---|
| `RABBITMQ_HOST`, `RABBITMQ_PORT` | `localhost`, `5672` | The broker the auth service publishes to |
| `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD` | see `.env.example` | Broker credentials |
| `RABBITMQ_QUEUE_USER_CREATED` | see `.env.example` | The queue of new accounts, shared with auth |
| `PURGE_QUEUES_ON_STARTUP` | `false` | Set `true` for one restart to drain the queue, then back to `false` |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | Gmail SMTP | Where transactional emails are sent from |
| `APP_NAME`, `APP_URL`, `SUPPORT_EMAIL`, `COMPANY_NAME`, `COMPANY_ADDRESS` | Garbigo values | Branding in the email header and footer |

### Business rules and schedules

| Variable | Default | What it does |
|---|---|---|
| `CANCELLATION_CUTOFF_HOURS` | see `.env.example` | How close to `scheduledAt` a client can still cancel |
| `PAYMENTS_CURRENCY` | `USD` | Currency sent to the wallet. Keep it USD |
| `RECURRING_REQUESTS_RUN_AT_HOUR_UTC`, `..._MINUTE_UTC` | see `.env.example` | When repeating pickups turn into requests (UTC) |
| `USER_DIRECTORY_SYNC_INTERVAL_MINUTES` | see `.env.example` | How often the user mirror is topped up |
| `USER_DIRECTORY_SYNC_ON_STARTUP` | `true` | Pull the directory when the service starts |
| `USER_DIRECTORY_SYNC_STARTUP_RETRY_ATTEMPTS`, `..._DELAY_SECONDS` | see `.env.example` | Retries while the auth service is still starting |

### Messenger and maps

| Variable | Default | What it does |
|---|---|---|
| `MESSENGER_SERVICE_URL` | `http://localhost:8082` | Messenger address |
| `MESSENGER_CHAT_ON_ASSIGN` | `true` | Open a chat when a collector is assigned |
| `C2B_SERVICE_URL` | `http://localhost:8090` | M-Pesa service address, used only by the admin system health check |
| `ADMIN_AUDIT_RETENTION_DAYS` | `365` | Days to keep admin audit entries. `0` keeps them forever |
| `GOOGLE_MAPS_API_KEY` | empty | Server key. Empty means OpenStreetMap only |
| `MAPS_FALLBACK_TO_OSM` | `true` | Answer from OpenStreetMap when Google is missing or fails |
| `MAPS_OSM_ENABLED` | `true` | Allow OpenStreetMap at all |
| `NOMINATIM_URL`, `OSRM_URL` | the public servers | Use your own before real traffic |
| `MAPS_COUNTRY` | `ke` | Two letter country code place search is limited to. Empty for the world |
| `MAPS_LANGUAGE` | `en` | Language of addresses and turn instructions |
| `MAPS_TIMEOUT_SECONDS` | see `.env.example` | Per provider call |
| `MAPS_CACHE_TTL_SECONDS` | see `.env.example` | How long a repeated search or route is served from memory |

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="data-model"></a>

## <img src="docs/assets/icons/database.svg" width="30" height="30" align="top" alt=""/> Data model

| Collection | Holds | Key fields |
|---|---|---|
| `collection_requests` | Pickups | `clientId`, `collectorId`, `wasteType`, `status`, `paymentStatus`, `scheduledAt`, `location`, `quotedPrice`, `confirmedAt` |
| `sewage_requests` | Septic services | the same, plus `tankVolumeLiters`, `urgency`, `accessNotes` |
| `recurring_schedules` | Standing arrangements | `clientId`, `frequency`, `dayOfWeek`, `wasteTypes`, `active` |
| `saved_locations` | A client's saved addresses | `clientId`, `label`, `location` |
| `complaints` | Problems raised on a request | `requestId`, `reporterId`, `category`, `status` |
| `ratings` | Stars and comments for collectors | `requestId`, `collectorId`, `stars` |
| `user_summaries` | The read only user mirror | `id`, `email`, `name`, `role`, `active` |

`location` is embedded: `locationName`, `address`, `landmark`, `city`, `latitude`, `longitude` and a GeoJSON `coordinates` point with a `2dsphere` index, which powers the "nearby" queries.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="project-structure"></a>

## <img src="docs/assets/icons/folder.svg" width="30" height="30" align="top" alt=""/> Project structure

```text
src/main/java/com/garbigo/collection
  admin        Admin command centre: analytics, live operations, system health, audit log
  client       Feign clients for auth, wallet and messenger
  config       Security, Mongo, Redis, RabbitMQ, Feign, mail, OpenAPI, console
  controller   REST controllers for pickups, septic, schedules, complaints and the admin API
  dto          Request and response payloads
  exception    CustomException, NotFoundException and the JSON error handler
  maps         Google and OpenStreetMap clients, route optimiser, polylines, deep links, MapsController
  messaging    RabbitMQ listeners and PickupChatOpener
  model        Documents and enums
  repository   Spring Data MongoDB repositories
  scheduling   RecurringScheduleRunner and UserDirectorySyncRunner
  security     JwtFilter, JwtUtil, RateLimitFilter, CallerRoles
  service      Business rules
  util         Query builders, job status rules, email assets
src/main/resources
  application.yml, banner.txt, templates (email), static/console
postman/       Collection and environment
test-client/   Standalone console
```

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="console-and-postman"></a>

## <img src="docs/assets/icons/terminal.svg" width="30" height="30" align="top" alt=""/> Console and Postman

**Console.** Start the service and open <http://localhost:8081/console/>. It is one static page with ten themes, a live health check, an endpoint explorer built from this service's controllers, and panels for the common tasks. It also simulates the client and staff pickup screens of the Flutter app. A standalone copy in `test-client/collection-console.html` opens without the service running.

<img src="docs/assets/console.png" width="100%" alt="The Garbigo collection console"/>

**Postman.** Import both files from [`postman/`](postman/): `garbigo-collection-service.postman_collection.json` and `garbigo-collection-local.postman_environment.json`. Fill in the blank credentials in the environment. They are blank on purpose and must never be committed.

**CORS.** Browser calls from any `localhost` or `127.0.0.1` port are accepted, which covers `flutter run -d web-server` and the console. Add other origins with `CORS_ALLOWED_ORIGINS`.

**Ports used locally.**

| Service | Port |
|---|---|
| Auth | 8080 |
| Collection | 8081 |
| Messenger | 8082 |
| Wallet | 8084 |
| C2B Hakikisha | 8090 |

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="security"></a>

## <img src="docs/assets/icons/shield.svg" width="30" height="30" align="top" alt=""/> Security

* Tokens are verified with the auth service's secret and checked against the shared Redis revocation list, so logging out in one place logs out everywhere.
* Role rules sit on each endpoint with `@PreAuthorize`. A request can only be read by its client, its collector or staff.
* Service to service calls need `X-Internal-Api-Key`. Compare it in constant time and rotate it by changing the same value in every service.
* The rate limiter answers `429` per client IP.
* The Google key is server side only. Restrict it by IP and API in Google Cloud.
* The repository must never hold real secrets. Keep them in `.env`, which git ignores, and share only `.env.example`.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="troubleshooting"></a>

## <img src="docs/assets/icons/bug.svg" width="30" height="30" align="top" alt=""/> Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| `401` on every call | `JWT_SECRET` differs from the auth service, or the token expired. Sign in again and compare the two secrets |
| A logged out token still works | `REDIS_HOST` points at a different Redis than the auth service |
| Startup fails with a RabbitMQ error | The broker is not running or the credentials are wrong. Check `RABBITMQ_*` and that port `5672` answers |
| Assigning a collector works but there is no chat | The messenger is down or `INTERNAL_API_KEY` differs. The assignment is never blocked, so check the messenger log |
| `GET /maps/status` says `googleConfigured: false` | `GOOGLE_MAPS_API_KEY` is empty or the service was not restarted after editing `.env` |
| Maps answers come from OpenStreetMap although a key is set | Google refused the call. Check that Places API (New), Geocoding API and Routes API are enabled and that the key is not restricted to another IP |
| `"estimated": true` on a route | Both routers failed. Check network access to `router.project-osrm.org` or your own `OSRM_URL` |
| ETA says `collectorLocationKnown: false` | The collector has not shared a live location yet. The app sends it while the collector is on a job |
| Pay returns `503` | The wallet service is down or `WALLET_SERVICE_URL` is wrong |
| Pay returns `400` with a reason | The wallet refused: low balance, wrong currency or a blocked account. Read the message |
| The user list is empty | The mirror has not synced. Check the auth service is up and call `POST /api/v1/users/resync` as an admin |
| Compile error about Jackson | The service uses Spring Boot 4 and Jackson 3, imports start with `tools.jackson`. Do not mix in `com.fasterxml` types |

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="roadmap"></a>

## <img src="docs/assets/icons/compass.svg" width="30" height="30" align="top" alt=""/> Roadmap

* Push notifications for assignment and arrival.
* Automatic collector matching by distance, rating and load.
* Photo proof of collection.
* Route replay and trip history for collectors.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="contributing"></a>

## <img src="docs/assets/icons/git.svg" width="30" height="30" align="top" alt=""/> Contributing

1. Fork the repository and create a branch: `git checkout -b feature/short-name`.
2. Make the change and keep it small and focused. Match the style of the code around it.
3. Build before you push. For the Java services run `./mvnw -q -DskipTests compile`; for the Flutter app run `flutter analyze`.
4. Write a commit message that says what changed and why, in the imperative: `Add route optimisation to collector trips`.
5. Open a pull request against `main` and describe how you tested it.

Never commit secrets. Keep keys in `.env` files that are ignored by git, and share only the `.env.example` template.

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<a id="author"></a>

## <img src="docs/assets/icons/user.svg" width="30" height="30" align="top" alt=""/> Author

**Bill Graham Peacemaker**, Nairobi, Kenya. Backend and mobile engineer building the Garbigo smart waste platform.

[![GitHub](https://img.shields.io/badge/GitHub-peacemakerbill-181717?style=flat-square&logo=github&logoColor=white)](https://github.com/peacemakerbill)

Questions, bug reports and ideas are welcome as [issues](https://github.com/peacemakerbill/garbigo-collection-service/issues).
