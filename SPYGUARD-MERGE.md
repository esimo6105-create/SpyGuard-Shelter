# SpyGuard × Shelter — النسخة المدمجة

هذا الـ fork من **Shelter** يحتوي الآن على **SpyGuard** مدمجًا داخله في تطبيق واحد (APK واحد، نفس الحزمة `net.typeblog.shelter`، وما زال **بدون إذن الإنترنت**).

## ماذا يعني الدمج؟

- أيقونتان في المشغّل من نفس الـ APK:
  - **Shelter** — إدارة ملف العمل، النسخ إليه، التجميد، الإعدادات.
  - **SpyGuard** — فحص كل التطبيقات، درجة الخطورة، الأذونات، الوصول الخاص، الموقع المزيف، التحصين الشامل (روت)، الدليل.
- **العزل المباشر:** من تفاصيل أي تطبيق في SpyGuard (أو من قائمة «أسرع عزل» في تبويب الدرع) اضغط **«عزل في Shelter»** → يُفتح Shelter ويطلب من خدمة ملف العمل تثبيت نسخة من التطبيق داخل ملف العمل المعزول (يوافق المستخدم في مثبّت أندرويد). لا حاجة للبحث عنه يدويًا في Shelter.
- **مع الروت (الوضع الافتراضي لهذا الـ fork):**
  - زر العزل في SpyGuard يكتشف ملف العمل تلقائيًا (`pm list users` + علم `FLAG_MANAGED_PROFILE`) ثم يثبّت التطبيق **صامتًا** داخل ملف العمل عبر جلسة `pm install-create/write/commit --user <id>` (ويعالج التطبيقات ذات الـ Split APKs، ويستخدم `pm install-existing --user <id>` لتطبيقات النظام).
  - إن فشل التثبيت الصامت (أو لم يوجد ملف عمل) يفتح Shelter ويكمل بالطريقة التفاعلية العادية.
  - كل إمكانات SpyGuard الأخرى (سحب الأذونات `pm revoke`، `appops ignore`، الإيقاف القسري، التعطيل، الموقع المزيف) تعمل بالروت كما هي.
- **الفحص داخل ملف العمل:** افتح أيقونة SpyGuard الموجودة داخل ملف العمل لمراجعة التطبيقات المعزولة.
- زر **«فتح إدارة Shelter»** في تبويب الدرع.

## كيف يعمل العزل تقنيًا

**المسار الصامت بالروت (المفضّل):**

1. `ShelterBridge.workProfileUserId()` ينفّذ `pm list users` ويختار المستخدم الذي يحمل علم `FLAG_MANAGED_PROFILE` (0x20) وهو غير المستخدم الحالي.
2. `ShelterBridge.isolateWithRoot(pkg, userId)`:
   - إن كان التطبيق مثبتًا أصلًا في ملف العمل → `ALREADY_INSTALLED`.
   - إن كان تطبيق نظام → `pm install-existing --user <id> <pkg>`.
   - غير ذلك: ينسخ كل ملفات APK (بما فيها splits) إلى `/data/local/tmp/spyguard_iso`، يحسب الحجم الكلي، ينشئ جلسة `pm install-create -r -d --user <id> -S <size>`، يكتب كل APK بـ `pm install-write`، ثم `pm install-commit`، وينظّف المجلد.
3. عند أي فشل → fallback تلقائي إلى مسار Shelter التفاعلي.

**المسار التفاعلي عبر Shelter (بدون روت):**

1. `com.spyguard.app.ShelterBridge.isolate(ctx, pkg)` يفتح `net.typeblog.shelter.ui.MainActivity` مع extra باسم `spyguard_isolate_pkg`.
2. `MainActivity` (المعدّل) يخزّن الحزمة في `mPendingIsolate`؛ وعند اكتمال قائمة التطبيقات يستدعي `AppListFragment.consumePendingIsolate()` ثم `isolatePackage(pkg)`.
3. `isolatePackage` يقرأ قائمة تطبيقات الملف الرئيسي عبر `IShelterService.getApps(..., true)`، يجد `ApplicationInfoWrapper` المطلوب، ثم يستدعي `installOrUninstall(app, true)` نفسه المستخدم في Shelter.
4. `ShelterService` في ملف العمل ينفّذ `installApp` → `DummyActivity` → مثبّت الحزمة الرسمي.

## الملفات المضافة / المعدلة

**جديدة:**

- `app/src/main/java/com/spyguard/app/*.kt` — 13 ملف SpyGuard + `ShelterBridge.kt` (جسر العزل: المسار التفاعلي عبر Shelter + المسار الصامت بالروت `isolateWithRoot`)
- `app/src/main/res/drawable/ic_spyguard.xml` — أيقونة SpyGuard
- `app/src/main/res/values/spyguard.xml` — ثيم `Theme.SpyGuard` واسم التطبيق
- `.github/workflows/build.yml` — بناء APK عبر GitHub Actions (JDK 17، Android SDK 34+35، Gradle 8.7)
- `SPYGUARD-MERGE.md` — هذا الملف

> ملاحظة: تم تحديث `libs/SetupWizardLibrary` إلى فرع `main` (commit `ae5ee4b`) لأن النسخة القديمة كانت تستخدم `compileSdkVersion 26` بدون `namespace` ولن تُبنى مع AGP 8.6.

**معدّلة:**

- `app/src/main/AndroidManifest.xml` — إذن `QUERY_ALL_PACKAGES` (لفحص كل التطبيقات) + أنشطة SpyGuard
- `app/src/main/java/net/typeblog/shelter/ui/MainActivity.java` — استقبال `EXTRA_ISOLATE_PACKAGE` و `consumePendingIsolate()`
- `app/src/main/java/net/typeblog/shelter/ui/AppListFragment.java` — `isolatePackage(pkg)` وتنفيذ الطلب المعلّق بعد تحديث القائمة
- `app/src/main/res/values/strings.xml` و `values-ar/strings.xml` — رسالة عدم العثور على التطبيق
- `build.gradle` — إضافة Kotlin Gradle Plugin 1.9.24
- `app/build.gradle` — `kotlin-android` + `jvmTarget 1.8` + قيم احتياطية لـ versionCode/versionName عند البناء بدون git tags

## البناء

1. أنشئ مستودعًا على GitHub وارفع محتويات مجلد `Shelter` (بما فيها `libs/SetupWizardLibrary`).
2. تبويب **Actions** → **Build SpyGuard-Shelter APK** → **Run workflow**.
3. نزّل الـ Artifact باسم **SpyGuard-Shelter-debug-apk** (ملف `app-debug.apk`).

أو محليًا (يحتاج JDK 17 + Android SDK platforms 34 و 35):

```bash
gradle :app:assembleDebug
```

## ملاحظات مهمة قبل التثبيت

- **أزل أي نسخة سابقة من Shelter أولًا** (المنشورة من F-Droid/المتجر بتوقيع مختلف) — لا يمكن التحديث فوقها. إزالة Shelter تحذف ملف العمل وتطبيقاته، لذا:
  1. احذف ملف العمل من: الإعدادات ← الحسابات ← العمل (أو إعدادات Shelter).
  2. أزل تثبيت Shelter القديم.
  3. ثبّت `app-debug.apk` الجديد ثم أعد إعداد ملف العمل من شاشة Shelter.
- بعد الإعداد ستجد أيقونتين: **Shelter** و **SpyGuard** (داخل الملف الرئيسي وملف العمل).
- العزل يعمل فقط من الملف الرئيسي (زر العزل يختفي تلقائيًا عند فتح SpyGuard داخل ملف العمل).
- التطبيق لا يطلب `INTERNET`؛ الفحص والعزل وإدارة ملف العمل كلها محلية بالكامل.
- **لم تُختبر الترجمة محليًا** (لا يوجد JDK/Android SDK على هذا الجهاز)؛ أول تشغيل لـ GitHub Actions هو الاختبار الفعلي. لو فشل البناء، أرسل اسم الـ step وسجل الخطأ.
