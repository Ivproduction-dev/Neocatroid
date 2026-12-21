# Правила только для buildType template, из которого собирается рантайм
# шаблон для собранных приложений. Редактор и storeRelease это не трогает.
#
# Обфускация выключена сознательно: XStream пишет имена полей в code.xml,
# конвертеры ищут кирпичи и скрипты через Class.forName по простому имени,
# а LunoScript обращается к классам и членам по именам из скриптов
# пользователя. Переименование сломало бы чужие проекты молча. Minify при
# этом включён: R8 режет недостижимый код и библиотеки, логи убираются
# правилами из proguard-runtime.pro.
-dontobfuscate
-dontoptimize

# Рантайм собранного приложения целиком: загрузчик, расшифровка, neoui
-keep class org.catrobat.catroid.apkbuildV3.** { *; }
-keep interface org.catrobat.catroid.apkbuildV3.** { *; }

# Кирпичи и скрипты ищутся по имени из code.xml, включая физику
-keep class org.catrobat.catroid.physics.** { *; }
-keep interface org.catrobat.catroid.physics.** { *; }
-keep class org.catrobat.catroid.userbrick.** { *; }
-keep class org.catrobat.catroid.particles.** { *; }

# Классы, которые LunoScript и плагины могут трогать отражением по имени
-keep @com.danvexteam.lunoscript_annotations.LunoClass class * { *; }
-keep class org.catrobat.catroid.plugins.** { *; }
-keep class org.catrobat.catroid.neoscript.** { *; }
-keep class org.catrobat.catroid.utils.lunoscript.** { *; }

# XStream: имена полей и классов из code.xml должны совпадать 1 в 1
-keepnames class * implements java.io.Serializable
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    !static !transient <fields>;
    !private <fields>;
    !private <methods>;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Enum ищут через valueOf по имени из code.xml и настроек
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# JNI: имена нативных методов менять и резать нельзя
-keepclasseswithmembernames class * {
    native <methods>;
}
