# NovelTTS ProGuard rules

# Keep Room entities
-keep class com.noveltts.data.** { *; }

# Keep OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep Jsoup
-keep class org.jsoup.** { *; }
