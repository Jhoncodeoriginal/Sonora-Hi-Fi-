# ProGuard / R8 packaging rules for Sonora Hi-Fi

# Keep Media3 PlaybackService and custom AudioProcessor classes
-keep class com.example.player.PlaybackService { *; }
-keep class com.example.player.StereoBalanceAudioProcessor { *; }
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.session.** { *; }

# Keep Room database and entities
-keep class * extends androidx.room.RoomDatabase
-keep class com.example.data.db.** { *; }

# Preserve source file and line numbers for diagnostics
-keepattributes SourceFile,LineNumberTable
