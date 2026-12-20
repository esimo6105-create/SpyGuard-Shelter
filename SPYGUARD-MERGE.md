# SpyGuard × Shelter — النسخة المدمجة (روت)

هذا الـ fork من **Shelter** يحتوي على **SpyGuard** مدمجًا داخله في تطبيق واحد (APK واحد، نفس الحزمة `net.typeblog.shelter`، وما زال **بدون إذن الإنترنت**). المستودع: <https://github.com/esimo6105-create/SpyGuard-Shelter>

## ماذا يعني الدمج؟

- أيقونتان في المشغّل من نفس الـ APK:
  - **Shelter** — إدارة ملف العمل، النسخ إليه، التجميد، الإعدادات.
  - **SpyGuard** — 5 تبويبات:
    1. **التطبيقات** — فحص كل التطبيقات ودرجة الخطورة والأذونات وسبب كل درجة.
    2. **الدرع** — الموقع المزيف، التحصين الشامل، «من يستطيع رؤية نشاطك الآن»، العزل في Shelter + «أسرع عزل» لأخطر 5 تطبيقات.
    3. **المختبر** — مراقبة نشاط الجهاز مباشرة بالروت (تفاصيل أدناه).
    4. **الدفاع** — فتح شاشات النظام الحساسة + أدوات روت (العمليات، اتصالات الشبكة، Accessibility) + **إعداد ملف العمل بالروت**.
    5. **الدليل** — خطوات عملية مرتبة.
- **بدون روت** يعمل كل شيء ما عدا أدوات الروت (تظهر رسالة واضحة بدلًا منها).

## المختبر (Lab) — يراقب النشاط لحظة بلحظة

تبويب «المختبر» يقرأ حالة النظام بالروت ويعرضها محليًا فقط:

- **التطبيق في المقدمة الآن**: يُحدَّث كل ٢٫٥ ثانية (`dumpsys activity activities` / `dumpsys window`).
- **سجل النشاط المباشر**: يسجّل بوقت كل تطبيق يُفتح (▶ فتح)، وكل تطبيق يبدأ في الخلفية (⚙ يعمل الآن)، وكل تطبيق يتوقف (⏹ توقف). يُحفظ آخر 60 حدثًا في الذاكرة ويمكن مسحه.
- **فحص شامل** (زر):
  - التطبيقات التي تعمل الآن مع أرقام العمليات (PIDs) وعدد عمليات النظام الأخرى.
  - اتصالات الشبكة النشطة لكل عملية (المضيف البعيد والمنفذ والحالة) عبر `ss -tunp`.
  - أقفال الاستيقاظ (Wake Locks) التي تمنع الجهاز من النوم.
  - آخر التطبيقات المستخدمة.
  - قائمة **إيقاف قسري سريع** لأكثر 8 تطبيقات تشغيلًا خطورة (بالروت `am force-stop`).

## العزل في ملف العمل

**المسار الصامت بالروت (المفضّل):**

1. `ShelterBridge.workProfileUserId()` ينفّذ `pm list users` ويختار المستخدم الذي يحمل علم `FLAG_MANAGED_PROFILE` (0x20) وهو غير المستخدم الحالي.
2. `ShelterBridge.isolateWithRoot(pkg, userId)`:
   - إن كان التطبيق مثبتًا أصلًا في ملف العمل → `ALREADY_INSTALLED`.
   - إن كان تطبيق نظام → `pm install-existing --user <id> <pkg>`.
   - غير ذلك: ينسخ كل ملفات APK (بما فيها splits) إلى `/data/local/tmp/spyguard_iso`، يحسب الحجم الكلي، ينشئ جلسة `pm install-create -r -d --user <id> -S <size>`، يكتب كل APK بـ `pm install-write`، ثم `pm install-commit`، وينظّف المجلد.
3. عند أي فشل → fallback تلقائي إلى مسار Shelter التفاعلي.

**المسار التفاعلي عبر Shelter (بدون روت):**

1. `com.spyguard.app.ShelterBridge.isolate(ctx, pkg)` يفتح `net.typeblog.shelter.ui.MainActivity` مع extra باسم `spyguard_isolate_pkg`.
2. `MainActivity` يخزّن الحزمة في `mPendingIsolate`؛ وعند اكتمال قائمة التطبيقات يستدعي `AppListFragment.consumePendingIsolate()` ثم `isolatePackage(pkg)`.
3. `isolatePackage` يقرأ قائمة تطبيقات الملف الرئيسي عبر `IShelterService.getApps(..., true)`، يجد `ApplicationInfoWrapper` المطلوب، ثم يستدعي `installOrUninstall(app, true)`.
4. `ShelterService` في ملف العمل ينفّذ `installApp` → `DummyActivity` → مثبّت الحزمة الرسمي.

## إعداد ملف العمل بالروت (بدون معالج الإعداد)

على الأجهزة المروتة قد يفشل معالج إعداد Shelter العادي (أو يُلغى). لذلك أضفنا مسارًا مباشرًا بالروت:

1. عند فشل/إلغاء المعالج، أو عند عدم وجود ملف عمل رغم اكتمال الإعداد، يعرض Shelter نفسه خيار **«إعداد الآن (روت)»**.
2. كما يمكن تشغيله يدويًا من SpyGuard → تبويب **الدفاع** → **«إعداد ملف العمل بالروت»**.
3. ما ينفّذه `RootProvision.provision()` (`app/src/main/java/com/spyguard/app/RootProvision.kt`):

```sh
pm create-user --profileOf 0 --managed ShelterWork
am start-user -w <id>
pm install-existing --user <id> net.typeblog.shelter
dpm set-profile-owner --user <id> net.typeblog.shelter/.receivers.ShelterDeviceAdminReceiver
```

4. بعدها يضبط `PREF_HAS_SETUP=true` ويستدعي `bindServices()` — فيبدأ Shelter بالعمل مباشرة مع ملف العمل الجديد، ويبدأ `DummyActivity` داخل الملف بفرض السياسات (`enforceWorkProfilePolicies`) وربط الخدمة.

إن فشل `pm create-user` يجرب `provision()` تلقائيًا خطوتين إضافيتين (`resetprop fw.max_users 4` ثم `setenforce 0` مؤقتًا)، وإن استمر الفشل يعرض **تقرير تشخيص كامل** بدلًا من رسالة الخطأ وحدها.

## سامسونج المروتة + Knox («couldn't create User»)

عند كسر حماية Knox بالروت (warranty bit = 1) يمنع نظام سامسونج نفسه إنشاء **ملف عمل مُدار**، فيفشل Shelter وIsland وSpyGuard بالخطأ نفسه:

```
Error: couldn't create User.
FAILED: work profile was not created
```

هذا **قيد من نظام التشغيل وليس خطأً في التطبيق**. الحلّان المدعومان في التطبيق:

### 1) تفعيل ملف العمل الحقيقي (Shelter) — يحتاج خطوات من المستخدم

- **إصلاح إعدادات Magisk** (زر في تبويب الدفاع، أو يدويًا من إعدادات Magisk):
  - Multiuser Mode ← **Device Owner Managed** (`multiuser_mode = 1`)
  - Mount Namespace Mode ← **Inherit namespace** (`mnt_ns = 1`)
  - ثم إعادة تشغيل الجهاز.
- تثبيت **LSPosed (Zygisk)** + وحدة **KnoxPatch** (+ Enhancer إن أمكن)، تفعيل KnoxPatch من LSPosed بالنطاق الموصى به، ثم إعادة التشغيل.
- الروابط:
  - الشرح: <https://xdaforums.com/t/shelter-island-insular-work-profile-on-rooted-samsung-phone.4562273>
  - KnoxPatch: <https://github.com/salvogiangri/KnoxPatch/releases>
  - LSPosed: <https://github.com/LSPosed/LSPosed/releases>
- بعدها اضغط **«إعداد ملف العمل بالروت»** مرة أخرى.

زر **«تشخيص منع ملف العمل»** في تبويب الدفاع يعرض: الجهاز والإصدار، `pm get-max-users`، `pm list users`، warranty bit / Knox، إصدار Magisk وإعداداته ووحداته، هل LSPosed وKnoxPatch مثبّتان، ثم الخطوات والروابط.

### 2) مساحة العزل البديلة: مستخدم ضيف (تعمل فورًا بالروت، بدون KnoxPatch)

سامسونج تسمح بإنشاء **مستخدم ضيف** حتى مع Knox المكسور. يضيف `GuestSpace.kt` مساحة عزل كاملة بالروت:

1. `pm create-user --guest SpyGuard` (أو إعادة استخدام ضيف موجود).
2. `am start-user -w <id>` ثم تثبيت SpyGuard داخل المساحة: `pm install-existing --user <id> net.typeblog.shelter` (وإن فشل: نسخ APK بجلسة `pm install-create/write/commit --user <id>`).
3. تجهيز الروت داخل المساحة (إن وُجد Magisk): تثبيت تطبيق Magisk Manager في المستخدم الضيف وضبط `multiuser_mode = 2` (User Independent) لتظهر نافذة منح الروت داخل المساحة.
4. **عزل أي تطبيق**: «عزل في Shelter» أو «أسرع عزل» في تبويب الدرع → عند غياب ملف العمل يُنشئ/يستخدم المستخدم الضيف ويثبّت التطبيق داخله بصمت عبر `ShelterBridge.isolateWithRoot(pkg, guestId)`.
5. **الدخول**: SpyGuard ← الدفاع ← «الدخول إلى مساحة العزل» (`am switch-user <id>`).
6. **الخروج**: داخل المساحة افتح SpyGuard ← زر **«العودة إلى المستخدم الرئيسي»** (`am switch-user 0`)، وإن لم يتوفر الروت داخل الضيف أعد تشغيل الجهاز (يعود تلقائيًا إلى المستخدم 0).
7. **الحذف**: SpyGuard ← الدفاع ← «حذف مساحة العزل» (`am force-stop` للمستخدم ثم `pm remove-user`).

المستخدم الضيف مساحة منفصلة تمامًا: تطبيقاته لا ترى ملفات المستخدم الرئيسي ولا جهات اتصاله ولا رسائله ولا حساباته. الفرق عن ملف العمل أن Shelter لا يدير التطبيقات داخله (لا توجد خدمة ملف عمل)، بل SpyGuard نفسه المثبّت داخل المساحة. بعض إصدارات One UI الحديثة جدًا قد تمنع إنشاء الضيف أيضًا؛ في هذه الحالة يظهر الخطأ وتحتاج طريق KnoxPatch أعلاه.

## الملفات المضافة / المعدلة

**جديدة:**

- `app/src/main/java/com/spyguard/app/*.kt` — 13 ملف SpyGuard +:
  - `ShelterBridge.kt` — جسر العزل (تفاعلي + صامت بالروت + اكتشاف ملف العمل)
  - `RootProvision.kt` — إنشاء/إصلاح ملف العمل بالروت + التشخيص + إصلاح إعدادات Magisk
  - `GuestSpace.kt` — مساحة العزل البديلة (مستخدم ضيف): إنشاء، تثبيت تطبيقات، دخول/خروج، حذف
  - `Lab.kt` — تبويب المختبر (المراقبة الحية + الفحص الشامل + الإيقاف القسري)
- `app/src/main/res/drawable/ic_spyguard.xml` — أيقونة SpyGuard
- `app/src/main/res/values/spyguard.xml` — ثيم `Theme.SpyGuard` واسم التطبيق
- `.github/workflows/build.yml` — بناء APK عبر GitHub Actions (JDK 17، Android SDK 34+35 من SDK المثبت مسبقًا على الـ runner، Gradle 8.7)
- `SPYGUARD-MERGE.md` — هذا الملف

> ملاحظة: تم تحديث `libs/SetupWizardLibrary` إلى فرع `main` (commit `ae5ee4b`) لأن النسخة القديمة كانت تستخدم `compileSdkVersion 26` بدون `namespace` ولن تُبنى مع AGP 8.6. المكتبة الآن جزء من المستودع مباشرة (لا submodule).

**معدّلة:**

- `app/src/main/AndroidManifest.xml` — إذن `QUERY_ALL_PACKAGES` (لفحص كل التطبيقات) + أنشطة SpyGuard
- `app/src/main/java/com/spyguard/app/ShelterBridge.kt` — `isolateSmart` يجرّب: ملف العمل بالروت ← مساحة الضيف بالروت ← Shelter التفاعلي
- `app/src/main/java/com/spyguard/app/MainActivity.kt` — شريط «أنت داخل مساحة العزل» + زر العودة عند تشغيل SpyGuard داخل المستخدم الضيف
- `app/src/main/java/com/spyguard/app/Screens.kt` — بطاقة مساحة العزل + أزرار التشخيص وإصلاح إعدادات Magisk
- `app/src/main/java/net/typeblog/shelter/ui/MainActivity.java` — استقبال `EXTRA_ISOLATE_PACKAGE`، `consumePendingIsolate()`، وعرض خيار الإعداد بالروت عند فشل المعالج أو غياب ملف العمل
- `app/src/main/java/net/typeblog/shelter/ui/AppListFragment.java` — `isolatePackage(pkg)` وتنفيذ الطلب المعلّق بعد تحديث القائمة
- `app/src/main/res/values/strings.xml` و `values-ar/strings.xml` — رسائل العزل والإعداد بالروت
- `build.gradle` — إضافة Kotlin Gradle Plugin 1.9.24
- `app/build.gradle` — `kotlin-android` + `jvmTarget 1.8` + قيم احتياطية لـ versionCode/versionName عند البناء بدون git tags

## البناء

- **GitHub Actions:** أي push إلى `main` (أو **Actions → Build SpyGuard-Shelter APK → Run workflow**) يبني الـ APK. نزّل الـ Artifact باسم **SpyGuard-Shelter-debug-apk** (ملف `app-debug.apk`).
- محليًا (يحتاج JDK 17 + Android SDK platforms 34 و 35):

```bash
gradle :app:assembleDebug
```

## ملاحظات مهمة قبل التثبيت

- **أزل أي نسخة سابقة من Shelter أولًا** (المنشورة من F-Droid/المتجر بتوقيع مختلف) — لا يمكن التحديث فوقها. إزالة Shelter تحذف ملف العمل وتطبيقاته، لذا:
  1. احذف ملف العمل من: الإعدادات ← الحسابات ← العمل (أو إعدادات Shelter).
  2. أزل تثبيت Shelter القديم.
  3. ثبّت `app-debug.apk` الجديد ثم أعد إعداد ملف العمل (معالج عادي أو «إعداد الآن (روت)»).
- بعد الإعداد ستجد أيقونتين: **Shelter** و **SpyGuard** (وداخل ملف العمل تظهر أيقونة SpyGuard لفحص التطبيقات المعزولة).
- العزل يعمل فقط من الملف الرئيسي (زر العزل يختفي تلقائيًا عند فتح SpyGuard داخل ملف العمل).
- التطبيق لا يطلب `INTERNET`؛ الفحص والعزل والمختبر وإدارة ملف العمل كلها محلية بالكامل.
- عند أول طلب روت يظهر مربّع Magisk/KernelSU — اسمح «دائمًا» حتى تعمل أدوات الروت والمختبر والإعداد الصامت.
