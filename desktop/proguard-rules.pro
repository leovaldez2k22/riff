# Riff Desktop 0.50.0 — ProGuard 7.8.0 release shrinking rules (T10.6 / SIZE-02)
# Obfuscation is disabled (obfuscate = false) so crash stack traces stay readable.

-dontobfuscate
-dontwarn **
-ignorewarnings

# Keep entry points (Main app, Audio Worker, and optional acceptance launcher)
-keep class com.musicglass.desktop.MainKt { public static void main(java.lang.String[]); }
-keep class com.musicglass.desktop.AudioWorkerMain { public static void main(java.lang.String[]); }
-keep class com.musicglass.desktop.RiffAcceptance { public static void main(java.lang.String[]); }
# Java loads this one by the name in META-INF/services (IPv6 for YouTube, 27 December 2026).
-keep class com.musicglass.desktop.os.YouTubeAddressProvider { public *; }

# Keep JNI native declarations & callbacks (riff_audio.dll, riff_windows.dll, riff_webview.dll)
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.musicglass.desktop.NativeAudio { *; }
-keep class com.musicglass.desktop.NativeAudio$* { *; }

# Keep JNA interfaces, structures, callbacks and native loader hooks
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.Library { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keep class * implements com.sun.jna.Callback { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    public <fields>;
}

# Keep ONNX Runtime JNI bindings (Sing + Automix Beat-This)
-keep class ai.onnxruntime.** { *; }

# Keep SQLite JDBC driver & JNI bindings
-keep class org.sqlite.** { *; }

# Keep SQLDelight drivers, schemas, and query classes
-keep class app.cash.sqldelight.** { *; }
-keep class com.musicglass.data.** { *; }
-keep class com.musicglass.desktop.db.** { *; }

# Keep kotlinx.serialization & Kotlin reflection metadata used by JSON/IPC/settings
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations
-keepclassmembers class **$$serializer { *; }
-keepclassmembers class * {
    *** Companion;
}
-keepclassmembers class **$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class * { *; }
-keep class kotlinx.serialization.** { *; }
-keep class com.musicglass.sync.** { *; }

# Keep Ktor CIO / WebSockets / HTTP / service-loaded engines & coroutines
-keep class io.ktor.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class org.slf4j.** { *; }

# Keep standard Enum reflection methods required by Enum.valueOf / EnumMap / EnumSet / ZXing
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep ZXing QR code encoder/decoder (Wi-Fi sync pairing & Blend QR codes)
-keep class com.google.zxing.** { *; }

# Keep ICU4J Transliterator & dynamic class-loaded transliteration rules
-keep class com.ibm.icu.text.** { *; }
-keep class com.ibm.icu.impl.** { *; }
-keep class com.ibm.icu.lang.** { *; }
-keep class com.ibm.icu.util.** { *; }

# Keep Kyant Backdrop liquid glass & Skiko/Compose Desktop native hooks
-keep class io.github.kyant.** { *; }
-keep class org.jetbrains.skia.** { *; }
-keep class org.jetbrains.skiko.** { *; }
-keep class androidx.compose.** { *; }

# Keep classes verified by scripts/desktop/audit-package.py & protocol checks
-keep class com.musicglass.desktop.AudioProtocol { *; }
-keep class com.musicglass.desktop.MixerSpanRing { *; }
-keep class com.musicglass.desktop.NativeAudioState { *; }
-keep class com.musicglass.desktop.TransitionTileKt { *; }
-keep class com.musicglass.desktop.AudioPresentation { *; }
-keep class com.musicglass.desktop.AudibleEntry { *; }
-keep class com.musicglass.desktop.PresentedPlaybackKt { *; }
-keep class com.musicglass.desktop.FloatSilenceMeter { *; }
-keep class com.musicglass.desktop.SilenceTailAnalysis { *; }
-keep class com.musicglass.desktop.CachedTailByteSource { *; }
-keep class com.musicglass.desktop.DesktopStreamingPolicy { *; }
-keep class com.musicglass.desktop.DesktopOriginalAudioTransport { *; }
-keep class com.musicglass.desktop.AudioEndpoint { *; }
-keep class com.musicglass.desktop.OutputDeviceState { *; }
-keep class com.musicglass.desktop.LyricsSourceLadder { *; }
-keep class com.musicglass.desktop.LyricsHttpEngine { *; }
-keep class com.musicglass.desktop.LyricsFollowState { *; }
-keep class com.musicglass.desktop.LyricsPanelKt { *; }
-keep class com.musicglass.desktop.LyricsTimingKt { *; }
-keep class com.musicglass.desktop.LyricsShareKt { *; }
-keep class com.musicglass.desktop.LyricImageTransferable { *; }

# Keep bundled resources, licenses, fonts, models, and metadata
-keepdirectories
