# FPTN VPN Android ProGuard / R8 Rules
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*,InnerClasses,EnclosingMethod

# Preserve all JNI native method signatures globally
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Preserve official FPTN native JNI bridge classes & callbacks called from libfptn_native_lib.so
-keep class org.fptn.vpn.services.websocket.** { *; }
-keep class org.fptn.vpn.services.snichecker.** { *; }

# Preserve Room database, DAOs, and entities
-keep class com.example.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Preserve Brotli decoder classes
-keep class org.brotli.dec.** { *; }

# Preserve libsu Shell classes
-keep class com.topjohnwu.superuser.** { *; }

# Preserve ZXing QR generator
-keep class com.google.zxing.** { *; }

# Preserve OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# Preserve JNA native bindings for Stealth Root TUN (/dev/tun + TUNSETIFF ioctl)
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }
-keep class com.example.vpn.root.RootStealthTunOpener$LibC { *; }
-keep class com.example.vpn.root.RootTunFdHelper { *; }
-keep class com.example.vpn.root.RootTunFdHelper$LibC { *; }
-dontwarn com.sun.jna.**
