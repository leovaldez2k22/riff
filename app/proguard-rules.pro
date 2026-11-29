# Riff R8 rules (plan W4). Libraries ship their own consumer rules (kotlinx.serialization, Media3,
# OkHttp, Ktor, Coil). Add a rule here only for something that broke, and say why.

# Q18-089: failure names reach the diagnostic log (download_preferred_client_failed type=...). A renamed exception
# (ja5) could not be told apart there, so exception classes keep their names; members are still shrunk and renamed.
-keepnames class * extends java.lang.Throwable

# CipherBridgeInstaller replaces this field by name to run challenges in the :solver process (W1.2).
# Without it the bridge cannot be installed and online playback is refused (scripts/quality/check_solver_seam.py).
-keepclassmembers class com.metrolist.innertubex.extraction.InnerTubeExtractor {
    com.metrolist.innertubex.extraction.ExtractionCipherService cipherService;
}


# Feature 19: Play services finds the Cast options by the class name in the manifest's OPTIONS_PROVIDER_CLASS_NAME,
# which R8 does not read. Without this the release build had no RiffCastOptions, and Cast could not start.
-keep class com.musicglass.personal.RiffCastOptions { <init>(); }

# Strip verbose/debug logging calls in release builds while preserving Log.i/w/e diagnostics.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

