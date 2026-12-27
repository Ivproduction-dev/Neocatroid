package org.catrobat.catroid.apkbuild

internal fun isApkSignatureEntry(name: String): Boolean {
    if (!name.startsWith("META-INF/", ignoreCase = true)) return false
    val file = name.substringAfter('/')
    if ('/' in file) return false
    return file.equals("MANIFEST.MF", ignoreCase = true) ||
        file.endsWith(".SF", ignoreCase = true) || file.endsWith(".RSA", ignoreCase = true) ||
        file.endsWith(".EC", ignoreCase = true)
}
