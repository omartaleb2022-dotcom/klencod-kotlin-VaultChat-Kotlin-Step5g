# VAULT CHAT — مشروع Android (Kotlin)

مشروع Android Studio لتطبيق VAULT CHAT v1.4.0. يحتفظ بواجهة WebView الحالية وألعابها داخل `app/src/main/assets/` حتى تبقى الميزات الحالية متوافقة، مع استمرار توسيع واجهة Kotlin/Compose والخدمات الأصلية.
أُضيف إلى `index.html` جسر صغير لتسليم رمز FCM وتشغيل/إيقاف خدمة المكالمة في Kotlin؛ لم يُستبدل بعد محرك WebRTC نفسه.

## البناء
1. افتح المجلد في Android Studio (Ladybug أو أحدث) ودعه يزامن Gradle (يحتاج إنترنت لأول مرة).
2. تشغيل تجريبي: Run ▶. أو من الطرفية: `./gradlew assembleDebug`
3. نسخة الإصدار الموقّعة (مهم لتحديثات APK، انظر أدناه):
   ```
   export VAULT_KEYSTORE=/path/key.jks VAULT_KEYSTORE_PASSWORD=... VAULT_KEY_ALIAS=... VAULT_KEY_PASSWORD=...
   ./gradlew assembleRelease
   ```

## ما الذي يعمله الجزء الأصلي (Kotlin)
| الميزة | الملف |
|---|---|
| تقديم التطبيق والألعاب من assets على `https://appassets.androidplatform.net/assets/` (يعمل بلا إنترنت، يدعم Range للصوت) | `web/AssetServer.kt` |
| الجسر `window.VaultNative` الذي يتوقعه التطبيق: `apkStart / apkChunk / apkInstall` لتحديث التطبيق من لوحة التحكم، مع التحقق أن الـ APK لنفس الحزمة وبنفس التوقيع | `bridge/VaultNative.kt`, `bridge/ApkInstaller.kt` |
| إشعارات النظام (`new Notification`) + نقر الإشعار يفتح المحادثة | `bridge/AppNotifications.kt`, `res/raw/vault_native.js` |
| قفل البصمة (WebAuthn غير متاح بالـ WebView ← BiometricPrompt الأصلي) | `bridge/Biometrics.kt` |
| كاميرا + مايك (المكالمات/التسجيل/الحالات)، الموقع (الأشخاص القريبون) | `web/VaultChromeClient.kt` |
| اختيار الملفات والتقاط الصور بالكاميرا | `MainActivity.kt` |
| تنزيل الملفات (blob / data / http) إلى مجلد التنزيلات | `bridge/Downloads.kt` |
| ملء الشاشة للفيديو والألعاب، زر الرجوع (يعمل مع «اضغط مرتين للخروج»)، لوحات alert/confirm | `MainActivity.kt`, `VaultChromeClient.kt` |
| مشاركة النظام (`navigator.share`)، لون شريط الحالة حسب الثيم | `res/raw/vault_native.js` |
| رمز FCM واستقبال إشعارات الرسائل والمكالمات في Kotlin (مع فتح المحادثة عند الضغط) | `notifications/PushNotifications.kt` |
| خدمة أمامية وقفل CPU أثناء المكالمة النشطة فقط | `service/CallForegroundService.kt` |
| روابط `vaultchat:XXXXXXXX` و `vaultg:XXXXXXXX` | `AndroidManifest.xml`, `MainActivity.kt` |

إشعارات الخلفية من الخادم تحتاج نشر Cloud Functions؛ راجع `PUSH_SETUP_AR.md`.

## تنبيهات مهمة قبل النشر
- **مفاتيح Firebase المقيّدة بالنطاق**: التطبيق الآن يعمل من أصل `https://appassets.androidplatform.net`. إن كانت مفاتيح API (Google Cloud ← Credentials) مقيّدة بـ HTTP referrers فأضف `https://appassets.androidplatform.net/*`، وأضف النطاق نفسه إلى Authentication ← Authorized domains إن لزم. (يمكن تغيير النطاق من `ASSET_HOST`.)
- **تحديثات APK**: يجب توقيع كل نسخة بنفس المفتاح، وإلا يرفضها النظام (وكذلك يرفضها الجسر).
- **مشاركة الشاشة (`getDisplayMedia`)** غير مدعومة في أي WebView؛ التطبيق يعرض لها رسالة «غير مدعوم» كما يفعل أصلاً.
- تم فحص ملفات JavaScript وJSON وXML. تعذر بناء APK في بيئة العمل الحالية لأن Gradle يحتاج تنزيل توزيعة البناء من الإنترنت ولم يتوفر اتصال DNS. افتح المشروع في Android Studio لإجراء البناء النهائي.

## الخادم
مجلد `backend/functions` يحتوي وظائف الخادم القديمة دون تغيير. مجلد `functions` يحتوي مرسلي إشعارات FCM المضافين، ويُنشران بالأمر الموجود في `PUSH_SETUP_AR.md`.
