# Be Nobat

بازنویسی سامانه‌ی Be Nobat با ASP.NET Core، Blazor و PostgreSQL. این شاخه شروع
جایگزینی تدریجی PocketBase است؛ فایل‌های PocketBase فعلاً برای مرجع مهاجرت داده
حفظ شده‌اند و منبع اجرای برنامه‌ی جدید نیستند.

## نسخه اندروید و بررسی مهندسی

کلاینت بومی اندروید در [`android/`](android/README.md) قرار دارد و از API همین
سرور استفاده می‌کند. برای ساخت APK، تنظیم آدرس سرور و امضای نسخه انتشار، راهنمای
اندروید را ببینید. قرارداد API و دستور آزمون عملی در
[`docs/mobile-api.md`](docs/mobile-api.md) مستند شده است. در رزرو اندروید، اطلاعات فیش بیعانه از API موبایل به سرویس رزرو منتقل می‌شود.

گزارش اصلاحات و روش اجرای تست‌های دیتابیس، مرورگر، سه زبان و اندروید در
[`docs/07_EngineeringAudit.md`](docs/07_EngineeringAudit.md) آمده است.
منابع فارسی، انگلیسی و عربی و روش افزودن ترجمه در
[`docs/localization.md`](docs/localization.md) نگهداری می‌شوند.

## راه‌اندازی پروژه

برای اجرای پروژه دو راه وجود دارد. روش Docker ساده‌تر است و پیشنهاد می‌شود؛ چون
نسخه‌ی درست PostgreSQL و .NET را بدون نصب جداگانه در اختیار برنامه قرار می‌دهد.

### روش اول: اجرا با Docker (پیشنهادی)

#### ۱. پیش‌نیازها

- [Git](https://git-scm.com/)
- Docker Engine نسخه‌ی 24 یا جدیدتر، یا Docker Desktop
- Docker Compose v2 (دستور `docker compose`، بدون خط تیره)
- حداقل ۲ گیگابایت RAM آزاد

نصب صحیح ابزارها را بررسی کنید:

```bash
git --version
docker --version
docker compose version
```

#### ۲. دریافت و ورود به پروژه

```bash
git clone <REPOSITORY_URL>
cd Be-Nobat-App
```

اگر پروژه را از قبل دریافت کرده‌اید، کافی است در ترمینال وارد پوشه‌ی ریشه شوید؛
همان پوشه‌ای که فایل‌های `compose.yaml` و `BeNobat.slnx` در آن قرار دارند.

#### ۳. ساخت و اجرای سرویس‌ها

```bash
docker compose up --build
```

این دستور دو سرویس را راه‌اندازی می‌کند:

1. `postgres`: پایگاه داده‌ی PostgreSQL 17 با دیتابیس `benobat`
2. `web`: برنامه‌ی ASP.NET Core/Blazor روی پورت `8080`

در اولین اجرا imageها دانلود، پروژه restore و publish می‌شود؛ بنابراین ممکن است
چند دقیقه زمان ببرد. آماده شدن برنامه را می‌توانید با مشاهده‌ی لاگ‌ها یا اجرای
دستور زیر در ترمینال دیگری بررسی کنید:

```bash
curl http://localhost:8080/health
```

پاسخ `Healthy` یعنی وب‌اپ و اتصال دیتابیس آماده هستند.

#### ۴. آدرس صفحات

| بخش | آدرس |
| --- | --- |
| صفحه‌ی اصلی مراجعه‌کنندگان | <http://localhost:8080/> |
| نوبت‌های مراجعه‌کننده | <http://localhost:8080/appointments> |
| پنل مدیریت کسب‌وکار | <http://localhost:8080/admin> |
| تقویم مدیر | <http://localhost:8080/admin/calendar> |
| مدیریت خدمات | <http://localhost:8080/businesses> |
| مدیریت شعب و منابع | <http://localhost:8080/admin/branches> |
| مدیریت کل کسب‌وکارها | <http://localhost:8080/platform> |
| مدیریت کاربران و دسترسی‌ها | <http://localhost:8080/platform/access> |
| بررسی سلامت سرویس | <http://localhost:8080/health> |
| سند OpenAPI در محیط Development | <http://localhost:8080/openapi/v1.json> |

#### ۵. اجرا در پس‌زمینه

برای آزاد ماندن ترمینال، سرویس‌ها را detached اجرا کنید:

```bash
docker compose up --build -d
docker compose ps
docker compose logs -f web
```

برای خروج از نمایش لاگ‌ها `Ctrl+C` را بزنید؛ سرویس‌های پس‌زمینه متوقف نمی‌شوند.

## اجرای نسخه خام یا نسخه دمو

هر دو نسخه از یک image و کد استفاده می‌کنند و تفاوت آن‌ها فقط در داده‌ی اولیه
است. سرویس `web` به‌صورت پیش‌فرض **خام** اجرا می‌شود و هرگز داده دمو وارد نمی‌کند.

### نسخه خام با Docker

اگر قبلاً نسخه دمو را اجرا کرده‌اید و می‌خواهید یک دیتابیس واقعاً خالی داشته باشید:

```bash
docker compose down -v
docker compose up --build -d
```

سپس برنامه در <http://localhost:8080> در دسترس است. گزینه `-v` تمام volume محلی
PostgreSQL را حذف می‌کند؛ بنابراین این دستور را روی دیتابیس دارای اطلاعات واقعی
اجرا نکنید. در اجراهای بعدی، برای حفظ داده‌ها فقط از دستور زیر استفاده کنید:

```bash
docker compose up -d
```

برای اجرای صریح با image موجود و بدون build:

```bash
docker compose up -d --no-build web
```

### نسخه دمو با Docker

نسخه دمو شامل ۱۶ کسب‌وکار در ۱۲ دسته، ۲۸ شعبه، ۵۵ خدمت، بیش از ۷۰
ارائه‌دهنده، ۴۸ مشتری و تاریخچه‌ای متنوع از نوبت‌ها و نظرها است. همچنین کاتالوگ
سراسری با ۳۰ خدمت در ۱۶ دسته ایجاد می‌شود. دسته‌بندی‌ها کنترل‌شده‌اند؛ بنابراین
در فرم‌های مدیریت به‌جای متن آزاد از فهرست استاندارد انتخاب می‌شوند و صفحات
کسب‌وکارها و کاتالوگ نیز فیلتر دسته‌بندی دارند.

برای Seed کردن موارد دموِ مفقود، بدون پاک کردن داده دمو موجود:

```bash
docker compose --profile demo run --rm seed-demo
```

اگر image قبلاً ساخته شده است، Seed بدون build:

```bash
docker compose --profile demo run --rm --no-build seed-demo
```

برای حذف داده‌های دمو قبلی و Seed کامل از ابتدا:

```bash
docker compose --profile demo run --rm reset-demo
```

اگر image قبلاً ساخته شده است، Reset و Seed بدون build:

```bash
docker compose --profile demo run --rm --no-build reset-demo
```

بعد از هرکدام، برنامه را اجرا کنید:

```bash
docker compose up --build -d web
```

برای اجرای نسخه دمو با image موجود و بدون build:

```bash
docker compose up -d --no-build web
```

این فرمان اطلاعات واقعی یا حساب مدیر سیستم را حذف نمی‌کند. کسب‌وکارهای دمو،
مشتریان دمو، شعب، کارکنان، خدمات، تخصیص خدمات، ساعات کاری، نوبت‌ها و نظرهای
نمایشی را به شکل تازه می‌سازد. اجرای مجدد فرمان امن است و داده تکراری تولید نمی‌کند.

برای ورود و بررسی می‌توانید از این حساب‌ها استفاده کنید:

| نوع حساب | ایمیل | رمز عبور |
| --- | --- | --- |
| مدیر سیستم | `admin@benobat.local` | `Admin123!` |
| مشتری دمو | `customer01@demo.benobat.example` | `Demo123456` |

### نسخه خام بدون Docker

پس از ساخت یک دیتابیس PostgreSQL خالی مطابق بخش «اجرا بدون Docker»:

```bash
dotnet restore BeNobat.slnx
dotnet build BeNobat.slnx
dotnet run --project src/BeNobat.Web/BeNobat.Web.csproj --urls http://localhost:8080
```

### نسخه دمو بدون Docker

ابتدا داده دمو را به‌صورت تازه بسازید؛ این دستور پس از Seed شدن خارج می‌شود:

```bash
Seed__DemoPassword=Demo123456 dotnet run --project src/BeNobat.Web/BeNobat.Web.csproj -- --reset-demo
```

سپس برنامه را به‌شکل عادی اجرا کنید:

```bash
dotnet run --project src/BeNobat.Web/BeNobat.Web.csproj --urls http://localhost:8080
```

> `--seed-demo` داده‌های دمو موجود را نگه می‌دارد و فقط موارد مفقود را تکمیل
> می‌کند؛ `--reset-demo` فقط tenantها و کاربران شناخته‌شده دمو را حذف و از نو
> ایجاد می‌کند. هیچ‌کدام در محیطی غیر از `Development` اجرا نمی‌شوند.

#### ۶. توقف، اجرای دوباره و حذف داده‌ها

```bash
# توقف و حذف containerها (اطلاعات PostgreSQL باقی می‌ماند)
docker compose down

# اجرای دوباره بدون build اجباری
docker compose up -d

# توقف و حذف containerها به‌همراه تمام داده‌های محلی PostgreSQL
docker compose down -v
```

> **هشدار:** دستور `docker compose down -v` دیتابیس توسعه را به‌طور کامل پاک
> می‌کند. فقط زمانی از آن استفاده کنید که به reset کامل داده‌ها نیاز دارید.

### روش دوم: اجرا بدون Docker

در این روش باید ابزارهای زیر روی سیستم نصب باشند:

- .NET SDK 10
- PostgreSQL 17 (نسخه‌های سازگار جدید نیز معمولاً قابل استفاده‌اند)

#### ۱. ساخت دیتابیس توسعه

با کاربر مدیر PostgreSQL وارد `psql` شوید و کاربر و دیتابیس محلی را بسازید:

```sql
CREATE USER benobat WITH PASSWORD 'benobat-dev-only';
CREATE DATABASE benobat OWNER benobat;
```

connection string پیش‌فرض موجود در `appsettings.json` برای همین تنظیمات است:

```text
Host=localhost;Port=5432;Database=benobat;Username=benobat;Password=benobat-dev-only
```

برای استفاده از اطلاعات متفاوت، بدون تغییر فایل تنظیمات، متغیر محیطی زیر را
تنظیم کنید:

```bash
export ConnectionStrings__Default='Host=localhost;Port=5432;Database=benobat;Username=YOUR_USER;Password=YOUR_PASSWORD'
```

در PowerShell:

```powershell
$env:ConnectionStrings__Default='Host=localhost;Port=5432;Database=benobat;Username=YOUR_USER;Password=YOUR_PASSWORD'
```

#### ۲. restore، build و اجرا

تمام فرمان‌ها را از پوشه‌ی ریشه‌ی repository اجرا کنید:

```bash
dotnet restore BeNobat.slnx
dotnet build BeNobat.slnx
dotnet run --project src/BeNobat.Web/BeNobat.Web.csproj --urls http://localhost:8080
```

برنامه هنگام شروع، schema موردنیاز را در دیتابیس ایجاد می‌کند. برای توسعه همراه
با اعمال خودکار تغییرات Razor می‌توانید به‌جای دستور آخر از watch استفاده کنید:

```bash
dotnet watch --project src/BeNobat.Web/BeNobat.Web.csproj run --urls http://localhost:8080
```

### اجرای تست‌ها

با نصب بودن .NET SDK، همه‌ی تست‌ها را از ریشه‌ی پروژه اجرا کنید:

```bash
dotnet test BeNobat.slnx
```

برای اجرای فقط پروژه‌ی تست:

```bash
dotnet test tests/BeNobat.Web.Tests/BeNobat.Web.Tests.csproj
```

### تنظیمات و نکات امنیتی

- مقادیر نام کاربری و رمز عبور موجود در `compose.yaml` و `appsettings.json` فقط
  برای محیط توسعه‌ی محلی هستند؛ در staging یا production از آن‌ها استفاده نکنید.
- در Docker، connection string از متغیر `ConnectionStrings__Default` خوانده
  می‌شود و hostname دیتابیس باید نام سرویس یعنی `postgres` باشد، نه `localhost`.
- برای محیط‌های واقعی، secretها را با environment variable یا secret manager
  تزریق کنید و فایل حاوی رمز واقعی را commit نکنید.
- فایل‌های `pb_data` و `pb_migrations` مرجع مهاجرت PocketBase هستند. برنامه‌ی
  جدید مستقیماً از دیتابیس PocketBase اجرا نمی‌شود.

### رفع اشکال‌های رایج

#### پیدا کردن علت خطای ثبت نوبت در Docker

اگر رابط کاربری یک «کد خطا» نمایش داد، لاگ سرویس وب را باز کنید و همان کد را
جست‌وجو کنید:

```bash
docker compose logs --tail=300 web
docker compose logs --tail=1000 web | grep BOOKING_ERROR_CODE
```

به‌جای `BOOKING_ERROR_CODE` کدی را قرار دهید که در پیام خطای صفحه نمایش داده شده
است. برای مشاهده زنده خطاها نیز اجرا کنید:

```bash
docker compose logs -f web
```

لاگ ثبت نوبت شامل exception کامل و شناسه کسب‌وکار، شعبه، متخصص و زمان انتخابی
است؛ کد خطا فقط برای اتصال پیام قابل‌نمایش به کاربر به جزئیات فنی لاگ استفاده می‌شود.

#### پورت 8080 در حال استفاده است

در `compose.yaml` نگاشت پورت وب را از `8080:8080` به، برای مثال، `8081:8080`
تغییر دهید؛ سپس برنامه را در `http://localhost:8081` باز کنید. برای پیدا کردن
پردازشی که پورت را اشغال کرده است نیز می‌توانید اجرا کنید:

```bash
lsof -i :8080
```

#### سرویس web منتظر PostgreSQL مانده است

وضعیت و لاگ سرویس‌ها را بررسی کنید:

```bash
docker compose ps
docker compose logs postgres
docker compose logs web
```

سرویس `web` فقط بعد از Healthy شدن health check پایگاه داده شروع می‌شود.

#### تغییرات کد در Docker دیده نمی‌شود

Dockerfile کد را هنگام build داخل image کپی می‌کند. پس از تغییر کد image را
دوباره بسازید:

```bash
docker compose up --build -d
```

#### دیتابیس محلی خراب یا ناسازگار شده است

اگر حفظ داده‌های توسعه اهمیت ندارد، volume را reset کنید:

```bash
docker compose down -v
docker compose up --build
```

سپس وب‌اپ مراجعه‌کنندگان در `http://localhost:8080`، پنل کسب‌وکار در
`http://localhost:8080/admin` و health check در
`http://localhost:8080/health` در دسترس است.

## ساختار

- `src/BeNobat.Web`: میزبان ASP.NET Core، Blazor، Identity و REST API
- `src/BeNobat.Web/Domain`: مدل دامنه‌ی مستقل از رابط کاربری
- `src/BeNobat.Web/Infrastructure`: EF Core و PostgreSQL
- `tests/BeNobat.Web.Tests`: تست‌های معماری و دامنه
- `docs/05_DotNetMigrationPlan.md`: مرز فاز اول و نقشه‌ی مهاجرت

## تجربه‌های کاربری فعلی

- صفحه‌ی کشف خدمات و مراکز پیشنهادی برای مراجعه‌کننده
- جریان سه‌مرحله‌ای انتخاب خدمت، زمان و تأیید نوبت
- صفحه‌ی نوبت‌های پیش‌رو و تاریخچه‌ی مراجعه‌کننده
- داشبورد روزانه، تقویم تیم و مدیریت خدمات، شعب، منابع، مشتریان و اعضای تیم برای مدیر مجموعه
- پنل مدیر کل برای مدیریت همهٔ کسب‌وکارها، وضعیت انتشار و نقش‌های دسترسی کاربران

زیرساخت PostgreSQL، Identity API، OpenAPI و health check نیز فعال است. داده‌های
نمونه‌ی رابط کاربری در ادامه‌ی مهاجرت، به vertical sliceهای عملیاتی و دیتابیس
متصل خواهند شد.
