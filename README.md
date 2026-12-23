# Maya AI for Android

A native Kotlin Android assistant with a dark, animated voice interface, Hindi/English speech recognition, Android Text-to-Speech, app-launch voice commands, and an HTTPS AI backend.

## What is included

- A native Android app (`app/`) with a tap-to-listen microphone animation, bilingual chat, and Hindi/English language selection.
- Voice commands for opening WhatsApp, YouTube, Instagram, Facebook, Chrome, and Camera. The same apps can be opened using the on-screen shortcuts.
- Speech recognition uses the Android device's installed recognition service. Hindi and English are selected explicitly in the app; after tapping the mic, say `Maya` to get Maya's attention or prefix an app command with her name.
- A small Node.js backend (`backend/`) that keeps the AI provider key on the server, validates input, limits request sizes, and rate-limits requests.
- Recent chat turns are sent to the backend for conversational context; the app keeps this history in memory only.

Maya listens only after the microphone is tapped. Android does not permit a normal app to continuously listen for a custom wake word in the background without a foreground service and persistent notification; this project intentionally avoids covert/background recording.

## APK डाउनलोड करें और Android फोन पर इंस्टॉल करें

1. अपने फोन के ब्राउज़र में इस GitHub repository को खोलें और अपने GitHub खाते से साइन इन करें।
2. **Actions** टैब खोलें और सबसे नए **Build Maya Android APK** run को चुनें। `main` branch पर बदलाव push होने पर build अपने-आप शुरू होता है; चाहें तो **Run workflow** दबाकर भी शुरू करें।
3. Build पूरा होने तक रुकें। केवल हरे **Success** run में नीचे दिए गए **Artifacts** भाग से `maya-ai-debug-apk` डाउनलोड करें। डाउनलोड की गई ZIP फ़ाइल को Files ऐप में खोलकर Extract करें।
4. निकाले गए `app-debug.apk` पर टैप करें। Android पूछे तो उस ऐप/ब्राउज़र के लिए **Install unknown apps** की अनुमति दें, फिर **Install** दबाएँ।
5. Maya खोलें और आवाज़ इस्तेमाल करने के लिए माइक्रोफ़ोन अनुमति दें।

Artifact 14 दिनों बाद expire हो जाता है। अगर build लाल **Failure** दिखाए, तो उस run को खोलकर **Build debug APK** के logs देखें; सफल build के बिना APK उपलब्ध नहीं होगा।

**AI chat:** APK में API key नहीं रखी जाती। यदि GitHub repository की **Settings > Secrets and variables > Actions > Variables** में `MAYA_BACKEND_URL` को अपने HTTPS backend URL पर सेट किया गया है, तो build उस URL को app में जोड़ेगा। वरना app बनेगा, लेकिन AI chat शुरू करने के लिए backend URL configure करके नया build चलाना होगा। `OPENAI_API_KEY` सिर्फ backend host के secret/environment में रखें, GitHub Actions variable या Android app में नहीं।

## कंप्यूटर से APK बनाना (वैकल्पिक)

1. Install Android Studio, Android SDK API 35, and JDK 17. Open this repository's root folder in Android Studio and allow Gradle sync to finish; the included Gradle Wrapper downloads the correct Gradle version.
2. Deploy the backend over HTTPS, then add its base URL to the ignored `local.properties` file in the repository root:

   ```properties
   mayaBackendUrl=https://your-backend.example.com
   ```

   Do not put an AI provider key in the Android project or `local.properties`; set `OPENAI_API_KEY` only in the backend deployment environment.
3. In Android Studio, select **Build > Build Bundle(s) / APK(s) > Build APK(s)**. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Alternatively, with Android SDK API 35 and JDK 17 configured, run:

```bash
./gradlew :app:assembleDebug
```

Install the debug APK on a device with:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The app requests microphone permission only when the microphone is first tapped. Speech recognition also requires a recognition service on the device. Text-to-Speech uses the installed Android voice data; select/install a female Hindi voice in the system's Text-to-Speech settings for a female Hindi voice.

## Run the backend

Use Node.js 20 or newer. Set `OPENAI_API_KEY` in the server environment (see `backend/.env.example` for the variable names), then start it:

```bash
cd backend
OPENAI_API_KEY=your-server-side-key node server.mjs
```

The sample server binds to loopback (`127.0.0.1`) and serves `/v1/chat` over plain HTTP for a local reverse proxy. Put it behind a TLS-terminating reverse proxy or HTTPS platform before connecting the Android app. Add your production authentication, monitoring, and distributed rate limiting at the deployment gateway; the included in-memory limit is a starter safeguard, not a substitute for production controls. The app rejects an unset/example backend URL and never contains the upstream AI key.
