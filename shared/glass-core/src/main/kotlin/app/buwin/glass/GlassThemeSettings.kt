package app.buwin.glass

import android.app.AlertDialog
import android.content.Context

/** Shared material polarity. AUTO retains the existing background adaptation. */
enum class GlassThemeMode { AUTO, LIGHT, DARK }

/** App-scoped storage and native picker; no Activity, bitmap or listener is retained. */
object GlassThemeSettings {
    private const val FILE = "buwin_glass_core"
    private const val KEY = "appearance"
    @JvmStatic fun read(context: Context): GlassThemeMode =
        when (context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "auto")) {
            "light" -> GlassThemeMode.LIGHT
            "dark" -> GlassThemeMode.DARK
            else -> GlassThemeMode.AUTO
        }
    @JvmStatic fun save(context: Context, mode: GlassThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY, mode.name.lowercase(java.util.Locale.ROOT)).apply()
    }
    private fun vietnamese(context: Context) = context.resources.configuration.locales[0].language == "vi"
    @JvmStatic fun title(context: Context): String =
        if (vietnamese(context)) "Giao diện Liquid Glass" else "Liquid Glass appearance"
    @JvmStatic fun summary(context: Context): String = labels(context)[read(context).ordinal]
    private fun labels(context: Context): Array<String> = if (vietnamese(context))
        arrayOf("Tự động theo nền", "Sáng", "Tối") else arrayOf("Automatic from background", "Light", "Dark")
    @JvmStatic fun showPicker(context: Context, changed: Runnable) {
        AlertDialog.Builder(context).setTitle(title(context))
            .setSingleChoiceItems(labels(context), read(context).ordinal) { dialog, which ->
                save(context, GlassThemeMode.entries[which])
                changed.run()
                dialog.dismiss()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }
}
