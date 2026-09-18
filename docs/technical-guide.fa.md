# Order → Kafka → Notification

پروژهٔ آموزشی با **Java 17، Spring Boot 3.5.6 و Maven** و دو برنامهٔ مستقل: سفارش و نوتیفیکیشن. هر سرویس دیتابیس PostgreSQL خودش را دارد. زمان‌بند داخلی سفارش، رویدادهای ارسال‌نشدهٔ اوت‌باکس را به کافکا می‌فرستد. نوتیفیکیشن رویداد را دریافت می‌کند، ایمیل را در دیتابیس ثبت و سپس از طریق SMTP ارسال می‌کند.

## ساختار

```text
order-notification/
├── event-contracts/       قرارداد JSON رویداد؛ بدون entity و منطق کسب‌وکار مشترک
├── order-service/         REST API، سفارش‌ها و Transactional Outbox
├── notification-service/ مصرف Kafka، ثبت ایمیل، ارسال SMTP و retry
├── compose.yml            دو PostgreSQL، Kafka، Mailpit و دو سرویس
├── Dockerfile             ساخت مستقل هر سرویس
├── requests.http          درخواست‌های آماده برای IntelliJ / HTTP Client
└── scripts/smoke-test.ps1  بررسی مسیر کامل تا محتوای ایمیل
```

سفارش و رویداد اوت‌باکس در یک تراکنش ذخیره می‌شوند. پس از ثبت نهایی، زمان‌بند داخل همان برنامه، رویداد را ارسال می‌کند؛ هر ارسال در تراکنشی جدا از درخواست ثبت سفارش انجام می‌شود. نوتیفیکیشن به دیتابیس سفارش دسترسی ندارد. ماژول‌های اجرایی به یکدیگر وابستگی Maven ندارند.

زمان‌بندی مستقیماً با `@Scheduled` اسپرینگ انجام می‌شود. کلاس `OutboxSchedule` در سرویس سفارش، ارسال اوت‌باکس را اجرا می‌کند و کلاس `EmailSchedule` در نوتیفیکیشن، ارسال ایمیل را. `@EnableScheduling` روی کلاس اصلی هر برنامه فعال است؛ کتابخانه یا سرویس زمان‌بندی جداگانه‌ای لازم نیست. هر نوبت تا سقف تعداد تنظیم‌شده کار می‌کند و با خالی شدن صف یا وقفهٔ ترد متوقف می‌شود. فاصلهٔ اجرا از پایان نوبت قبلی محاسبه می‌شود.

```mermaid
sequenceDiagram
    participant U as Client
    participant O as Order Service
    participant OD as Order DB
    participant K as Kafka
    participant N as Notification Service
    participant ND as Notification DB
    participant M as SMTP / Mailpit
    U->>O: POST /api/orders
    O->>OD: BEGIN: Order + Outbox
    OD-->>O: COMMIT
    O-->>U: 201 + orderId
    O->>OD: Scheduled poll: lock pending Outbox
    O->>K: OrderCreatedEvent
    K-->>O: Broker acknowledgement
    O->>OD: Mark published + COMMIT
    K->>N: Deliver event (may repeat)
    N->>ND: INSERT email ON CONFLICT DO NOTHING
    ND-->>N: COMMIT
    N-->>K: Commit consumer offset
    N->>ND: Lock pending email
    N->>M: Send email
    M-->>N: Accepted
    N->>ND: Mark SENT + COMMIT
```

## اجرای کامل با Docker

پیش‌نیاز: Docker Desktop با Linux containers، فضای کافی برای imageها و پورت‌های آزاد ذکرشده. برای این روش نصب Java/Maven روی میزبان لازم نیست.

```shell
docker compose up --build -d
docker compose logs -f order-service notification-service
```

| بخش | آدرس / پورت میزبان |
|---|---|
| Order API | http://localhost:8081 |
| Notification API | http://localhost:8082 |
| نمایش ایمیل در Mailpit | http://localhost:8025 |
| SMTP آزمایشی | localhost:1025 |
| Kafka برای برنامه‌های میزبان | localhost:9092 |
| Order PostgreSQL | localhost:5433، دیتابیس و کاربر `orders`، رمز `orders_dev` |
| Notification PostgreSQL | localhost:5434، دیتابیس و کاربر `notifications`، رمز `notifications_dev` |

Mailpit ایمیل را برای مشاهدهٔ محلی نگه می‌دارد؛ آن را به صندوق ایمیل اینترنتی کاربر تحویل نمی‌دهد. وضعیت `SENT` یعنی سرور SMTP پیام را پذیرفته است، نه اینکه کاربر حتماً آن را خوانده یا در inbox دریافت کرده باشد.

توقف با حفظ داده‌ها:

```shell
docker compose down
```

سه volume داده‌های هر دیتابیس و Kafka را نگه می‌دارند. افزودن `-v` به فرمان بالا **همهٔ داده‌های این نمونه را حذف می‌کند**.

## اجرای سرویس‌ها از IntelliJ یا Java

فایل `pom.xml` ریشه را به‌عنوان Maven project باز کنید و JDK را روی 17 تنظیم کنید.

```shell
docker compose up -d order-db notification-db kafka mailpit
mvn clean install
```

در دو ترمینال مستقل:

```shell
java -jar order-service/target/order-service-1.0.0-SNAPSHOT.jar
```

```shell
java -jar notification-service/target/notification-service-1.0.0-SNAPSHOT.jar
```

یا کلاس‌های `OrderApplication` و `NotificationApplication` را از IDE اجرا کنید. زمان‌بندهای داخلی همراه همان برنامه‌ها شروع و متوقف می‌شوند. Flyway جدول‌ها را می‌سازد و Hibernate فقط سازگاری ساختار را بررسی می‌کند. ارسال اوت‌باکس از همان مخزن JPA و دیتابیس سفارش استفاده می‌کند و اتصال یا مایگریشن جداگانه ندارد.

اگر کتابخانه‌ها در IntelliJ ناشناخته‌اند، از ریشهٔ پروژه `mvn clean install` را اجرا کنید و سپس در پنجرهٔ Maven گزینهٔ `Reload All Maven Projects` را بزنید. دستور `package` فایل‌ها را می‌سازد اما کتابخانه‌های داخلی را در مخزن محلی نصب نمی‌کند؛ ساخت یک ماژول به‌تنهایی به نصب آن‌ها یا اجرای Maven با `-am` نیاز دارد. برای نمونه، `mvn -pl order-service -am package` سرویس سفارش و وابستگی‌های داخلی‌اش را با هم می‌سازد.

## ثبت سفارش و مشاهدهٔ ایمیل

نمونهٔ PowerShell:

```powershell
$body = @{
    customerEmail = 'user@example.com'
    productName = 'Clean Code'
    quantity = 2
    unitPrice = 25.50
    currency = 'USD'
} | ConvertTo-Json

$order = Invoke-RestMethod 'http://localhost:8081/api/orders' `
    -Method Post -ContentType 'application/json' -Body $body
$order

# بعد از پردازش غیرهمزمان Kafka:
Invoke-RestMethod "http://localhost:8082/api/notifications/by-order/$($order.id)"
```

سپس Mailpit را در http://localhost:8025 باز کنید. ایمیل شامل شناسهٔ سفارش، محصول، تعداد و مبلغ کل است. برای درخواست‌های آماده از `requests.http` استفاده کنید.

| API | نتیجه |
|---|---|
| `POST :8081/api/orders` | ثبت سفارش، پاسخ `201` و هدر `Location` |
| `GET :8081/api/orders/{id}` | دریافت سفارش یا `404` |
| `GET :8082/api/notifications/by-order/{orderId}` | وضعیت ایمیل سفارش |
| `GET :8082/api/notifications/{id}` | دریافت اعلان با شناسهٔ خودش |
| `POST :8082/api/notifications/{id}/retry` | بازگرداندن ایمیل `FAILED` به `PENDING` |
| `GET /actuator/health` روی پورت‌های 8081 و 8082 | وضعیت سلامت هر برنامه |

پاسخ `201` فقط ثبت پایدار سفارش را تأیید می‌کند. تا زمان مصرف رویداد، API اعلان ممکن است `404` بدهد. مبلغ با `BigDecimal` محاسبه می‌شود؛ تعداد باید ۱ تا ۱۰۰۰، قیمت مثبت با حداکثر دو رقم اعشار و ارز سه حرف بزرگ باشد. در این نمونه قیمت از درخواست دریافت می‌شود و کاتالوگ قیمت وجود ندارد. درخواست HTTP جدید، سفارش جدید می‌سازد؛ idempotency مصرف Kafka به معنی idempotency درخواست `POST /api/orders` نیست.

خطاهای HTTP از نوع `application/problem+json` هستند: ورودی نامعتبر، JSON خراب یا UUID نامعتبر `400`، رکورد پیدا نشده `404`، retry وضعیت غیرمجاز `409` و خطای غیرمنتظره `500`. جزئیات داخلی دیتابیس در پاسخ افشا نمی‌شوند.

## ACID و تحویل مطمئن

**ACID در مرز هر دیتابیس رعایت می‌شود؛ تراکنش ACID سراسری بین PostgreSQL، Kafka و SMTP وجود ندارد.** ارتباط دو سرویس eventual consistency و تحویل Kafka از نوع at-least-once است.

- **Atomicity:** `OrderService.create` سفارش و Outbox را در یک تراکنش ذخیره می‌کند. هر دو با هم commit یا rollback می‌شوند. `OutboxWriter` با `MANDATORY` اجازهٔ نوشتن خارج از تراکنش را نمی‌دهد.
- **Consistency:** اعتبارسنجی DTO و event، کلیدهای اصلی، unique constraint، foreign key محلی و `CHECK`های دیتابیس از وضعیت نامعتبر جلوگیری می‌کنند. مبلغ کل در دیتابیس نیز با تعداد × قیمت بررسی می‌شود.
- **Isolation:** از isolation پیش‌فرض PostgreSQL یعنی Read Committed، قفل ردیف و `FOR UPDATE SKIP LOCKED` برای workerها استفاده می‌شود. هر رکورد همزمان توسط یک worker پردازش می‌شود. درج اعلان `ON CONFLICT DO NOTHING` است تا مصرف‌کننده‌های همزمان ایمیل تکراری نسازند.
- **Durability:** commit در PostgreSQL، Outbox ذخیره‌شده و volumeهای پایدار باعث بازیابی کار پس از راه‌اندازی مجدد می‌شوند. `acks=all` و producer idempotence فعال‌اند. Compose تک broker و replication factor برابر ۱ دارد؛ تحمل خرابی یک سرور یا دیسک، نیازمند زیرساخت production با replica و backup است.

اگر Kafka قطع باشد، سفارش و رویداد در دیتابیس باقی می‌مانند. `OutboxRelay` در سرویس سفارش پس از تأیید کافکا، زمان انتشار را روی انتیتی ثبت می‌کند و JPA هنگام پایان تراکنش تغییر را ذخیره می‌کند. شکست ارسال باعث تلاش مجدد با تأخیر افزایشی تا سقف ۲۵۶ ثانیه می‌شود. با توقف برنامهٔ سفارش، زمان‌بند هم متوقف می‌شود؛ با راه‌اندازی دوباره، رکوردهای موعدرسیدهٔ ارسال‌نشده ادامه پیدا می‌کنند. رکوردهای قبلی نیاز به انتقال یا تغییر ساختار ندارند و خودکار حذف نمی‌شوند. اگر برنامه بعد از تأیید Kafka و قبل از commit دیتابیس متوقف شود، رویداد دوباره منتشر می‌شود؛ `eventId` ثابت و uniqueهای `event_id` و `order_id` در Notification از ثبت مجدد جلوگیری می‌کنند.

رکورد ایمیل، نقش Inbox و صف پایدار ارسال را همزمان دارد. offset مصرف‌کننده فقط بعد از commit ثبت ایمیل پیش می‌رود. ارسال SMTP جداگانه است؛ شکست ارسال حداکثر ۵ بار retry می‌شود، سپس وضعیت `FAILED` می‌گیرد و از API قابل retry است. replay رویداد Kafka وضعیت ایمیل موجود را reset نمی‌کند.

**SMTP معمولی تضمین exactly-once ندارد.** اگر سرور ایمیل را بپذیرد اما برنامه قبل از ثبت `SENT` متوقف شود، retry ممکن است ایمیل دوم بفرستد. برای رفع این پنجره باید adapter مربوط به `EmailSender` را با ارائه‌دهنده‌ای که idempotency key دارد جایگزین کرد؛ شناسهٔ اعلان برای همین منظور در ورودی این interface موجود است.

برای ساده‌ماندن پروژه، هر worker قفل یک ردیف را هنگام یک عملیات شبکه با timeout نگه می‌دارد. این انتخاب برای نمونه و بار کم مناسب است؛ در بار بالا می‌توان آن را با claim/lease یا CDC برای Outbox جایگزین کرد. چون فقط رویداد ایجاد سفارش داریم، ترتیب چند رویداد برای یک سفارش مطرح نیست؛ افزودن رویدادهای بعدی نیازمند طراحی ترتیب aggregate است.

## SOLID و الگوهای طراحی

| اصل / الگو | کاربرد در کد |
|---|---|
| SRP | Controller فقط HTTP، Service منطق و تراکنش، Repository ذخیره‌سازی، Composer ساخت متن، Adapter ارتباط خارجی |
| OCP | تغییر روش انتشار یا ارسال ایمیل با پیاده‌سازی adapter جدید، بدون تغییر worker |
| LSP | پیاده‌سازی‌های `EventPublisher` و `EmailSender` قرارداد موفقیت/شکست یکسان دارند |
| ISP | interfaceهای کوچک و مستقل برای ارسال رویداد و ایمیل |
| DIP | `OutboxRelay` به `EventPublisher` و `EmailDeliveryService` به `EmailSender` وابسته‌اند، نه به Kafka/SMTP مستقیم |
| Transactional Outbox | حذف فاصلهٔ خطرناک بین commit سفارش و انتشار رویداد |
| Idempotent Consumer / Inbox | جلوگیری اتمیک از ثبت اعلان تکراری |
| Repository و Adapter | جداسازی persistence و زیرساخت از وظایف اصلی سرویس |
| Retry / Dead Letter | بازیابی خطای موقت و نگهداری پیام خراب برای بررسی |

## خطاهای Kafka و DLT

رویدادها روی `orders.created.v1` با کلید `orderId` منتشر می‌شوند. قرارداد `OrderCreatedEvent` شامل `eventId`، `schemaVersion=1`، اطلاعات سفارش و زمان وقوع است. entityهای JPA وارد پیام نمی‌شوند.

JSON نامعتبر یا نسخهٔ پشتیبانی‌نشده به `orders.created.v1.DLT` می‌رود. خطاهای دیگر دو بار retry و سپس به DLT منتقل می‌شوند؛ خطاهای موقت دسترسی به دیتابیس با فاصلهٔ ۵ ثانیه تا بازیابی ادامه پیدا می‌کنند. اگر انتشار DLT شکست بخورد، پیام اصلی تأیید نمی‌شود.

مشاهدهٔ DLT:

```shell
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:19092 --topic orders.created.v1.DLT --from-beginning --property print.headers=true
```

پس از رفع علت، پیام سالم را به topic اصلی بازنشر کنید و `eventId` و `orderId` اصلی را حفظ کنید. replay خودکار DLT عمداً وجود ندارد تا پیام خراب وارد چرخهٔ بی‌پایان نشود. پیام DLT حاوی اطلاعات سفارش و ایمیل است و در محیط واقعی باید دسترسی و retention مناسب داشته باشد.

## تنظیم SMTP واقعی

متغیرهای محیطی سرویس Notification:

```text
SMTP_HOST=smtp.example.com
SMTP_PORT=587
SMTP_USERNAME=your-user
SMTP_PASSWORD=your-password
SMTP_AUTH=true
SMTP_STARTTLS=true
EMAIL_FROM=orders@your-domain.com
```

این متغیرها را در محیط برنامه یا بخش `environment` سرویس در Compose قرار دهید. صرفاً ساختن `.env` باعث انتقال تمام متغیرهای آن به کانتینر نمی‌شود. تنظیمات پیش‌فرض Compose به Mailpit وصل می‌شوند. رمزهای واقعی را commit نکنید.

سفارش و نوتیفیکیشن از `DB_URL`، `DB_USERNAME`، `DB_PASSWORD`، `KAFKA_BOOTSTRAP_SERVERS` و `ORDER_CREATED_TOPIC` استفاده می‌کنند. کنترل اوت‌باکس در سرویس سفارش با `OUTBOX_ENABLED`، `OUTBOX_POLL_DELAY_MS` و `OUTBOX_BATCH_SIZE` انجام می‌شود؛ پیش‌فرض آن‌ها فعال، ۲۰۰۰ میلی‌ثانیه و ۲۰ مورد در هر نوبت است. برای فاصلهٔ پنج ثانیه، `OUTBOX_POLL_DELAY_MS=5000` را تنظیم کنید. فاصله از پایان نوبت قبلی محاسبه می‌شود. `EMAIL_DELIVERY_ENABLED` و `EMAIL_MAX_ATTEMPTS` متعلق به نوتیفیکیشن‌اند؛ فاصلهٔ اجرای ایمیل با `app.email.poll-delay-ms` و سقف هر نوبت با `app.email.batch-size` تنظیم می‌شود و پیش‌فرض آن‌ها ۱۰۰۰ میلی‌ثانیه و ۲۰ مورد است. مقدار غیرفعال بودن هر زمان‌بند مانع ثبت همان بین می‌شود.

این نمونه برای اجرای محلی است: احراز هویت API، TLS/SASL برای Kafka، rate limit، سامانهٔ هشدار و پاک‌سازی داده‌های قدیمی ندارد. health سرویس Notification عمداً به در دسترس بودن SMTP وابسته نیست تا ثبت اعلان هنگام قطعی SMTP ادامه یابد. برای production باید سن Outbox، lag مصرف Kafka، DLT و ایمیل‌های `FAILED` پایش شوند. حذف رکوردهای Inbox بدون نگهداری کلیدهای deduplication می‌تواند هنگام replay باعث ثبت ایمیل تکراری شود.

## تست‌ها

بدون Docker، تست‌های unit و MVC:

```shell
mvn test
```

با Docker فعال، تست‌های یکپارچه روی PostgreSQL و Kafka واقعی با Testcontainers:

```shell
mvn verify -Pintegration
```

تست‌های یکپارچه rollback سفارش و Outbox، انتشار واقعی Kafka، درج همزمان پیام تکراری، DLT، retry ایمیل و قفل workerهای همزمان را پوشش می‌دهند. اجرای profile یکپارچه بدون Docker باید fail شود؛ تست‌ها بی‌صدا skip نمی‌شوند.

پس از اجرای Compose، مسیر کامل تا ایمیل واقعی در Mailpit:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/smoke-test.ps1
```

اسکریپت یک سفارش آزمایشی می‌سازد، منتظر `SENT` می‌ماند و شناسه و مبلغ سفارش را در متن ایمیل Mailpit بررسی می‌کند.

## منابع طراحی

- [Spring Kafka: مدیریت خطا، retry و Dead Letter](https://docs.spring.io/spring-kafka/reference/3.3/kafka/annotation-error-handling.html)
- [Apache Kafka: اجرای Docker](https://kafka.apache.org/39/getting-started/docker/)
- [Mailpit: Docker و پورت‌های SMTP/UI](https://mailpit.axllent.org/docs/install/docker/)
