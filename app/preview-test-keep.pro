# Only with -PriffTestBuildType=preview (shape C's shrunk-build phone run, 22 Nov). The test APK leaves out every
# library the app already has, so what the runner and BlendLongRunDeviceTest call must survive the app's R8. The
# player, the deck and the rest of the app stay shrunk and optimised as in a release.
-keep class androidx.tracing.** { *; }
-keep class androidx.concurrent.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class com.google.common.util.concurrent.** { *; }
-keep class androidx.media3.common.** { *; }
-keep class androidx.media3.session.** { *; }
-keep class com.musicglass.personal.SongCrossfadeState { *; }
-keep class com.musicglass.personal.SongCrossfade { *; }
-keep class com.musicglass.personal.SongPresentation { *; }
-keep class com.musicglass.personal.BlendMode { *; }
-keep class com.musicglass.personal.SavedQueueItem { *; }
-keep class com.musicglass.personal.MusicPlaybackService
