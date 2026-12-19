# Kotlin serialization generates its own consumer rules.

# pdfbox-android reads M-Pesa statement PDFs. JPEG 2000 decoding is optional and unused.
-dontwarn com.gemalto.jp2.**
# Font, encoding and filter classes are partly resolved reflectively; keep them intact.
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
