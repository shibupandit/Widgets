"""Writes the manifest, widget info files and provider classes from the list in Widgets.kt. Run after adding a widget."""
import re, pathlib
M=pathlib.Path(__file__).parent.parent/'app/src/main'; src=(M/'java/app/dotwidgets/Widgets.kt').read_text()
ws=re.findall(r'^    ([A-Z]+)\("([^"]+)", (\d), (\d), "(\w+)"',src,re.M)
mw={1:50,2:110,4:240}; mh={1:50,2:110}
for n,t,c,r,g in ws:
    c,r=int(c),int(r)
    (M/f'res/xml/widget_{n.lower()}.xml').write_text(f'''<?xml version="1.0" encoding="utf-8"?>
<appwidget-provider xmlns:android="http://schemas.android.com/apk/res/android"
    android:initialLayout="@layout/{'widget_analog' if n=='ANALOG' else 'widget'}"
    android:minWidth="{mw[c]}dp" android:minHeight="{mh[r]}dp" android:minResizeWidth="{mw[c]}dp" android:minResizeHeight="{mh[r]}dp"
    android:targetCellWidth="{c}" android:targetCellHeight="{r}" android:resizeMode="horizontal|vertical"
    android:previewImage="@drawable/preview_{n.lower()}" android:updatePeriodMillis="1800000" android:widgetCategory="home_screen" />
''')
(M/'java/app/dotwidgets/Providers.kt').write_text('// Written by tools/gen.py. The names must not change: placed widgets are tied to them.\npackage app.dotwidgets\n\n'+'\n'.join(f'class {n} : Provider(W.{n})' for n,*_ in ws)+'\n')
rec='\n'.join(f'''        <receiver android:name=".{n}" android:label="{t}" android:exported="false">
            <intent-filter><action android:name="android.appwidget.action.APPWIDGET_UPDATE" /></intent-filter>
            <meta-data android:name="android.appwidget.provider" android:resource="@xml/widget_{n.lower()}" />
        </receiver>''' for n,t,*_ in ws)
(M/'AndroidManifest.xml').write_text(f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Written by tools/gen.py -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.READ_CALENDAR" />
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
    <uses-permission android:name="android.permission.USE_EXACT_ALARM" />
    <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" android:maxSdkVersion="32" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.ACCESS_NOTIFICATION_POLICY" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
    <uses-feature android:name="android.hardware.camera.flash" android:required="false" />
    <queries>
        <package android:name="com.anthropic.claude" />
        <intent><action android:name="android.intent.action.MAIN" /></intent>
    </queries>
    <application android:label="Dot Widgets" android:icon="@mipmap/ic_launcher" android:theme="@style/App" android:allowBackup="false" android:dataExtractionRules="@xml/no_backup" android:usesCleartextTraffic="false" android:supportsRtl="false">
        <activity android:name=".MainActivity" android:exported="true" android:launchMode="singleTop" android:windowSoftInputMode="adjustResize">
            <intent-filter><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent-filter>
        </activity>
        <activity android:name=".OpenActivity" android:exported="false" android:theme="@style/Invisible" android:excludeFromRecents="true" android:taskAffinity="" />
        <service android:name=".RefreshJob" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="false" />
        <service android:name=".TorchService" android:exported="false" android:foregroundServiceType="specialUse">
            <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="Keeps the torch lit after it is switched on from a home screen widget" />
        </service>
        <service android:name=".MusicService" android:label="Dot Widgets music" android:exported="true" android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
            <intent-filter><action android:name="android.service.notification.NotificationListenerService" /></intent-filter>
            <meta-data android:name="android.service.notification.default_filter_types" android:value="ongoing" />
        </service>
        <receiver android:name=".TapReceiver" android:exported="false" />
        <receiver android:name=".BootReceiver" android:exported="false">
            <intent-filter><action android:name="android.intent.action.BOOT_COMPLETED" /><action android:name="android.intent.action.MY_PACKAGE_REPLACED" /><action android:name="android.intent.action.TIME_SET" /><action android:name="android.intent.action.TIMEZONE_CHANGED" /></intent-filter>
        </receiver>
{rec}
    </application>
</manifest>
''')
print(len(ws),'widgets')
