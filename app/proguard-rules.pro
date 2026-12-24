# Keep Android entry points and Hilt/Room generated components.
-keep class app.friendly.FriendlyApplication { *; }
-keep class app.friendly.MainActivity { *; }
-keepclassmembers class * extends android.app.Service { *; }
-keepclassmembers class * extends android.content.BroadcastReceiver { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn com.wireguard.**
