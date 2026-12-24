# Keep only reflective contracts (models serialized by Gson/Serializable, GlideModule, Parcelable, Room/commons views)
-keep class org.fossify.gallery.models.AlbumCover { *; }
-keep class org.fossify.gallery.models.Medium { *; }
-keep class org.fossify.gallery.svg.SvgModule { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep class * extends android.app.Activity
-keep class * extends androidx.fragment.app.Fragment
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.app.Service
-dontwarn android.graphics.Canvas
-dontwarn org.fossify.**

-keepclassmembers class * implements android.os.Parcelable {
    static ** CREATOR;
}

# JNI
-keepclasseswithmembernames class * {
native <methods>;
}

# Annotations of the pattern lock, the old support library is not included
-dontwarn android.support.annotation.**

# Reprint
-keep class com.github.ajalt.reprint.module.** { *; }
