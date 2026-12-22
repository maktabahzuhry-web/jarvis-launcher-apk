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
]
for perm in perms:
    if perm not in s:
        s = s.replace("<application", perm + "\n    <application", 1)

queries_block = (
    "<queries>\n"
    '        <package android:name="com.google.android.apps.bard" />\n'
    '        <package android:name="com.google.android.googlequicksearchbox" />\n'
    "        <intent>\n"
    '            <action android:name="android.intent.action.MAIN" />\n'
    '            <category android:name="android.intent.category.LAUNCHER" />\n'
    "        </intent>\n"
    "        <intent>\n"
    '            <action android:name="android.intent.action.VOICE_COMMAND" />\n'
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
    s = s.replace('android:launchMode="singleTask"', 'android:launchMode="singleTask" android:stateNotNeeded="true"', 1)

open(p, "w", encoding="utf-8").write(s)
print("AndroidManifest.xml patched with full Launcher & System permissions.")
