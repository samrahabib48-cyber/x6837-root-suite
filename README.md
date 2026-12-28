# X6837 Root Suite

مجموعة تطبيقات أندرويد باللغة العربية (**RTL**) لأجهزة أندرويد (تشمل تطبيق مدير الروت، الوكيل الذكي، وتربو داونلود).

## التحميل المباشر

| التطبيق | الوصف | الحجم | رابط التحميل المباشر |
| --- | --- | --- | --- |
| **تربو داونلود** (`com.x6837.turbodm`) | مدير تحميل فائق السرعة (1–16 مساراً متوازياً) + استئناف + دعم بث `HLS (.m3u8)` + متصفح مدمج كاشف وسائط | `1.07 MB` | [تحميل X6837-TurboDM-v1.0.apk](https://github.com/samrahabib48-cyber/x6837-root-suite/raw/main/releases/X6837-TurboDM-v1.0.apk) |
| **الوكيل الذكي** (`com.x6837.aiagent`) | وكيل ذكاء اصطناعي متعدد الخطوات (Tool Calling) مع صلاحيات روت وملفات وبحث ويب وHTTP/API | `1.02 MB` | [تحميل X6837-AI-Agent-v1.0.apk](https://github.com/samrahabib48-cyber/x6837-root-suite/raw/main/releases/X6837-AI-Agent-v1.0.apk) |
| **مدير الروت** (`com.x6837.rootpro`) | لوحة تحكم حية + مدير نواة وبطارية + `resetprop` + عارض `service.log` + إدارة وحدات Magisk ومجمّد تطبيقات | `1.05 MB` | [تحميل X6837-Root-Pro-v1.0.apk](https://github.com/samrahabib48-cyber/x6837-root-suite/raw/main/releases/X6837-Root-Pro-v1.0.apk) |

*(يمكنك أيضاً فتح مجلد [`releases/`](https://github.com/samrahabib48-cyber/x6837-root-suite/tree/main/releases) والضغط على اسم الملف ثم **Download raw file**).*

### بصمات التحقق (`SHA-256`)

- `X6837-TurboDM-v1.0.apk`: `d00291312d365a4a042cbe908d036b880070773b2ff6417ccbece7b6814673d8`
- `X6837-AI-Agent-v1.0.apk`: `040ee94ca8489f0bdb6c90b96314d81bcd7e59c6b6a0a743ad48631c80f744cf`
- `X6837-Root-Pro-v1.0.apk`: `55635e610c5b718a862e17c68c4ca76ec5cee95459871029e19dc46546778ddf`

## ملاحظات التثبيت

1. يتطلب نظام **Android 8.0+** (`minSdk 26`).
2. لأن التطبيقات موقّعة بمفتاح شخصي، قد يظهر تحذير **Play Protect** — اضغط **مزيد من التفاصيل ← التثبيت على أي حال**.
3. تطبيقا **مدير الروت** و**الوكيل الذكي** يحتاجان صلاحية **Root** (بينما **تربو داونلود** يعمل بدون روت!).

## المشاريع المصدرية

- `TurboDM/`
- `X6837AIAgent/`
- `X6837RootPro/`

> لا يحتوي المستودع على مفاتيح التوقيع الخاصة (`release.keystore`). عند البناء محلياً يمكنك توفير `KEYSTORE_FILE` و `KEYSTORE_PASSWORD` و `KEY_ALIAS` و `KEY_PASSWORD`.
