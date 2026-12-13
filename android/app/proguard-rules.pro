# App-specific R8 rules. The defaults already cover what this app needs — notably
# @android.webkit.JavascriptInterface members (the PaperBalloonHost bridge) are kept
# by proguard-android-optimize.txt.

# zxing-cpp's JNI resolves the Kotlin side by name — FindClass("zxingcpp/BarcodeReader$Result"),
# GetFieldID(.., "lastReadTime"), and every Options field — so R8 must not rename or remove any
# of it. The published AAR carried this as consumer-rules.pro; we compile the wrapper from
# source (see build.gradle.kts), which does not bring consumer rules with it. Without this the
# scanner still builds and runs in debug, and silently finds nothing in a minified release.
-keep class zxingcpp.** { *; }

# Size: lets R8 remove, in the app and every bundled library, the null-contract checks Kotlin
# compiles in at parameter boundaries and on platform-call results, and Log.v/d/i/isLoggable
# calls whose result is unused (library diagnostics, mostly CameraX). The trade: a null
# crossing from Java or the platform fails at first use instead of at the boundary, or not at
# all if nothing dereferences it, and release logcat loses those lines. Log.w/e and explicit
# `!!` / checkNotNull are not listed, so they stay.
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
}
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static boolean isLoggable(java.lang.String, int);
}
