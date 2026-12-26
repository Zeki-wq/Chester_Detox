# Keep RustCoreBridge JNI native methods intact under R8
-keep class com.chester.detox.engine.RustCoreBridge {
    native <methods>;
}
