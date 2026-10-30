# Yildirim — اپ اندروید کاملاً لوکال (Kotlin)

اپ نیتیو اندروید با **Kotlin + Jetpack Compose** که تمام قابلیت‌های وب‌اپ مرجع را
بدون هیچ سرور یا Cloudflare روی خود گوشی اجرا می‌کند — همان استایل «داسیه» تیره،
همان فونت‌ها (Inter، Space Grotesk، Fraunces، JetBrains Mono، فونت رونی Orkhon) و
همان انیمیشن‌ها (نویز فیلم، اورب‌های شناور، ورود fade-up، پالس LIVE، استریم چت).

## هیچ سروری وجود ندارد — همه‌چیز لوکال است

| قابلیت | وب (Cloudflare) | این اپ (لوکال روی گوشی) |
| --- | --- | --- |
| قیمت زنده | اسکنر TradingView | WebSocket مستقیم TradingView؛ snapshot اسکنر برای بررسی دستی |
| تقویم اقتصادی | Worker پروکسی | درخواست مستقیم به `chartevents-reuters.tradingview.com` روی IO |
| کندل چارت | iframe ویجت TradingView | چارت native از سوکت چارت TradingView (`data.tradingview.com`)؛ ویجت embed به‌صورت گزینه‌ی اختیاری |
| هشدارها | Durable Object | Room محلی + ارزیابی با هر تیک WebSocket |
| پخش آلارم | پوش FCM | آلارم/ویبره/نوتیفیکیشن تمام‌صفحه‌ی محلی |
| کلیدهای AI | سمت ورکر | ذخیره در DataStore خصوصی اپ روی گوشی |
| چت AI | پراکسی `/api/ai/chat` | تماس مستقیم اپ با خود پراوایدر |
| ژورنال | localStorage مرورگر | Room روی دستگاه |

## صفحات

- **Markets** — یک چارت در هر لحظه با انتخاب‌گر ۴۷ نماد فارکس، رمزارز، فلز و شاخص.
  قیمت‌ها از WebSocket داخلی و مستندنشده‌ی TradingView می‌آیند؛ snapshot اسکنر برای
  بررسی دستی است و خطاها بدون قفل‌کردن رابط کاربری نمایش داده می‌شوند. این پروتکل
  ممکن است تغییر کند و TradingView API عمومیِ پشتیبانی‌شده‌ای برای آن ارائه نمی‌کند.
  خود چارت به‌صورت **native** از سوکت چارت TradingView
  (`chart_create_session → resolve_symbol → create_series`) کشیده می‌شود؛ بنابراین
  دیگر به iframe ویجت embed وابسته نیست که در بسیاری از شبکه‌ها لود نمی‌شود: کندل‌ها،
  تایم‌فریم‌های ۵m/۱۵m/۱h/۴h/۱D، محور قیمت، برچسب آخرین قیمت و در نبود کندل، نمودار
  خطی تیک‌های زنده. کلید `NATIVE / EMBED` هم ویجت رسمی TradingView را در دسترس
  نگه می‌دارد. روی چارت دکمه‌ی **«Draw alert line»** قرار دارد: خط افقی را بکش یا
  لمس کن تا قیمت هدف تعیین شود؛ فیلد عددی، کانال و توضیحات نیز قابل تنظیم‌اند.
- **Alert** — ساخت/ویرایش/حذف هشدار با ذخیره در Room، نرمال‌سازی اعداد فارسی،
  شمارنده‌ی نوت ۵۰۰ کاراکتری، کانال Phone/Telegram/Bale، تاریخچه و دکمه‌ی تست صدا.
  هنگام عبور قیمت، اپ از تاریخچه‌ی قیمت‌های زنده تصویری از چارت با خط هدف می‌سازد؛
  در Phone روی صفحه‌ی آلارم/نوتیفیکیشن بازشده نشان می‌دهد و برای Telegram/Bale به‌صورت
  عکس همراه کپشن مشخصات هشدار می‌فرستد.
- **AI Console + ابزارهای لوکال** — مدل می‌تواند با بلوک ` ```tool ` داده‌های روی
  دستگاه را بخواند: قیمت زنده، هشدارها، تریگرها، خلاصه‌ی ژورنال و تقویم هفتگی. با
  ابزار `draft_alert` پیشنهاد هشدار می‌دهد که فقط بعد از زدن **Save alert** توسط تو
  ذخیره می‌شود (هوش مصنوعی به‌تنهایی هشدار نمی‌سازد — مثل قانون نسخه‌ی وب).
- **Journal** — دفتر native و محلی معاملات بر پایه‌ی Room، هم‌راستا با فیلدها و روند
  Journal وب: جفت‌ارز/بازار، تاریخ، Long/Short، WIN/LOSS/BE، چند استراتژی، سود و زیان
  دلاری، تگ، یادداشت و تا سه تصویر نمودار همراه کپشن. فیلتر بازار/نتیجه/استراتژی/جست‌وجو،
  تحلیل Overview و Strategy Lab و Calendar & Equity، و ورود/خروج JSON نسخه‌ی ۲ دارد.
  ورود، استراتژی‌ها را ادغام می‌کند و فقط شناسه‌های معامله‌ی جدید را اضافه می‌کند؛
  خروج، تصاویر محلی را به data URL فشرده‌ی JPEG تبدیل می‌کند و تصاویر data URL واردشده
  در فایل‌های خصوصی اپ ذخیره می‌شوند.
- **News** — تقویم اقتصادی هفته‌ی جاری، بازسازی‌شده مطابق `news.html`: کارت ابزار
  `01 // WEEK` با بازه‌ی تاریخ به فونت Fraunces، چیپ‌های `All / High / Medium+` با
  خط قرمز داخلی، انتخابگر کشور، و برای هر روز کاری یک کارت (`02 // MON` …) با
  گوشه‌های براکتی، نشان `TODAY`، و ردیف‌های رویداد شامل ساعت محلی و `UTC-4`، نقطه‌ی
  اهمیت، پرچم کشور، برچسب `RELEASED` و ستون‌های Actual/Forecast/Previous. روزها
  همیشه دوشنبه → جمعه و به ترتیب زمانی فهرست می‌شوند، همه‌ی آفست‌های ISO-8601
  پارس می‌شوند و گروه‌بندی روز بر اساس منطقه‌ی زمانی دستگاه است؛ بنابراین تاریخ
  رویدادها دیگر جابه‌جا یا بی‌ترتیب نمایش داده نمی‌شود.
- **AI Console** — شش اسکیل داخلی + اسکیل سفارشی، استریم SSE واقعی، کارت‌های
  اورب/گرید متحرک، hero کلمه‌به‌کلمه، تاریخچه‌ی محلی هر اسکیل و کانال آفلاین Demo.
- **Settings** — تم night/day/dawn، تنظیم توکن و شناسه‌ی کانال بات‌های تلگرام و بله،
  تست ارسال پیام، تست صدای آلارم و مدیریت کلید پراوایدرهای هوش مصنوعی.

## بخش تنظیمات — APIها و کلیدها

۱. **Settings → AI provider keys** کارت پراوایدر موردنظر را باز کنید
   (Mistral، OpenAI، Anthropic، Groq، Gemini یا endpoint سفارشی سازگار با OpenAI).
۲. کلید API را الصاق کنید (برای endpoint سفارشی Base URL و برای همه مدل را وارد کنید)
   و **Save key** بزنید. کلید فقط در حافظه‌ی خصوصی اپ (DataStore) ذخیره می‌شود و
   مستقیم به API خود پراوایدر فرستاده می‌شود؛ هیچ واسطی وجود ندارد.
۳. **Test** کلید را با همان پراوایدر اعتبارسنجی می‌کند و **Use in chat** آن را
   فعال می‌کند. بدون کلید هم کانال **Demo** به‌صورت آفلاین پاسخ می‌دهد.
۴. توکن و شناسه‌ی چت/کانال تلگرام یا بله را در بخش ربات‌ها ثبت کنید؛ گزینه‌ی تست
   پیام، اتصال را بررسی می‌کند. اطلاعات فقط در DataStore خصوصی اپ ذخیره می‌شوند.

## موتور هشدار لوکال

- تا وقتی هشدار فعال وجود دارد و سرویس پایش foreground اجرا می‌شود، هر تیک قیمت
  دریافتی از WebSocket برای بررسی عبور از هدف استفاده می‌شود؛ فاصله‌ی بررسی دوره‌ای
  وجود ندارد.
- هنگام تریگر، رویداد در Room ثبت و هشدار حذف می‌شود. اگر ربات تلگرام/بله تنظیم شده
  باشد، اعلان ارسال می‌شود؛ در صورت شکست ارسال، آلارم محلی با ویبره و صفحه‌ی تمام‌صفحه
  برای توقف پخش می‌شود.
- پروتکل quote در TradingView مستند نشده است؛ دسترس‌پذیری واقعی به شبکه و دستگاه
  بستگی دارد و باید روی دستگاه مقصد آزموده شود.

## بیلد و اجرا

- Android Studio Hedgehog+ و JDK 17 — `minSdk 26` / `targetSdk 34`
- بدون Firebase، بدون FCM، بدون `google-services.json` و بدون هیچ بک‌اندی

```bash
./gradlew assembleDebug
# خروجی: app/build/outputs/apk/debug/app-debug.apk

./gradlew assembleRelease
# خروجی: app/build/outputs/apk/release/app-release-unsigned.apk
```

بیلد ریلیز دیگر lint را به‌عنوان بخشی از ساخت APK اجرا نمی‌کند
(`checkReleaseBuilds = false` در `app/build.gradle.kts`). پاس lint مخصوص ریلیز،
هنگام بیلد آرتیفکت `com.android.tools.lint:lint-gradle` را جداگانه دانلود می‌کند و
روی شبکه‌ها/میرورهایی که این آرتیفکت در دسترس نیست، کل بیلد ریلیز با خطای
`Could not find com.android.tools.lint:lint-gradle:<version>` شکست می‌خورد، در حالی
که کد کامپایل شده است. اگر تحلیل استاتیک می‌خواهی، جداگانه اجرا کن:

```bash
./gradlew :app:lintRelease
```

### ویرایش `app/build.gradle.kts`

داخل اسکریپت Gradle Kotlin DSL، نام `java` به اکستنشن `java { }` گریدل اشاره می‌کند؛
پس نام‌های کامل مثل `java.text.SimpleDateFormat` یا `java.util.Date` با خطای
`Unresolved reference: text / util` رد می‌شوند. این کلاس‌ها را در بالای فایل
import کن و از نام کوتاه استفاده کن — `repairSources` همین کار را می‌کند.

### اگر یک فایل صدها خطای «Expecting a top level declaration» داد

این خطا مربوط به کامپایلر نیست؛ فایل روی دیسک خراب شده است: یا نشانه‌های
مرج گیت (`<<<<<<<` / `>>>>>>>`) در فایل مانده‌اند، یا نسخه‌ی قدیمی فایل و نسخه‌ی
جدید پشت‌سرهم نوشته شده‌اند (استخراج دوباره‌ی یک zip روی پوشه‌ی موجود دقیقاً همین
کار را می‌کند و حجم فایل دو برابر می‌شود).

تسک `checkSourceIntegrity` قبل از هر بیلد اجرا می‌شود، نام فایل‌های خراب و تعداد
نشانه‌های مرج را می‌گوید و دستور ترمیم آماده چاپ می‌کند:

```
> Task :app:checkSourceIntegrity FAILED
Corrupted source files in this working copy (2):
  app/src/main/java/.../NewsScreen.kt - 6 merge markers (first at line 412)
  app/src/main/java/.../MarketsScreen.kt - the file was written twice (more than one 'package' line)

Fix the checkout instead of editing around it. Any of these works:
  1) Restore only the files listed above, from the main branch:
     git checkout origin/main -- app/src/main/java/.../NewsScreen.kt app/src/main/java/.../MarketsScreen.kt
  2) Re-sync the whole tree (drops uncommitted edits):
     git fetch origin && git reset --hard origin/main
  3) Not a git checkout? Extract/clone into an EMPTY folder instead of
     over the existing one, or overwrite exactly the files listed above
     with the copies from the archive.
```

گزینهٔ ۱ کم‌خطرترین است: فقط همان فایل‌های خراب را ترمیم می‌کند و بقیهٔ کارِ
ذخیره‌نشده‌ات دست‌نخورده می‌ماند. قبل از گزینهٔ ۲ از تغییرات commit‌نشده بکاپ بگیر.

### ترمیم خودکار از داخل بیلد

لازم نیست دستی کاری کنی؛ بگذار Gradle فایل‌ها را از گیت برگرداند:

```bash
./gradlew repairSources
```

اول فهرست فایل‌های خراب را نشان می‌دهد، از هر فایلی که می‌خواهد جایگزین کند یک کپی
در `build/source-backup/<timestamp>/` می‌گذارد، دقیقاً همان فایل‌ها را از
`origin/main` (و اگر نبود `main` و بعد `HEAD`) برمی‌گرداند، دوباره اسکن می‌کند و
تازه بعد از آن موفقیت را اعلام می‌کند. فایل‌های سالم دست‌نخورده می‌مانند و اجرای
دوباره هیچ کاری نمی‌کند. اگر پوشه اصلاً git نباشد، حدس نمی‌زند و می‌گوید آرشیو را
در یک پوشهٔ خالی استخراج کن.


## معماری

```
app/src/main/java/com/pricealert/dossier
├── data/
│   ├── local/PriceApi.kt        # snapshot مستقیم TradingView، روی IO
│   ├── local/EventsApi.kt       # تقویم مستقیم TradingView، روی IO
│   ├── ai/Providers.kt          # کاتالوگ پراوایدرها، ماسک و اعتبارسنجی کلید
│   ├── ai/Skills.kt             # شش اسکیل داخلی + ادغام با اسکیل‌های سفارشی Room
│   ├── ai/AiEngine.kt           # استریم OpenAI/Anthropic/Gemini + دموی آفلاین
│   ├── SettingsStore.kt         # DataStore: تم، کلیدها و اطلاعات ربات‌ها
│   └── db/DossierDatabase.kt    # Room: هشدار، تریگر، ژورنال، اسکیل، چت
├── alert/                       # پایش WebSocket، AlarmPlayer، صفحه‌ی توقف
└── ui/                          # Compose: theme، کامپوننت‌های داسیه و شش صفحه
```

### تسک `checkNamedArguments` — پارامتر تغییرنام‌داده‌شده را قبل از کامپایلر بگیر

اگر نام یک پارامتر کامپوزبل عوض شود (مثلاً `country` به `selected` در
`CountrySelector`) و فراخوانی‌ها به‌روز نشوند، کامپایلر دو خطای جفتی
`No parameter with name 'country' found` و `No value passed for parameter
'selected'` را نشان می‌دهد — معمولاً بعد از آن‌که Gradle تمام زنجیرهٔ Android و
Compose را دانلود کرد. تسک `checkNamedArguments` در هر `preBuild` اجرا می‌شود و
هیچ نیازی به Android SDK ندارد، پس در چند ثانیه شکست می‌خورد:

```
> Task :app:checkNamedArguments FAILED
Call sites do not match their declarations (1):
  app/src/main/java/.../NewsScreen.kt:443 - CountrySelector() has no parameter 'country' — declared as (selected, countries, onSelect)

Fix the call site (or rename the parameter). This check needs no
Android SDK, so it also catches the mistake behind
'no parameter with name' / 'no value passed for parameter'.
To skip it: ./gradlew assembleDebug -x checkNamedArguments
```

این تسک آرگومان‌های نام‌دار را با تعریف همان تابع در همان فایل مقایسه می‌کند،
آرگومان‌ها را با در نظر گرفتن براکت‌ها جدا می‌کند (پس لامبدای انتهایی و مقدار
پیش‌فرض به‌اشتباه آرگومان شمرده نمی‌شوند)، کامنت‌ها و رشته‌ها را نادیده می‌گیرد و
هر تابعی که بیش از یک‌بار تعریف شده باشد را رد می‌کند — یعنی override و overload
هرگز گزارش نمی‌شوند. برای نادیده گرفتن در یک بیلد: `-x checkNamedArguments`.

## داده‌ی زنده: هر صفحه وقتی TradingView 문제 دارد چه می‌کند

**بازار و چارت.** کارت بازار از ویجت رسمی Advanced Chart استفاده می‌کند (کندل
با کیفیت بالا، زوم دو‌انگشتی، جابه‌جایی و کراس‌هیر). اگر ویجت روی شبکه‌ی فعلی
باز نشود، خودکار به رندر بومی سوییچ می‌کند که حالا همان ژست‌ها را دارد: دو انگشت
برای زوم، کشیدن افقی برای حرکت در تاریخ، دو ضربه برای برگشت به آخرین کندل‌ها.

**قیمت‌ها.** قیمت زنده از سوکت TradingView می‌آید. وقتی سوکت قطع باشد (شبکه‌ی
فیلترشده، پروکسی، رادیو خوابیده)، هر ~۱۲ ثانیه از REST اسکنر استفاده می‌شود و
همان قیمت‌ها در همان فلوها منتشر می‌شوند. پس کارت بازار دیگر «NO QUOTE YET»
نمی‌ماند و خط وضعیت می‌گوید کدام مسیر فعال است.

**الرت‌ها.** عبور از قیمت هم توسط سرویس مانیتور و هم داخل پروسه‌ی اپ بررسی
می‌شود؛ روی تیک سوکت و روی فالبک REST. باز کردن صفحه‌ی الرت هم بلافاصله یک
اسنپ‌شات را چک می‌کند و بعد هر یک دقیقه تا وقتی صفحه باز است.

## خبر و تقویم اقتصادی

* تقویم همیشه از ساعت دستگاه پیروی می‌کند: اگر هفته عوض شود و اپ در حافظه بماند،
  لیست خودش را دوباره بارگذاری می‌کند و روی هفته‌ی قبلی گیر نمی‌کند.
* کارت **امروز** اول کشیده می‌شود (مثل خود سایت)؛ پس روز جمعه صفحه روی جمعه باز
  می‌شود، نه روی دوشنبه.
* کلیدهای `‹` و `›` هفته‌ی قبل/بعد را نشان می‌دهند و `THIS WEEK` برمی‌گردد؛ کش هر
  هفته جداگانه است.
* چیپ‌های All / High / Medium+ تعدادِ تطابق را نشان می‌دهند و درخواست با
  `minImportance=-1` ارسال می‌شود تا فیلتر روی لیست کامل اعمال شود.
