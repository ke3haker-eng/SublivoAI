# Sublivo AI — سوبليفو AI

> **افهم كل فيديو.** تطبيق أندرويد متكامل للترجمة الفورية وعرض الترجمات العائمة فوق يوتيوب والتطبيقات المتوافقة، بأولوية للغة العربية (RTL) والعمل بدون إنترنت.

## المكونات الرئيسية
- **الواجهة:** Kotlin + Jetpack Compose + Material 3 + RTL كامل للعربية مع إمكانية التبديل إلى الإنجليزية.
- **معالجة الصوت (Native C++ / NDK):** `libsublivo_audio` (فلتر High-Pass، بوابة ضوضاء Noise Gate، كشف طاقة/ZCR للكلام) مع جسر JNI واحتياطي Kotlin.
- **التقاط الصوت:**
  - `AudioPlaybackCapture` + `MediaProjection` لالتقاط صوت التطبيقات المتوافقة (يوتيوب وغيرها مما تسمح به سياسات Android).
  - وضع **الميكروفون الاحتياطي** مع `NoiseSuppressor` و`AcousticEchoCanceler` عندما لا يسمح التطبيق بالتقاط الصوت.
  - استخراج المسار الصوتي من الفيديو المحلي عبر `MediaExtractor` + `MediaCodec` وتشغيله عبر **Media3 ExoPlayer**.
- **الذكاء الاصطناعي والترجمة:**
  - واجهات معيارية لمحركات التعرّف على الكلام: **Sherpa-ONNX** (الأساسي)، **Whisper.cpp**، و**Vosk**.
  - **ترجمة محلية حقيقية بدون إنترنت:** Google ML Kit Translation + كشف اللغة التلقائي.
  - **ترجمة أونلاين آمنة:** عبر HTTPS Proxy يُضبط من الإعدادات (بدون تضمين أي مفاتيح API داخل APK).
- **النافذة العائمة (`TYPE_APPLICATION_OVERLAY`):** سحب وإفلات، قفل الموضع، إخفاء/إظهار، تصغير، وضع اللمس العابر (Touch-through)، وتخصيص كامل للخط والشفافية والألوان والموضع.
- **مدير حزم اللغات:** تنزيل نماذج ML Kit مباشرة + WorkManager يدعم HTTP Range والاستئناف والتحقق من المساحة وسلامة الملف قبل التثبيت.
- **التصدير:** SRT / VTT / TXT / JSON بترميز UTF-8 ودعم العربية.

## آلية التحديث التلقائي عبر بوت GitHub Actions (رفع ZIP)
1. أنشئ مستودعاً على GitHub وارفع ملفات هذا المشروع إليه أول مرة.
2. **(مهم جداً للتحديث فوق التطبيق بدون حذفه):** شغّل السكربت التالي مرة واحدة على جهازك:
   ```bash
   chmod +x scripts/generate-keystore.sh
   ./scripts/generate-keystore.sh
   ```
   ثم انسخ النص الـ Base64 الناتج وأضفه في GitHub داخل:
   **Settings → Secrets and variables → Actions → New repository secret**
   باسم: `DEBUG_KEYSTORE_BASE64`.
   > بهذه الخطوة سيُوقَّع كل إصدار قادم بنفس المفتاح وبـ `versionCode` متزايد تلقائياً، مما يجعل أندرويد يثبّت التحديث **فوق التطبيق مباشرة (Update)** دون الحاجة لحذفه.
3. بعد ذلك، في أي وقت ترفع ملف `.zip` جديد إلى المجلد `incoming/` داخل المستودع، سيقوم بوت **`.github/workflows/zip-auto-deploy.yml`** تلقائياً بـ:
   - فك ضغط المشروع مع الحفاظ على `.github/` و`incoming/`.
   - زيادة `VERSION_CODE` ورقم الإصدار تلقائياً في `version.properties`.
   - عمل commit باسم `github-actions[bot]`.
   - تشغيل الاختبارات `testDebugUnitTest` وبناء `assembleDebug`.
   - نشر ملف الـ **APK** في **Actions → Artifacts** وفي **Releases**.

## البناء المحلي عبر Android Studio / Gradle
```bash
chmod +x gradlew
./gradlew testDebugUnitTest --no-daemon
./gradlew assembleDebug --no-daemon
```

## ملاحظات تقنية وأمان
- لا يتم تضمين أي مفاتيح API أو Keystore داخل المستودع.
- لا يستخدم التطبيق أي Accessibility Services للتحايل على قيود Android أو تجاوز DRM.
- عند عدم تنزيل نموذج التعرّف على الكلام (Sherpa-ONNX) أو عدم دمج مكتبته الأصلية `.so`، يبلّغ التطبيق المستخدم بوضوح ولا يعرض نصوصاً وهمية.
