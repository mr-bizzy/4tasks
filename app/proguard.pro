# Obfuscation is on, and there is no blanket keep of org.tasks (Play's code-optimisation threshold, 0.1.20).
# What the manifest and the layouts name, Room, Hilt, WorkManager and kotlinx.serialization is kept by the
# rules aapt2 and those libraries ship; only what those rules cannot see is listed here.

# Android writes a Parcelable's class name into intents that outlive the process, and an update of the app:
# the widget's filter button, the notifications. A name that changed would not unparcel.
-keepnames class org.tasks.** implements android.os.Parcelable

# The class name of an error is part of what the app says: "<name>: detail" in the content provider's answer,
# the sign-in messages and the release log.
-keepnames class * extends java.lang.Throwable

# Named as text in the AppCompat theme (viewInflaterClass) and created by that name; without its name every
# screen throws and catches a ClassNotFoundException before falling back to the same class.
-keep class androidx.appcompat.app.AppCompatViewInflater { <init>(); }

# guava
-dontwarn sun.misc.Unsafe
-dontwarn java.lang.ClassValue
-dontwarn javax.annotation.**
-dontwarn javax.inject.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn com.google.errorprone.annotations.**

# https://github.com/square/okhttp/blob/0b74bba08805c28f6aede626cf06f213ef6480f2/README.md
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
# A resource is loaded with a relative path so the package of this class must be preserved.
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# https://gitlab.com/bitfireAT/davdroid/blob/9fc3921b3293e19bd7be7bfc3f24d799ed2446bc/app/proguard-rules.txt
-dontwarn aQute.**
-dontwarn groovy.**                       # Groovy-based ContentBuilder not used
-dontwarn javax.cache.**                  # no JCache support in Android
-dontwarn net.fortuna.ical4j.model.**
-dontwarn org.codehaus.groovy.**
-dontwarn org.apache.log4j.**             # ignore warnings from log4j dependency
-dontwarn com.github.erosb.jsonsKema.**   # ical4android
-dontwarn org.jparsec.**                  # ical4android
-keep class net.fortuna.ical4j.** { *; }  # keep all model classes (properties/factories, created at runtime)
-keep class at.bitfire.** { *; }       # all DAVdroid code is required

# https://github.com/google/google-api-java-client-samples/blob/34c3b43cb15f4ee1b636a0e01521cc81a2451dcd/tasks-android-sample/proguard-google-api-client.txt
-keepattributes Signature,RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class * {
  @com.google.api.client.util.Key <fields>;
}
-dontwarn com.google.api.client.extensions.android.**
-dontwarn com.google.api.client.googleapis.extensions.android.**
-dontwarn com.google.android.gms.**
-dontnote java.nio.file.Files, java.nio.file.Path
-dontnote **.ILicensingService
-dontnote sun.misc.Unsafe
-dontwarn sun.misc.Unsafe

# errors from upgrading to AGP 8
-dontwarn java.beans.Transient
-dontwarn org.joda.convert.FromString
-dontwarn org.joda.convert.ToString
-dontwarn org.json.JSONString

# material icons: found by name, "<Icon>Kt", and its first method is called (IconByLabel.kt)
-keep class androidx.compose.material.icons.outlined.*Kt {
  public static androidx.compose.ui.graphics.vector.ImageVector get*(androidx.compose.material.icons.Icons$Outlined);
}

# microsoft authentication

-dontwarn com.microsoft.device.display.DisplayMask
-dontwarn com.google.android.libraries.identity.**
-dontwarn edu.umd.cs.findbugs.annotations.**
-dontwarn com.google.crypto.tink.subtle.**
-dontwarn net.jcip.annotations.**

-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
