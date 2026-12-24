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
-dontwarn org.apache.**

-keepclassmembers class * implements android.os.Parcelable {
    static ** CREATOR;
}

# RenderScript
-keepclasseswithmembernames class * {
native <methods>;
}
-keep class androidx.renderscript.** { *; }

# Reprint
-keep class com.github.ajalt.reprint.module.** { *; }
