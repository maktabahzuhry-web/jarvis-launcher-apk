import os

# 1. Patch AndroidManifest.xml
p = "android/app/src/main/AndroidManifest.xml"
s = open(p, "r", encoding="utf-8").read()

perms = [
    '<uses-permission android:name="android.permission.INTERNET" />',
    '<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />',
    '<uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />',
    '<uses-permission android:name="android.permission.RECORD_AUDIO" />',
    '<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />',
    '<uses-permission android:name="android.permission.CAMERA" />',
    '<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />',
    '<uses-permission android:name="android.permission.WRITE_SETTINGS" />',
    '<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="28" />',
        '<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />',
    '<uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />',
    '<uses-permission android:name="android.permission.READ_MEDIA_VIDEO" />',
    '<uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />',
    '<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />',
    '<uses-permission android:name="android.permission.PACKAGE_USAGE_STATS" />',
    '<uses-permission android:name="android.permission.ACCESS_HIDDEN_PROFILES" />',
    '<uses-permission android:name="android.permission.SET_WALLPAPER" />',
    '<uses-permission android:name="android.permission.REQUEST_DELETE_PACKAGES" />',
    '<uses-permission android:name="android.permission.EXPAND_STATUS_BAR" />',
]
for perm in perms:
    if perm not in s:
        s = s.replace("<application", perm + "\n    <application", 1)

queries_block = (
    "<queries>\n"
    '        <package android:name="com.google.android.apps.bard" />\n'
    '        <package android:name="com.google.android.googlequicksearchbox" />\n'
    '        <package android:name="com.android.chrome" />\n'
    "        <intent>\n"
    '            <action android:name="android.intent.action.MAIN" />\n'
    '            <category android:name="android.intent.category.LAUNCHER" />\n'
    "        </intent>\n"
    "        <intent>\n"
    '            <action android:name="android.intent.action.VOICE_COMMAND" />\n'
    "        </intent>\n"
    "        <intent>\n"
    '            <action android:name="android.support.customtabs.action.CustomTabsService" />\n'
    "        </intent>\n"
    "    </queries>\n    "
)
if "<queries>" not in s:
    s = s.replace("<application", queries_block + "<application", 1)

home_cats = (
    '<category android:name="android.intent.category.HOME" />\n'
    '                <category android:name="android.intent.category.DEFAULT" />\n'
    '                <category android:name="android.intent.category.LAUNCHER" />'
)
if "android.intent.category.HOME" not in s:
    s = s.replace('<category android:name="android.intent.category.LAUNCHER" />', home_cats, 1)

if "android:stateNotNeeded=" not in s:
    s = s.replace('android:launchMode="singleTask"', 'android:launchMode="singleTask" android:stateNotNeeded="true" android:excludeFromRecents="true" android:taskAffinity=""', 1)
elif "android:excludeFromRecents=" not in s:
    s = s.replace('android:stateNotNeeded="true"', 'android:stateNotNeeded="true" android:excludeFromRecents="true" android:taskAffinity=""', 1)

if 'android:largeHeap=' not in s:
    s = s.replace('<application ', '<application android:largeHeap="true" ', 1)


# Kvaesitso safe launcher manifest optimizations (non-root, zero extra sensitive perms)
if 'android:resumeWhilePausing=' not in s:
    s = s.replace('android:launchMode="singleTask"', 'android:launchMode="singleTask" android:resumeWhilePausing="true"', 1)
if 'android:enableOnBackInvokedCallback=' not in s:
    s = s.replace('android:launchMode="singleTask"', 'android:launchMode="singleTask" android:enableOnBackInvokedCallback="true"', 1)
wv_meta = '<meta-data android:name="android.webkit.WebView.MetricsOptOut" android:value="true" />'
if 'android.webkit.WebView.MetricsOptOut' not in s:
    s = s.replace('</application>', '        ' + wv_meta + '\n    </application>', 1)

open(p, "w", encoding="utf-8").write(s)

# 2. Pastikan dependency androidx.browser tersedia untuk Chrome Custom Tabs (Login Aman)
gradle_app = "android/app/build.gradle"
if os.path.exists(gradle_app):
    g = open(gradle_app, "r", encoding="utf-8").read()
    if "androidx.browser:browser" not in g:
        g = g.replace(
            "dependencies {",
            'dependencies {\n    implementation "androidx.browser:browser:1.8.0"',
            1,
        )
    # Signing keystore permanen opsional dari env GitHub Actions
    if "PK_KEYSTORE_PATH" not in g:
        sign_block = """
def pkKsPath = System.getenv("PK_KEYSTORE_PATH")
def pkHasKs = pkKsPath != null && !pkKsPath.trim().isEmpty() && new File(pkKsPath).exists()
android {
    defaultConfig {
        def vcEnv = System.getenv("PK_VERSION_CODE")
        if (vcEnv != null && vcEnv.isInteger()) {
            versionCode vcEnv.toInteger()
        }
        def vnEnv = System.getenv("PK_VERSION_NAME")
        if (vnEnv != null && !vnEnv.trim().isEmpty()) {
            versionName vnEnv
        }
    }
    signingConfigs {
        if (pkHasKs) {
            pkPermanent {
                storeFile file(pkKsPath)
                storePassword System.getenv("PK_KEYSTORE_PASSWORD") ?: ""
                keyAlias System.getenv("PK_KEY_ALIAS") ?: ""
                keyPassword System.getenv("PK_KEY_PASSWORD") ?: ""
            }
        }
    }
    buildTypes {
        debug {
            if (pkHasKs) {
                signingConfig signingConfigs.pkPermanent
            }
        }
    }
}
"""
        g = g + "\n" + sign_block
    open(gradle_app, "w", encoding="utf-8").write(g)

print("AndroidManifest.xml & app/build.gradle berhasil dipatch!")
