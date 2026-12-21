# My Family 💜

تطبيق أندرويد خاص بالعيلة بس: شات، مواقع الأفراد على الخريطة، نداء بصوت عالي، وزرار استغاثة للأطفال.
مش للنشر على المتجر. الـ APK بيتبني أوتوماتيك على GitHub Actions.

## إزاي بيشتغل (ملخص)
- **Firebase** (Auth + Firestore) هو اللي بينقل الرسائل والمواقع بين الأجهزة.
- كل العيلة بتدخل بـ **حساب واحد مشترك** (كود العيلة = كلمة السر). الكود نفسه هو **PIN** إعدادات الأهل على أجهزة الأطفال.
- خدمة دايمة في الخلفية بتسمع للنداءات وتبعت الموقع (بتستخدم GPS الجهاز مش خدمات جوجل، فتشتغل على هواوي).
- الخريطة OpenStreetMap (من غير أي API key).

---

## الخطوة 1: إعداد Firebase (مرة واحدة)
1. ادخل https://console.firebase.google.com ← **Add project** (اسمه My Family، وقفل Google Analytics).
2. من صفحة المشروع اضغط أيقونة **Android** وسجّل التطبيق بالاسم ده بالظبط: `com.myfamily.app` ← **Register app** ← نزّل **google-services.json** (احتفظ بيه، ما ترفعوش على GitHub).
3. من القائمة: **Build ← Authentication ← Get started ← Sign-in method ← Email/Password ← Enable ← Save**.
4. **Build ← Firestore Database ← Create database** ← اختار أقرب منطقة (مثلاً `eur3` أو `europe-west`) ← **Production mode**.
5. في تبويب **Rules** امسح اللي موجود والصق محتوى ملف `firestore.rules` اللي في المشروع ← **Publish**.

## الخطوة 2: مفتاح التوقيع (Keystore) — مرة واحدة وماتضيعوش!
مفتاح التوقيع ضروري عشان التحديثات تتثبت فوق النسخة القديمة من غير ما تمسح التطبيق. لو ضاع هتضطر تمسح التطبيق من كل الأجهزة وتبدأ من الأول.

على ويندوز (محتاج JDK؛ لو مش عندك: `winget install EclipseAdoptium.Temurin.17.JDK`):

```powershell
keytool -genkeypair -v -keystore myfamily.jks -alias myfamily -keyalg RSA -keysize 2048 -validity 36500
```
هيسألك على باسورد (اكتبه واحفظه) وبيانات (ممكن أي حاجة). بعدين حوّله لنص:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("myfamily.jks")) | Set-Clipboard
```
وكمان حوّل google-services.json:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("google-services.json")) | Set-Clipboard
```

## الخطوة 3: أسرار GitHub
في الريبو: **Settings ← Secrets and variables ← Actions ← New repository secret**، وضيف 5 أسرار:

| الاسم | القيمة |
|---|---|
| `GOOGLE_SERVICES_JSON` | نص base64 لملف google-services.json |
| `KEYSTORE_BASE64` | نص base64 لملف myfamily.jks |
| `KEYSTORE_PASSWORD` | باسورد الـ keystore |
| `KEY_ALIAS` | `myfamily` |
| `KEY_PASSWORD` | نفس باسورد الـ keystore (لو ما حددتش غيره) |

## الخطوة 4: البناء
- ارفع ملفات المشروع على الريبو (فرع `main`). كل push بيبني نسخة جديدة.
- ادخل تبويب **Actions** وراقب الـ build. لو فشل افتح الـ log وابعتهولي.
- بعد النجاح: تبويب **Releases** ← نزّل ملف `MyFamily-vN.apk`.
- التحديث من جوه التطبيق: الإعدادات ⚙️ ← 🔄 التحديثات ← "دوّر على تحديث" ← "نزّل وثبّت". ده بيشتغل بس لو الريبو **public** (Settings ← Danger Zone ← Change visibility). الأسرار مش في الكود فمفيش خطر.

## الخطوة 5: التثبيت على الموبايلات
1. انقل الـ APK للموبايل وافتحه (فعّل "التثبيت من مصادر غير معروفة" لو طلب). لو ظهر تحذير Play Protect اختار "تثبيت على أي حال".
2. أول جهاز: اضغط **"اعمل عيلة جديدة"** واكتب كود العيلة. باقي الأجهزة: **"انضم"** بنفس الكود.
3. أضف أفراد العيلة (أهل / أطفال) واختار كل واحد شكله، وعلى كل جهاز اختار "إنت مين؟".
4. اتبع شاشة **الصلاحيات** بالترتيب على كل جهاز. دي أهم خطوة لعمل التطبيق والشاشة مقفولة.
5. جرّب **"جرّب النداء"** من الإعدادات عشان تتأكد إن الصوت عالي.

### ملاحظات للأجهزة
- **شاومي (MIUI/HyperOS):** فعّل Autostart، وفي إعدادات البطارية للتطبيق اختار "No restrictions"، وثبّت التطبيق في قائمة التطبيقات الأخيرة (قفل).
- **هواوي:** App launch ← My Family ← Manage manually وفعّل الثلاثة (Auto-launch / Secondary launch / Run in background). الخرائط والرسائل شغالة من غير خدمات جوجل، لكن لو Firebase ما اتصلش على جهاز بعينه قولي.
- **سامسونج:** Battery ← Background usage limits ← شيل My Family من Sleeping apps / Deep sleeping apps.
- لو التطبيق اتقفل بـ "Force stop" بإيدك، لازم تفتحه تاني مرة بإيدك.

## هيكل الداتا (Firestore)
- `members/{id}`: الاسم، الدور (parent/child)، الإيموجي، اللون، آخر موقع، البطارية، آخر ظهور.
- `events/{auto}`: رسالة (`msg`) / نداء (`call`) / استغاثة (`sos`) مع المرسل والمستقبل والوقت.

## حدود Firebase المجانية
حوالي 20 ألف عملية كتابة في اليوم. التطبيق بيكتب الموقع بس لما الشخص يتحرك (حوالي كل 30 ثانية كحد أدنى) ونبض حياة كل 4 دقايق، فعيلة بحجمك أمان بإذن الله.

## الخطوات الجاية
1. مكالمات صوتية (WebRTC).
2. وضع الشبكة المحلية من غير إنترنت.
3. صفحة تتبع على الويب (FastAPI).
