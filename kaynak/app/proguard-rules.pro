# Tuş sunucusu ADB kabuğundan app_process ile çağrılır: adı ve main'i korunmalı
-keep class tr.akillikumanda.TusSunucu { public static void main(java.lang.String[]); }
-dontobfuscate
