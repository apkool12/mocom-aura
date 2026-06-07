package com.eunsik.aura.data.app

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo

/** 사용자에게 보여줄 설치 앱 정보 (런처에 노출되는 앱). */
data class AppInfo(
    val packageName: String,
    val label: String
)

/**
 * 런처 실행이 가능한 설치 앱 목록을 조회한다.
 * 자기 자신(Aura)은 제외하고 라벨 가나다순으로 정렬한다.
 */
class InstalledAppsProvider(context: Context) {
    private val appContext = context.applicationContext

    fun loadLaunchableApps(): List<AppInfo> {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = runCatching {
            pm.queryIntentActivities(intent, 0)
        }.getOrDefault(emptyList())

        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == appContext.packageName) return@mapNotNull null
                val label = runCatching { info.loadLabel(pm).toString() }
                    .getOrDefault(pkg)
                    .ifBlank { pkg }
                AppInfo(packageName = pkg, label = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    /** 패키지명 → 라벨 (없으면 패키지명 그대로). */
    fun labelFor(packageName: String): String {
        val pm = appContext.packageManager
        return runCatching {
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)
    }
}
