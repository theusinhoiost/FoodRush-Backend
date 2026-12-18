# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- **Per-Store Delivery Fee per Km, Max Delivery Radius & SQL Nearby Search (`db/migration/V29__add_delivery_fee_per_km_and_max_radius_to_restaurants.sql`, `model/Restaurant`, `repository/RestaurantRepository`, `service/DeliveryCalculationService`, `service/RestaurantService`):**
  - Added configurable `fee_per_km` (default `1.50`) and nullable `max_delivery_radius_km` columns to `restaurants`, plus composite index `idx_restaurants_lat_lon` on `(latitude, longitude)`.
  - Replaced in-memory `findAll()` filtering in `DeliveryCalculationService.findNearbyRestaurants()` with a native PostgreSQL bounding-box + Haversine query (`ORDER BY distance ASC`).
  - Enforced per-restaurant `maxDeliveryRadiusKm` in `DeliveryCalculationService.calculateEstimate()` (automatically covering both `/restaurants/{id}/delivery-estimate` and order checkout).
  - Added `min_order_value` (`db/migration/V30__add_min_order_value_to_restaurants.sql`) and enforced minimum order subtotal in `OrderService.create()` before applying coupons.
  - Updated `DeliveryCalculationServiceTest` with tests for custom `feePerKm`, max radius rejection, and SQL nearby delegation.
- **Coupons System — Store & Global Platform Coupons (`db/migration/V28__create_coupons_tables.sql`, `model/Coupon`, `model/CouponUsage`, `service/CouponService`, `controller/CouponController`, `service/OrderService`):**
  - Added `coupons` and `coupon_usages` tables plus `orders.coupon_code` and `orders.discount_amount`, supporting both store-owned coupons (`RESTAURANT`/`ADMIN`) and global platform coupons (`ADMIN` only, `restaurant_id IS NULL`).
  - Supported `PERCENTAGE` (with optional `maxDiscount` cap), `FIXED`, and `FREE_DELIVERY` discount types, minimum order value, start/expiration windows, global `maxUses`, and per-user `maxUsesPerUser`.
  - Enforced server-side revalidation with pessimistic row locking (`FOR UPDATE`) in `OrderService.create()` and automatic quota release on order cancellation.
  - Seeded sample coupons (`FOODRUSH10` global and `BURGER15` store) and added unit tests in `CouponServiceTest`.
- **Strong Password Policy & Seed Reset (`validation/StrongPassword`, `db/migration/V26__update_seed_passwords_to_strong_policy.sql`):**
  - Added `@StrongPassword` constraint (minimum 8 characters, at least 1 uppercase letter and 1 special character) to `UserRequestDTO` and `ResetPasswordRequestDTO` while keeping `/auth/login` backward-compatible.
  - Added Flyway migration `V26` resetting all seeded mock accounts to the new strong password `FoodRush@2026`.
  - Allowed restaurants to open/close without requiring prior Mercado Pago connection (now that Pay on Delivery is supported).
  - Added `StrongPasswordValidatorTest` and updated `RestaurantServiceTest`.
- **Menu Categories (Drinks, Sides, Desserts, Combos) & Buildable Half-and-Half Pizzas (`db/migration/V25__add_menu_categories_drinks_and_pizza_support.sql`, `enums/MenuCategory`, `enums/PizzaPricingRule`, `enums/ComplementGroupType`, `service/MenuService`, `service/OrderService`):**
  - Added `category` (`MAIN`, `PIZZA`, `SIDE`, `DRINK`, `DESSERT`, `COMBO`), `alcoholic` (`+18` flag for beverages), and `pizza_pricing_rule` (`HIGHEST_PRICE`, `AVERAGE_PRICE`) to `menu_items`, `max_flavors` and `slices` to `menu_item_sizes`, and `group_type` (`STANDARD`, `FLAVOR`, `CRUST`) to `complement_groups`.
  - Updated `OrderService.create()` to validate pizza flavor limits per size, compute half-and-half / multi-flavor pricing by `HIGHEST_PRICE` or `AVERAGE_PRICE` on the server, add crust/standard add-ons on top, and format kitchen/order flavor names (`1/2 ...`, `1/3 ...`).
  - Seeded realistic drinks (`Coca-Cola Original`, `Guaraná Antarctica`) and buildable pizza flavors/crusts on seeded restaurants via Flyway `V25`.
  - Added unit tests in `PizzaAndCategoryOrderTest`.
- **Future Architecture Roadmap (`docs/architecture/FUTURE_CQRS_AND_READ_WRITE_SPLITTING.md`):**
  - Documented the phased evolution plan for PostgreSQL Read/Write Splitting (`AbstractRoutingDataSource` + Read Replica) and full Polyglot CQRS projections powered by the Transactional Outbox Pattern + RabbitMQ.
- **Multiple Saved User Addresses & Default Address (`db/migration/V23__add_user_addresses_table.sql`, `model/UserAddress`, `service/UserAddressService`, `controller/UserAddressController`):**
  - Added `user_addresses` table with automatic backfill of existing users' primary addresses and endpoints `GET/POST /users/me/addresses`, `PATCH /users/me/addresses/{id}/default`, and `DELETE /users/me/addresses/{id}`.
  - Supports hybrid addresses (with CEP or manual without CEP) and automatically syncs the default address with `users.address_id`.
  - Added unit tests in `UserAddressServiceTest`.
- **Pagination (`Pageable`) & SQL Scalability Indexes (`db/migration/V22__add_scalability_indexes.sql`, `dto/response/PageResponseDTO`, `AdminController`, `OrderController`, `RestaurantController`):**
  - Added composite database indexes on `orders (customer_id, created_at DESC)`, `orders (restaurant_id, status, created_at DESC)`, `menu_items (restaurant_id, available)`, and `users (role, active)`.
  - Added stable `PageResponseDTO<T>` and paginated endpoints: `GET /admin/restaurants/paged`, `GET /admin/users/paged`, `GET /restaurants/paged`, `GET /orders/customer/{customerId}/paged`, and `GET /orders/restaurant/{restaurantId}/paged` (capped at max 100 items per page).
  - Replaced in-memory `orderRepository.findAll()` loop in `AdminService.getMetrics()` with direct SQL aggregation (`OrderRepository.sumPlatformCommissionFees()`).
  - Added unit tests in `PaginationAndMetricsTest`.
- **Pay on Delivery (Cash with Change & Card Machine on Delivery) (`db/migration/V21__add_order_payment_method_and_change.sql`, `enums/OrderPaymentMethod`, `service/OrderService`):**
  - Added `payment_method` (`ONLINE`, `CASH_ON_DELIVERY`, `CARD_ON_DELIVERY`) and `change_for` columns to `orders` and exposed them on `OrderCreateRequestDTO` and `OrderResponseDTO`.
  - Allowed pay-on-delivery orders without requiring prior Mercado Pago OAuth connection, validating `changeFor >= total` for cash orders, starting directly in `PAID` status, and publishing `OrderStatusChangedEvent` so KDS alerts fire immediately.
  - Added unit tests in `OrderPayOnDeliveryTest`.
- **Hybrid Billing (Commission vs. Monthly Pix Subscription) & Automatic 30-Day Free Trial (`db/migration/V20__add_restaurant_billing_and_subscriptions.sql`, `service/RestaurantSubscriptionService`, `controller/RestaurantSubscriptionController`, `service/AdminService`, `controller/AdminController`):**
  - Added `billing_model` (`COMMISSION` | `SUBSCRIPTION`), `monthly_fee`, `subscription_status` (`TRIAL` | `ACTIVE` | `PAST_DUE` | `CANCELED`), `subscription_expires_at`, and `restaurant_invoices` table.
  - Automatically grants 30 days free `TRIAL` (0% commission) on new restaurant creation; skips Mercado Pago `application_fee` during active trial or on `SUBSCRIPTION` plan.
  - Added `GET /restaurants/{id}/billing`, `POST /restaurants/{id}/billing/pix-invoice` (with automatic Mercado Pago webhook confirmation via `SUB:<invoiceId>`), `PATCH /admin/restaurants/{id}/billing`, and `POST /admin/restaurants/{id}/extend-trial?days=30`.
  - Added unit tests in `RestaurantBillingAndTrialTest`.
- **Web Push (VAPID), Unified WhatsApp Notifications & 6-Digit WhatsApp OTP Password Recovery (`db/migration/V19__add_push_subscriptions_and_password_reset_tokens.sql`, `service/WebPushService`, `service/WhatsAppNotificationService`, `service/PasswordResetService`):**
  - Added VAPID Web Push subscription endpoints under `/notifications/push/*` and automatic dispatch alongside SSE.
  - Added unified WhatsApp notification service supporting `evolution`, `meta`, and safe `none` fallback mode.
  - Added `POST /auth/forgot-password` and `POST /auth/reset-password` with 6-digit BCrypt-hashed OTP, 10-minute expiration, and 5-attempt lockout.
- **Restaurant Operating Hours, Scheduled Closures & Hybrid Addresses (`V17`, `V18`):**
  - Made address `cep` optional for rural/unmapped areas and added weekly operating hours + date-range closures for restaurants.

- **Updated Mock Data Seed Migration (`db/migration/V14__update_mock_data_for_new_features.sql`):**
  - Updated seeded restaurants (`FoodRush Burger Artesanal` and `Pizzaria Bella Napoli`) with test Mercado Pago collector IDs (`mp_connected = TRUE`) so order/checkout flows work out-of-the-box on fresh databases while still allowing real OAuth reconnection.
  - Added realistic low-stock alert seed examples (`initial_stock`, `stock_quantity`, `low_stock_alert_percent`) and a sample `CANCELLED` order with cancellation audit fields (`cancellation_reason`, `cancelled_by`, `cancelled_at`).

- **Mercado Pago Connect Real OAuth Token Exchange (`service/MercadoPagoOAuthClient`, `service/PaymentService`, `config/MercadoPagoConfiguration`, `dto/response/MercadoPagoOAuthTokenResponseDTO`):**
  - Implemented real Mercado Pago OAuth `POST /oauth/token` authorization code exchange (`grant_type=authorization_code`) and token refresh (`grant_type=refresh_token`) via `MercadoPagoOAuthClient` using Spring `RestClient`.
  - Updated `POST /api/v1/payments/connect/callback` to exchange the OAuth `code` and persist the seller's real `mpAccessToken`, `mpRefreshToken`, and `mpCollectorId` (`user_id`) on the `Restaurant` entity, enabling real Marketplace Split Payments with `application_fee`.
  - Updated `GET /api/v1/payments/connect/authorize-url` to validate `MERCADOPAGO_CLIENT_ID` configuration and URL-encode `redirect_uri`.
  - Enhanced `POST /api/v1/payments/webhook` to query payment details using the connected restaurant's seller `mpAccessToken` first (with automatic platform fallback), preventing 403/404 errors on split payment webhook lookups.
  - Enforced mandatory Mercado Pago OAuth connection (`Restaurant.hasMercadoPagoSplitReady()`) before a restaurant can open (`toggleOpenStatus` / `patch`) or accept orders (`OrderService.create`), automatically closing the restaurant (`isOpen = false`) and evicting the `restaurants` cache on Mercado Pago disconnect so all payouts remain 100% automated via split payments.
  - Preserved presigned `imageUrl` and `bannerUrl` in `PaymentService` connect/disconnect responses (`quickConnectMpAccount`, `connectMpAccount`, `disconnectMpAccount`) so restaurant visual identity images are not cleared on the profile page.
  - Gated sandbox 1-click quick-connect (`POST /api/v1/payments/connect/quick-connect/{restaurantId}`) behind `MERCADOPAGO_ALLOW_QUICK_CONNECT` (default `false` for production safety) and exposed `allowQuickConnect` via `GET /api/v1/payments/config`.
- **Configurable Low-Stock Percentage Alerts & Order Cancellation with Automatic Mercado Pago Refund (`db/migration/V12__add_stock_alerts_and_order_cancellation.sql`, `service/MenuService`, `service/OrderService`, `service/PaymentRefundService`):**
  - Added Flyway migration `V12` adding `initial_stock` and `low_stock_alert_percent` to `menu_item_sizes` and `cancellation_reason`, `cancelled_by`, and `cancelled_at` to `orders`.
  - Added `PATCH /api/v1/menu-items/sizes/{sizeId}/stock` and exposed `initialStock`, `lowStockAlertPercent`, `stockPercent`, and `lowStock` on `MenuItemSizeDetailDTO`.
  - Added `POST /api/v1/orders/{id}/cancel` enforcing a 5-minute cancellation window for customers and mandatory cancellation reasons for restaurant owners/admins, automatically restoring ordered size stock and triggering Mercado Pago refunds via `PaymentRefundService`.
  - Added unit tests in `MercadoPagoOAuthClientTest`, `PaymentServiceTest`, `RestaurantServiceTest`, and `OrderServiceTest` covering OAuth code exchange, error handling, authorize URL generation, split-payment webhook lookup, and mandatory connection enforcement.

- **S3 / Railway Bucket Image Upload & Presigned URLs (`config/S3Config`, `config/StorageProperties`, `service/S3StorageService`, `controller/UserController`, `db/migration/V8__add_image_key_columns.sql`):**
  - Integrated AWS SDK for Java v2 (`software.amazon.awssdk:s3:2.29.52`) configured for S3-compatible Railway Storage Buckets with automatic fallback (`NoOpStorageService`) when storage credentials are not set.
  - Added Flyway migration `V8__add_image_key_columns.sql` introducing `image_key` to `restaurants`, `menu_items`, and `users`.
  - Added magic-byte image validation (`ImageValidationUtil`) enforcing JPEG, PNG, and WebP formats up to 5 MB and generating unique UUID object keys per entity.
  - Added image upload and removal endpoints:
    - `PATCH /api/v1/restaurants/{id}/image` & `DELETE /api/v1/restaurants/{id}/image`
    - `PATCH /api/v1/menu-items/{id}/image` & `DELETE /api/v1/menu-items/{id}/image`
    - `GET /api/v1/users/me`, `PATCH /api/v1/users/me/image` & `DELETE /api/v1/users/me/image`
  - Exposed temporary presigned GET URLs (`imageUrl`) on `RestaurantResponseDTO`, `MenuItemResponseDTO`, and `UserResponseDTO`, with automatic cleanup of replaced/deleted images.
  - Added RFC 7807 `ProblemDetail` handlers for `MaxUploadSizeExceededException` (413) and `MissingServletRequestPartException` (400) in `GlobalExceptionHandler`.
  - Added local **RustFS** (`docker.io/rustfs/rustfs:latest`) to `docker-compose.yml` bound strictly to `127.0.0.1:9000`, with Console proxied via Nginx at `/storage/` and optional `STORAGE_AUTO_CREATE_BUCKET=true` for offline local testing alongside production Railway Storage Bucket support.
  - Added Flyway migration `V9__seed_mock_images.sql` populating default mock avatar, restaurant, and dish images for all seeded test accounts and catalog items, with direct URL passthrough in `StorageService` until replaced by real bucket uploads.
  - Added Flyway migration `V10__add_banner_key_to_restaurants.sql` introducing `banner_key` / `bannerUrl` for restaurant cover/background images (with seeded mock banners) and REST endpoints `PATCH /api/v1/restaurants/{id}/banner` & `DELETE /api/v1/restaurants/{id}/banner`.

### Security
- **Mercado Pago Webhook HMAC-SHA256 Signature Verification (`security/MercadoPagoWebhookSignatureValidator`, `controller/PaymentController`):**
  - Added constant-time HMAC-SHA256 verification of Mercado Pago's `x-signature` and `x-request-id` headers using `MERCADOPAGO_WEBHOOK_SECRET` (`mercadopago.webhook-secret`), rejecting forged or tampered webhooks with `401 Unauthorized` when configured (while remaining optional for unconfigured local/test environments).
  - Added unit tests in `MercadoPagoWebhookSignatureValidatorTest` and `PaymentControllerTest`.

- **Reversible Column Encryption for Mercado Pago OAuth Tokens & User CPF (`security/DataEncryptionService`, `security/EncryptedStringConverter`, `security/SensitiveDataBackfillRunner`, `db/migration/V13__encrypt_sensitive_columns_and_add_cpf_hash.sql`):**
  - Implemented AES-256-GCM authenticated encryption (12-byte random IV, 128-bit GCM tag, `enc:v1:` prefix) transparently applied via JPA `@AttributeConverter` to `Restaurant.mpAccessToken`, `Restaurant.mpRefreshToken`, and `User.cpf` using dedicated `DATA_ENCRYPTION_KEY`.
  - Added deterministic HMAC-SHA256 blind-index column `users.cpf_hash` (with `UNIQUE` constraint via Flyway `V13`) to preserve CPF uniqueness checks without storing plaintext CPFs.
  - Added `SensitiveDataBackfillRunner` to transparently encrypt legacy plaintext rows and populate `cpf_hash` on startup.
  - Added unit tests in `DataEncryptionServiceTest` verifying AES-256-GCM round-trip, unique IVs, tamper detection, legacy plaintext compatibility, and CPF blind-index hashing.

- **Image Upload & Storage Hardening (`util/ImageValidationUtil`, `service/MenuService`, `service/RestaurantService`, `docker/nginx/nginx.conf`):**
  - Re-encoded uploaded JPEG and PNG images via `ImageIO` (with pre-decode pixel dimension bounds of `4096x4096` / 16 MP to prevent decompression bombs), stripping EXIF/metadata and neutralizing polyglot payloads and corrupt header-only files.
  - Added strict WebP RIFF container validation in `ImageValidationUtil`, rejecting trailing polyglot bytes, unknown chunks, and oversized dimensions while stripping `EXIF` and `XMP ` metadata chunks and clearing `VP8X` metadata flags.
  - Enforced fail-closed restaurant ownership validation in `MenuService` and `RestaurantService` so null or blank `authenticatedEmail` values throw `AccessDeniedException` unless the caller holds `ROLE_ADMIN`.
  - Restricted Nginx `/storage/` and `/storage` routes (local RustFS Console) to loopback and private network ranges (`127.0.0.1`, `::1`, RFC 1918) with `deny all`.

### Fixed
- **WebPushService Jackson 3 Bean Injection (`service/WebPushService`):**
  - Switched `WebPushService` from Jackson 2 (`com.fasterxml.jackson.databind.ObjectMapper`) to Spring Boot 4's auto-configured Jackson 3 (`tools.jackson.databind.ObjectMapper`), resolving the `NoSuchBeanDefinitionException` startup crash in production.

- **Seeded Restaurant Ownership, Mercado Pago Test State & Startup Cache Eviction (`db/migration/V16__reset_mock_accounts_and_restaurants.sql`, `security/SensitiveDataBackfillRunner`):**
  - Added Flyway migration `V16` assigning dedicated owners to `FoodRush Burger Artesanal` (`restaurante@foodrush.com`, keeping mock images, pre-connected with Mercado Pago test collector ID, and open) and `Pizzaria Bella Napoli` (`pizzaria@foodrush.com`, clean state with no mock images/banner/avatar, disconnected, and closed for S3 bucket upload and OAuth flow testing).
  - Updated `SensitiveDataBackfillRunner` to automatically clear `restaurants`, `restaurant_menu`, and `users` Redis caches on startup so deploys never serve stale pre-migration payloads.

- **Seeded Order Status Enum Spelling (`db/migration/V15__fix_seeded_canceled_order_status.sql`):**
  - Added Flyway migration `V15` updating the seeded cancelled order status from `CANCELLED` to `CANCELED` to match the `OrderStatus` enum.

- **Zero-Downtime AES-256-GCM Encryption Key Rotation on Startup (`security/DataEncryptionService`, `security/SensitiveDataBackfillRunner`):**
  - Added automatic fallback decryption in `DataEncryptionService` using the `JWT_SECRET`-derived AES key when a dedicated `DATA_ENCRYPTION_KEY` is configured after rows were previously encrypted with the fallback key, preventing `AEADBadTagException` startup crashes.
  - Updated `SensitiveDataBackfillRunner` to inspect raw database columns via `JdbcTemplate`, transparently re-encrypt legacy plaintext or fallback-key-encrypted `users.cpf` and `restaurants.mp_access_token`/`mp_refresh_token` rows with the primary `DATA_ENCRYPTION_KEY`, recompute `users.cpf_hash` with the new HMAC key, and isolate per-row errors so startup is never blocked.
  - Added unit test in `DataEncryptionServiceTest` verifying transparent fallback decryption and re-encryption rotation.

- **Podman & Rootless Compose Compatibility (`docker-compose.yml`, `Dockerfile`, `docker/nginx/nginx.conf`, `.env.example`):**
  - Replaced short image names with fully-qualified `docker.io` registry paths across all `docker-compose.yml` services (`nginx`, `postgres`, `redis`, `rabbitmq`, `prometheus`, `grafana`, `rustfs`) and `Dockerfile` base images (`eclipse-temurin`) to satisfy Podman short-name resolution enforcement.
  - Updated default `NGINX_PORT` from `80` to `8081` (unprivileged port `>= 1024`) for out-of-the-box rootless Podman support, and propagated `${NGINX_PORT:-8081}` to Prometheus `--web.external-url` and Grafana `GF_SERVER_ROOT_URL`.
  - Added `:ro,z` bind mount options for SELinux compatibility and defined an explicit `foodrush_net` bridge network for consistent inter-container DNS resolution under Podman and Docker.
  - Added `absolute_redirect off;` to `docker/nginx/nginx.conf` so relative redirects (e.g., `/rabbitmq` -> `/rabbitmq/`, `/storage` -> `/storage/`) preserve custom host ports.

- **Mandatory Complement Groups Validation (`service/OrderService`):**
  - Added strict validation in `OrderService.create()` verifying that mandatory complement groups (`required = true` or `minQuantity > 0`) have sufficient selections before placing an order.
  - Enforced `maxQuantity` upper limits per complement group to prevent exceeding maximum allowed add-ons.
  - Added validation ensuring that selected complements belong to the specified menu item.
  - Added unit test cases in `OrderServiceTest` confirming that orders without mandatory complements are rejected with a 422 BusinessException.

- **Hibernate MultipleBagFetchException on Order Details (`repository/OrderRepository`, `model/Order`, `model/OrderItem`):**
  - Resolved `MultipleBagFetchException: cannot simultaneously fetch multiple bags: [com.foodrush.api.model.OrderItem.complements, com.foodrush.api.model.Order.items]` in `OrderRepository.findByIdWithDetails`.
  - Refactored query to fetch singular `@ManyToOne` associations (`customer`, `restaurant`, `item.menuItem`, `item.size`) and a single bag (`items`).
  - Added `@BatchSize(size = 50)` on `Order.items` and `OrderItem.complements` to eliminate N+1 queries during lazy loading of order item complements.

### Fixed
- **Mercado Pago Split Payment Application Fee Resilience (`service/PaymentService`):**
  - Resolved Mercado Pago API error 2059 (`You cannot use application_fee with this payment`) by strictly conditioning `applicationFee` to restaurants possessing valid seller OAuth access tokens (`mpAccessToken`).
  - Added automatic fallback retry without `applicationFee` if Mercado Pago rejects the split parameter, ensuring Pix QR codes and Credit Card payments are never blocked.
  - Added customer CPF fallback (`52998224725`) to satisfy Mercado Pago Brasil Pix identification requirement.

### Added
- **Restaurant Role Order Placement Restriction (`service/OrderService`):**
  - Added validation in `OrderService.create()` preventing users with role `RESTAURANT` from placing delivery orders (`Restaurant accounts cannot place orders`).
  - Added unit test in `OrderServiceTest` verifying that `RESTAURANT` users receive a `422 BusinessException` if attempting to order.

### Added
- **Superadmin Management & Analytics (`service/AdminService`, `controller/AdminController`):**
  - Added Superadmin endpoints under `/api/v1/admin` secured with `@PreAuthorize("hasRole('ADMIN')")`.
  - Added `GET /api/v1/admin/restaurants` returning all registered restaurants, owner details, Mercado Pago Connect status, and commission rates.
  - Added `PATCH /api/v1/admin/restaurants/{id}/commission` allowing administrators to adjust individual restaurant commission percentages (0.00% - 100.00%).
  - Added `GET /api/v1/admin/users` and `PATCH /api/v1/admin/users/{id}/toggle-status` for administrative user and customer account oversight.
  - Added `GET /api/v1/admin/metrics` calculating platform Gross Merchandise Value (GMV), total FoodRush split fees retained, connected restaurant count, and order volumes.
  - Added comprehensive test suites in `AdminServiceTest` and `AdminControllerTest` (77 tests passing).
- **Mercado Pago Connect Split Payment Integration (`db/migration/V7__add_mp_split_and_commission_to_restaurants.sql`, `service/PaymentService`, `controller/PaymentController`):**
  - Added migration `V7` introducing `commission_rate` (default 10.00%), `mp_collector_id`, `mp_access_token`, `mp_refresh_token`, and `mp_connected` to `restaurants`.
  - Added automatic split payment application fee (`requestBuilder.applicationFee(marketplaceFee)`) to Pix and Credit Card payment requests.
  - Added OAuth Connect endpoints `GET /api/v1/payments/connect/authorize-url`, `POST /api/v1/payments/connect/callback`, and `DELETE /api/v1/payments/connect/disconnect/{restaurantId}` for restaurant partners.

### Fixed
- **Order Status Enum Alignment & Database Migration (`enums/OrderStatus`, `service/OrderService`, `db/migration/V6__fix_confirmed_order_status.sql`):**
  - Added `CONFIRMED` to `OrderStatus` enum and exhaustive switch transition validation in `OrderService` to prevent `500 Internal Server Error` on customer orders endpoint.
  - Added Flyway migration `V6__fix_confirmed_order_status.sql` updating any legacy seed data from `CONFIRMED` to `PAID`.

### Added
- **Mercado Pago Checkout Transparente (Credit Card) (`service/PaymentService`, `controller/PaymentController`, `db/migration/V5__add_card_details_to_payments.sql`):**
  - Added support for Credit Card payments with tokenized cards and installments (`PaymentMethod.CREDIT_CARD`).
  - Added migration `V5__add_card_details_to_payments.sql` storing `installments`, `card_last_four`, and `card_brand`.
  - Added REST endpoint `POST /api/v1/payments/orders/{orderId}/card` validating order ownership and processing card charge via Mercado Pago SDK.
  - Added public configuration endpoint `GET /api/v1/payments/config` returning the active `publicKey` for frontend SDK initialization.
  - Added unit test coverage in `PaymentServiceTest` and `PaymentControllerTest` (67 tests passing).
- **Mercado Pago Checkout Transparente (Pix) & Webhook Integration (`com.mercadopago:sdk-java:3.7.0`, `service/PaymentService`, `controller/PaymentController`, `db/migration/V4__create_payments_table.sql`):**
  - Integrated official **Mercado Pago Java SDK 3.7.0** (`PaymentClient`) for Checkout Transparente Pix payments.
  - Added database migration `V4__create_payments_table.sql` with foreign key relationship to `orders`, tracking `payment_method`, `status`, `amount`, Pix Copia e Cola `qr_code`, base64 image `qr_code_base64`, and Mercado Pago `external_id`.
  - Added REST endpoints in `PaymentController`:
    - `POST /api/v1/payments/orders/{orderId}/pix`: Generates Pix payment for orders in `CREATED` status with 30-minute expiration, returns Pix payload and QR code base64 image, and reuses pending payments idempotently.
    - `GET /api/v1/payments/orders/{orderId}`: Retrieves payment status and QR code with authorization checks (Customer, Restaurant Owner, or Admin).
    - `POST|GET /api/v1/payments/webhook`: Public webhook / IPN callback endpoint receiving asynchronous payment updates.
  - Implemented automatic order lifecycle progression in `PaymentService`: when Mercado Pago marks a payment as `approved`, the associated Order is automatically transitioned to `PAID`, triggering the RabbitMQ `order.paid` event to kitchen and timeline queues.
  - Added configuration properties in `application.yml` and `.env.example` (`MERCADOPAGO_ACCESS_TOKEN`, `MERCADOPAGO_PUBLIC_KEY`, `MERCADOPAGO_WEBHOOK_SECRET`, `MERCADOPAGO_NOTIFICATION_URL`).
  - Added full unit test suites `PaymentServiceTest` and `PaymentControllerTest` covering Pix creation, validation, authorization, and webhook status transitions (65 tests passing across the project).
- **Explicit Production Vercel Origin Authorization (`config/SecurityConfig`, `application.yml`, `.env.example`):**
  - Added explicit CORS authorization for `https://food-rush-web.vercel.app` in `cors.allowed-origin-patterns` alongside `localhost` and `railway` domains.
- **Dynamic CORS Origin Pattern Resolution (`config/SecurityConfig`, `application.yml`, `.env.example`):**
  - Configured `cors.allowed-origin-patterns` (`CORS_ALLOWED_ORIGIN_PATTERNS`) to automatically allow web frontends from Vercel (`https://*.vercel.app`) and Railway (`https://*.up.railway.app`) in addition to local development origins (`http://localhost:*`, `http://127.0.0.1:*`), eliminating cross-origin resource sharing errors when connecting cloud frontends.
- **Redis Password Authentication Support (`application.yml`, `.env.example`):**
  - Added support for `spring.data.redis.password` (`${REDIS_PASSWORD:}`) to support managed Redis cloud instances (such as Railway or cloud providers requiring auth) while remaining optional for local Docker Compose development.
- **Dynamic Cloud Server Port Resolution (`application.yml`):**
  - Updated `server.port` to `${PORT:8080}` to dynamically bind to cloud provider assigned container ports (such as Railway or Render) while maintaining standard fallback to `8080` in local environments.
- **Production-Ready Docker Containerization & Railway / Cloud Deployment (`Dockerfile`, `.dockerignore`, `railway.json`):**
  - Added multi-stage `Dockerfile` using `eclipse-temurin:25-jdk` (build stage) and `eclipse-temurin:25-jre` (runtime stage) for optimal size and security.
  - Implemented non-root security execution under dedicated system user and group `foodrush:foodrush` (UID 10001).
  - Configured optimized JVM container memory ergonomics (`-XX:+UseContainerSupport -XX:MaxRAM=384m -Xms128m -Xmx256m -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError`) to fit tight budget constraints, minimize RSS footprint, and support hibernation / sleep on idle.
  - Added `.dockerignore` excluding local git directories, targets, local environment files, and IDE artifacts from build context.
  - Added `railway.json` defining deployment configuration, healthcheck path (`/api/v1/actuator/health`), and restart policies for PaaS hosting.
- **Restaurant Multi-Tenant Ownership & Authorization Verification (`service/RestaurantService`, `controller/RestaurantController`):**
  - Added `validateRestaurantOwnership` in `RestaurantService` to ensure that only the authenticated restaurant owner (`owner.getEmail()`) or a user with `ROLE_ADMIN` can update restaurant details (`PUT /restaurants/{id}`, `PATCH /restaurants/{id}`) or toggle its open/closed operational status (`PATCH /restaurants/{id}/toggle-open`).
  - Restricted restaurant registration (`POST /restaurants`) so non-admin users can only register restaurants linked to their own user account.
  - Restricted ownership transfer (`ownerId` field in `PUT` and `PATCH`) to users holding `ROLE_ADMIN`.
  - Updated `RestaurantController` to inject `java.security.Principal` and pass the authenticated email to `RestaurantService`, along with OpenAPI `@ApiResponse(responseCode = "403")` annotations.
  - Added comprehensive test coverage in `RestaurantServiceTest` and `RestaurantControllerTest` (53 tests passing across the project).
- **OpenCage Geocoder Integration & Address Endpoints (`service/GeocodingService`, `service/AddressService`, `controller/AddressController`, `dto/response/AddressResponseDTO`):**
  - Integrated **OpenCage Geocoder (`jopencage` 3.0.0)** in `GeocodingService` to resolve exact street-level geographic coordinates (`latitude` and `longitude`) from Brazilian postal codes (CEP) and street numbers, with automatic fallback to **BrasilAPI CEP v2** coordinates.
  - Added `opencage.api.key` configuration property in `application.yml` (`${OPENCAGE_API_KEY:}`) and documented `OPENCAGE_API_KEY` in `.env.example`.
  - Enriched `AddressResponseDTO` with:
    - `formattedAddress`: complete human-readable address string for user display.
    - `mapUrl`: direct link to view the exact location on Google Maps.
    - `openStreetMapUrl`: direct link to view the exact location on OpenStreetMap.
  - Created `AddressService` and `AddressController` (`/api/v1/addresses`) exposing endpoints to list addresses (`GET /addresses`), get address by ID (`GET /addresses/{id}`), create/save a geocoded address (`POST /addresses`), and preview geocoded coordinates and map links (`POST /addresses/geocode`).
  - Added unit test suite `AddressAndGeocodingTest` covering OpenCage coordinate resolution, formatted address generation, and map visualization URLs.
- **Multi-Tenant Ownership Verification & Forbidden Exception Handling (`service/MenuService`, `controller/MenuController`, `exception/GlobalExceptionHandler`):**
  - Implemented `validateRestaurantOwnership` verifying that the authenticated user (`principal.getName()`) is the true owner of the restaurant or holds `ROLE_ADMIN` before allowing creation, availability toggles, or deletion of menu dishes.
  - Added centralized handler for `AccessDeniedException` in `GlobalExceptionHandler` returning RFC 7807 **`403 Forbidden`** (`https://api.foodrush.com/errors/forbidden`).
  - Added unit test `shouldThrowWhenNotOwner()` in `MenuServiceTest`.
- **Mock Menu Catalog Migration (`db/migration/V3__seed_dishes_and_complements.sql`):**
  - Added new Flyway migration `V3__seed_dishes_and_complements.sql` populating rich mock catalogs for both seeded restaurants (`FoodRush Burger Artesanal` and `Pizzaria Bella Napoli`).
  - Added dishes: *Bacon Cheddar Bomb*, *Chicken Crispy Supreme*, *Veggie Falafel Burger*, *Onion Rings Crocantes*, *Milkshake de Nutella com Ninho*, *Pizza Calabresa Especial*, *Pizza Quatro Queijos Gratinada*, *Pizza Frango com Catupiry*, and *Pizza Doce de Banana com Canela*.
  - Added multiple portion sizes with inventory stock counts and custom complement groups (e.g. *Turbine seu Cheddar*, *Bordas Recheadas de Catupiry/Cheddar/Vulcão Provolone*).
- **Menu and Catalog Management (`controller/MenuController`, `service/MenuService`, `dto/`):**
  - Implemented `MenuService` with Spring Cache integration (`@Cacheable` and `@CacheEvict` on `restaurant_menu`) for high-performance public menu retrieval.
  - Added support for hierarchical menu items: dish base prices, size variants with independent inventory (`MenuItemSize`), and complement groups with optional/required constraints and min/max quantities (`ComplementGroup` & `ComplementItem`).
  - Implemented `MenuController` with REST endpoints:
    - `GET /api/v1/restaurants/{restaurantId}/menu`: public cached retrieval of a restaurant's active catalog.
    - `GET /api/v1/menu-items/{id}`: detailed view of an individual dish with sizes and customizations.
    - `POST /api/v1/restaurants/{restaurantId}/menu-items`: authenticated creation of dishes with nested sizes and complement groups.
    - `PATCH /api/v1/menu-items/{id}/toggle-available`: flip menu item public visibility.
    - `DELETE /api/v1/menu-items/{id}`: remove dish from restaurant catalog.
  - Configured public access in `SecurityConfig` for `GET /menu-items/**` and `GET /restaurants/{id}/menu`.
  - Added unit test suites: `MenuServiceTest` (4 tests) and `MenuControllerTest` (3 tests).
- **Haversine Distance & Dynamic Delivery Fee Calculation (`util/GeoDistanceUtils`, `service/DeliveryCalculationService`, `dto/`):**
  - Created `GeoDistanceUtils` implementing the Haversine great-circle trigonometric formula to compute distance in kilometers between two geographic points (latitude/longitude).
  - Created `DeliveryCalculationService` providing dynamic delivery fee calculation (`baseFee + (distanceKm * feePerKm)`) and estimated preparation/transit minutes (`20min base + 4min/km`).
  - Added nearby restaurant spatial filtering (`findNearbyRestaurants`) within a configurable radial boundary (`radiusKm`).
  - Integrated dynamic delivery fee calculation into `OrderService.create()` when customer and restaurant have geocoded coordinates.
  - Added new REST endpoints in `RestaurantController`:
    - `GET /api/v1/restaurants/nearby?lat=...&lon=...&radiusKm=10.0`
    - `GET /api/v1/restaurants/{id}/delivery-estimate?lat=...&lon=...`
  - Added test suites: `GeoDistanceUtilsTest` (3 tests) and `DeliveryCalculationServiceTest` (2 tests).
- **Order Management & Checkout Flow (`controller/OrderController`, `service/OrderService`, `dto/`):**
  - Implemented `OrderService` with transactional checkout, idempotency key verification, restaurant operational check, pessimistic locking on stock deduction (`MenuItemSizeRepository.findByIdWithPessimisticLock`), automatic address resolution, and subtotal + delivery fee calculation.
  - Implemented `OrderController` exposing REST endpoints:
    - `POST /api/v1/orders`: create order with items, sizes, and complement add-ons.
    - `GET /api/v1/orders/{id}`: retrieve order with full details.
    - `GET /api/v1/orders/customer/{customerId}`: list order history by customer.
    - `GET /api/v1/orders/restaurant/{restaurantId}?status=...`: filter restaurant orders by status.
    - `PATCH /api/v1/orders/{id}/status`: advance order status with state machine validation and dispatch dynamic `OrderStatusChangedEvent` to RabbitMQ.
  - Added request/response DTOs: `OrderCreateRequestDTO`, `OrderItemRequestDTO`, `OrderItemComplementRequestDTO`, `OrderStatusUpdateRequestDTO`, `OrderResponseDTO`, `OrderItemResponseDTO`, and `OrderItemComplementResponseDTO`.
  - Added comprehensive unit test suites: `OrderServiceTest` (6 tests) and `OrderControllerTest` (4 tests).
- **Cross-Origin Resource Sharing (CORS) Configuration (`config/SecurityConfig`):**
  - Configured `CorsConfigurationSource` allowing standard HTTP methods (`GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS`) and localhost frontend origins (`http://localhost:*`, `http://127.0.0.1:*`) with credentials.
  - Enabled `.cors()` in `SecurityFilterChain`.
- **Docker Environment Configuration (`.env.example`, `.env`, `docker-compose.yml`, `.gitignore`):**
  - Added `.env.example` and local `.env` files with configurable database, Redis, RabbitMQ, Prometheus, and Grafana ports and credentials.
  - Parameterized `docker-compose.yml` with environment variables and sensible fallback defaults.
  - Added `.env` to `.gitignore` while tracking `.env.example`.
- **Event-Driven Messaging with RabbitMQ (`config/RabbitMQConfig`, `event/`, `producer/`, `consumer/`):**
  - Implemented Topic Exchange `foodrush.orders.exchange` for dynamic order lifecycle routing.
  - Created 3 dedicated queues:
    - `foodrush.restaurant.orders.queue`: consumes `order.paid` and `order.canceled` to alert the kitchen.
    - `foodrush.courier.dispatch.queue`: consumes `order.ready` to dispatch nearby couriers.
    - `foodrush.customer.timeline.queue`: consumes `order.*` to broadcast real-time status updates to customers.
  - Implemented Dead Letter Exchange (DLX) `foodrush.orders.dlx` and DLQ `foodrush.orders.dlq` for unprocessable messages.
  - Created immutable event record `OrderStatusChangedEvent` and `OrderEventProducer`.
  - Created consumers: `RestaurantOrderConsumer`, `CourierDispatchConsumer`, and `CustomerTimelineConsumer`.
  - Added `READY` status to `OrderStatus` enum.
  - Added unit test suites for producer and consumers (`OrderEventProducerTest`, `OrderConsumersTest`).
- **Observability and Metrics with Prometheus & Grafana (`docker/`, `pom.xml`, `application.yml`, `config/SecurityConfig`, `config/BusinessMetricsConfig`):**
  - Added `spring-boot-starter-actuator` and `micrometer-registry-prometheus` dependencies.
  - Configured Actuator endpoints (`health`, `info`, `metrics`, `prometheus`) and HTTP request latency percentiles histogram (`percentiles-histogram`).
  - Created `BusinessMetricsConfig` exposing custom Micrometer `Gauge` metrics for users by role (`foodrush_users_by_role`), users by status (`foodrush_users_by_status`), orders by status (`foodrush_orders_by_status`), and restaurants by operational state (`foodrush_restaurants_by_status`).
  - Permitted Actuator endpoints (`/actuator/**`, `/api/v1/actuator/**`) in `SecurityConfig`.
  - Created Prometheus scraping configuration in `docker/prometheus/prometheus.yml`.
  - Added automated **Prometheus** and **PostgreSQL** datasource provisioning for Grafana in `docker/grafana/provisioning/datasources/prometheus.yml`.
  - Added pre-configured **FoodRush Business & Observability Dashboard** (`docker/grafana/provisioning/dashboards/foodrush-overview.json`) with KPI stat cards, donut/pie charts for users by role, bar gauges for orders by status, restaurant performance table, HTTP RPS, and JVM memory telemetry.
  - Added `prometheus` (port `9090`) and `grafana` (port `3000`) containers with persistent volumes to `docker-compose.yml`.
- **Address Management, Automated Geocoding, and DB Seed (`model/Address`, `service/GeocodingService`, `db/migration/`):**
  - Unified `addresses` table and foreign keys `address_id` (`users` and `restaurants`) into `V1__init_schema.sql`.
  - Created Flyway migration `V2__seed_mock_data.sql` with initial seed data (addresses, users across all roles with password `123456`, restaurants, menu items, sizes, complements, and a sample order).
  - Implemented `Address` entity, `AddressRepository`, `AddressRequestDTO` (accepting `cep`, `number`, and optional `complement`), and `AddressResponseDTO`.
  - Added custom Bean Validation constraint `@ValidCEP` (`CepValidatorConstraint`).
  - Created `GeocodingService` integrating via `RestClient` with **BrasilAPI CEP v2** (with fallback to **OpenStreetMap Nominatim**) for automated address resolution and latitude/longitude coordinates on the back-end.
  - Updated `RestaurantService`, `UserService`, and `AuthController` to resolve addresses and geolocation coordinates.
- **User Management (`service/UserService`, `dto/request/UserPatchRequestDTO`):**
  - Implemented `UserService` with constructor injection, Spring Cache integration (`@Cacheable` and `@CacheEvict` on `users`), and methods `create`, `findAll`, `findById`, `update`, `patch`, and `toggleActiveStatus` with uniqueness validation for email, phone, and CPF.
- **OpenAPI / Swagger Documentation (`config/OpenApiConfig`, `pom.xml`, `application.yml`):**
  - Added `springdoc-openapi-starter-webmvc-ui` (`2.8.5`) dependency.
  - Created `OpenApiConfig` defining API metadata (`FoodRush API (Delivery Engine)`) and HTTP Bearer JWT security scheme (`bearerAuth`).
  - Documented endpoints with `@Tag`, `@Operation`, and `@ApiResponses` (accessible at `/api/v1/swagger-ui/index.html` and `/api/v1/docs`).
  - Permitted Swagger/OpenAPI routes in `SecurityConfig`.
- **Restaurant Management & Caching (`controller/`, `service/`, `dto/`):**
  - Created `RestaurantController` with endpoints for creation (`POST`), listing (`GET`), retrieval by ID (`GET /{id}`), updating (`PUT /{id}`), and operational toggle (`PATCH /{id}/toggle-open`).
  - Created `RestaurantService` with business rules, CNPJ/phone uniqueness validation, owner verification, and cache management (`@Cacheable` and `@CacheEvict` on `restaurants`).
  - Enabled caching with `@EnableCaching` on `ApiApplication` and added `spring-boot-starter-cache`.
  - Added DTOs: `RestaurantRequestDTO`, `RestaurantPatchRequestDTO`, and `RestaurantResponseDTO`.
  - Added `phone` column to `Restaurant` entity and database schema, and `existsByPhone` to `RestaurantRepository`.
- **Custom Bean Validation Constraints (`validation/`):**
  - Implemented custom constraint validators for checksum digits and format validation: `@ValidCPF` (`CpfValidatorConstraint`), `@ValidCNPJ` (`CnpjValidatorConstraint`), `@ValidPhone` (`PhoneValidatorConstraint`), and `@ValidCEP` (`CepValidatorConstraint`).
- **JWT Authentication & Security (`config/`, `security/`, `controller/`):**
  - Added JJWT `0.12.6` dependencies (`jjwt-api`, `jjwt-impl`, `jjwt-jackson`).
  - Implemented `JwtTokenProvider` for generating and verifying `HS512` signed tokens (`accessToken` and `refreshToken`).
  - Implemented `JwtAuthenticationFilter` and `UserDetailsServiceImpl` for stateless database-backed authentication.
  - Created `SecurityConfig` with `BCryptPasswordEncoder` and endpoint authorization rules.
  - Created `AuthController` with endpoints for registration (`POST /register`), authentication (`POST /login`), and token refresh (`POST /refresh`).
- **Authentication & User DTOs (`dto/`):**
  - Created immutable records with Jakarta Validation: `UserRequestDTO`, `LoginRequestDTO`, `RefreshTokenRequestDTO`, `AuthResponseDTO`, and `UserResponseDTO`.
- **Centralized Exception Handling (`exception/`):**
  - Created `BusinessException` for business rule violations.
  - Implemented `GlobalExceptionHandler` (`@RestControllerAdvice`) returning **RFC 7807 (`ProblemDetail`)** for business errors (`422`), field validation errors (`400`), and unexpected internal errors (`500`).
- **Domain, Persistence, and Migrations (`enums/`, `model/`, `repository/`, `db/migration/`):**
  - Created Flyway migration `V1__init_schema.sql` with tables: `addresses`, `users`, `restaurants`, `menu_items`, `menu_item_sizes`, `complement_groups`, `complement_items`, `orders`, `order_items`, and `order_item_complements`, along with performance indexes.
  - Added enums: `RoleType` (`CUSTOMER`, `RESTAURANT_OWNER`, `DELIVERY_DRIVER`, `ADMIN`) and `OrderStatus` (`CREATED`, `PAID`, `PREPARING`, `READY`, `IN_ROUTE`, `DELIVERED`, `CANCELED`).
  - Implemented JPA entities: `Address`, `User`, `Restaurant`, `MenuItem`, `MenuItemSize` (with `@Version` for optimistic concurrency), `ComplementGroup`, `ComplementItem`, `Order` (with `idempotencyKey`), `OrderItem`, and `OrderItemComplement`.
  - Implemented Spring Data JPA repositories: `AddressRepository`, `UserRepository`, `RestaurantRepository`, `MenuItemRepository`, `MenuItemSizeRepository` (with `PESSIMISTIC_WRITE` locking), `ComplementGroupRepository`, `ComplementItemRepository`, and `OrderRepository`.
- **Infrastructure & Project Documentation:**
  - Added `docker-compose.yml` with healthchecks for PostgreSQL 17 (`foodrush_db`), Redis 7, RabbitMQ 4 Management, Prometheus, and Grafana.
  - Added English documentation in `README.md`, `CHANGELOG.md`, and `AGENTS.md`.

### Fixed
- Fixed and updated `AuthControllerTest` to cover registration with address/CEP geocoding, business exceptions, credentials authentication, and token renewal.
- Fixed `@ManyToOne` relationship mapping for restaurant owner (`User owner`), removing duplicate column mapping on `owner_id`.
- Resolved `java.lang.VerifyError: Constructor must call super() or this() before return` with Lombok and ECJ/Java 25 by replacing `@Data` with `@Getter` and `@Setter`.
- Configured `maven.compiler.source` and `maven.compiler.target` to avoid compilation failures on systems without `ct.sym`.
- Optimized `application.yml` with environment variable interpolation, `spring.jpa.open-in-view: false`, and removed deprecated `hibernate.dialect`.

## [0.0.1-SNAPSHOT] - 2026-10-16
- Initial release.
