package app.hushmessenger.patches.controls

import app.hushmessenger.patches.MessengerTarget
import app.morphe.patcher.patch.bytecodePatch

val liquidGlassPatch = bytecodePatch(
    name = "Buwin Liquid Glass",
    description = "Floating Messenger tabs with live blur and refraction. Turn on Liquid Glass in Buwin settings > Controls > Navigation. Android 12 or newer.",
    default = true,
) {
    compatibleWith(MessengerTarget.COMPATIBILITY)
    dependsOn(settingsExtension)
    execute { recordControl("liquid_glass") }
}
