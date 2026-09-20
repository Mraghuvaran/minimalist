# Manifest components (Activity/Service/Receiver/Provider) are auto-kept by AGP.
# Serialization is manual org.json — no reflection keeps needed for app models.
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclasseswithmembernames class * {
    native <methods>;
}
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
