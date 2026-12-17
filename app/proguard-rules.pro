# JNI entry points. NativeEngine is called from C++ using these exact names.
-keep class com.beatbox.app.audio.NativeEngine { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
