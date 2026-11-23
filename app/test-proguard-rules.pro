# The preview build's test APK (shape C's shrunk-build phone run, 22 Nov): androidx.test refers to annotation-only
# libraries that are not on its classpath.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
