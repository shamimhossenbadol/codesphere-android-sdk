# Codesphere SDK: keep the generated serializers of the wire models (kotlinx.serialization).
-keepclassmembers @kotlinx.serialization.Serializable class com.codesphere.sdk.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.codesphere.sdk.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
