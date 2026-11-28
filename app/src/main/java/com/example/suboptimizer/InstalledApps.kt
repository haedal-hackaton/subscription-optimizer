package com.example.suboptimizer

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.text.Collator

internal fun findLaunchableApps(context: Context): List<CatalogApp> {
    val manager = context.packageManager
    val homePackages = manager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
    ).mapNotNull { it.activityInfo?.packageName }.toSet()
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val collator = Collator.getInstance()
    return manager.queryIntentActivities(launcher, 0)
        .mapNotNull { it.activityInfo?.applicationInfo }
        .filter { it.packageName != context.packageName && it.packageName !in homePackages }
        .distinctBy { it.packageName }
        .map { info -> CatalogApp(manager.getApplicationLabel(info).toString(), info.packageName) }
        .sortedWith(compareBy(collator) { it.displayName })
}

internal fun linkedAppDisplayName(context: Context, packageName: String): String {
    CatalogService.forPackage(packageName)?.app?.let { return it.displayName }
    val manager = context.packageManager
    return try {
        manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }
}
