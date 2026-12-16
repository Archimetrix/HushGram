/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.morphe.patches.instagram.misc.resignedtrust

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.instagram.misc.extension.classesLoadingString
import app.morphe.patches.instagram.misc.extension.patchLog
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

/** The action of Spotify's sign-in screen, which the Spotify auth SDK in Instagram asks the Spotify app to show. */
internal const val SPOTIFY_AUTH_ACTION = "com.spotify.sso.action.START_AUTH_FLOW"

private const val SPOTIFY_EXTENSION = "Lapp/hushgram/extension/instagram/misc/SpotifyAppLogin;"

private const val PM = "Landroid/content/pm/PackageManager;"

/** PackageManager's two app lookups and the extension methods that answer them for the Spotify sign-in. */
private val SPOTIFY_LOOKUPS = mapOf(
    "$PM->resolveActivity(Landroid/content/Intent;I)Landroid/content/pm/ResolveInfo;" to
        "$SPOTIFY_EXTENSION->resolveActivity($PM" + "Landroid/content/Intent;I)Landroid/content/pm/ResolveInfo;",
    "$PM->queryIntentActivities(Landroid/content/Intent;I)Ljava/util/List;" to
        "$SPOTIFY_EXTENSION->queryIntentActivities($PM" + "Landroid/content/Intent;I)Ljava/util/List;",
)

private fun Instruction.spotifyLookup(): String? {
    if (opcode != Opcode.INVOKE_VIRTUAL && opcode != Opcode.INVOKE_VIRTUAL_RANGE) return null
    return SPOTIFY_LOOKUPS[(this as ReferenceInstruction).reference.toString()]
}

/**
 * The methods of the classes that load Spotify's sign-in action and look an app up with
 * PackageManager. Empty when this build has no Spotify sign-in code. The extension looks at each
 * lookup's Intent and only changes the answer for Spotify's own sign-in action, so a class that
 * holds other lookups too keeps their answers.
 */
internal fun BytecodePatchContext.spotifyAppLoginLookups(): List<Method> =
    classesLoadingString(SPOTIFY_AUTH_ACTION).flatMap { owner ->
        owner.methods.filter { method ->
            method.implementation?.instructions?.any { it.spotifyLookup() != null } == true
        }
    }

/**
 * Sends each of the method's app lookups to the extension, with the same registers, the
 * PackageManager first, so nothing that jumps to a lookup moves and its result is read as before.
 * Returns how many it changed.
 */
internal fun MutableMethod.lookUpSpotifyAppThroughExtension(): Int {
    var changed = 0
    implementation!!.instructions.toList().forEachIndexed { index, call ->
        val target = call.spotifyLookup() ?: return@forEachIndexed
        val replacement = when (call) {
            is RegisterRangeInstruction -> {
                if (call.registerCount != 3) return@forEachIndexed
                "invoke-static/range { v${call.startRegister} .. v${call.startRegister + 2} }, $target"
            }
            is FiveRegisterInstruction -> {
                if (call.registerCount != 3) return@forEachIndexed
                "invoke-static { v${call.registerC}, v${call.registerD}, v${call.registerE} }, $target"
            }
            else -> return@forEachIndexed
        }
        replaceInstruction(index, replacement)
        changed++
    }
    return changed
}

/**
 * Routes Instagram's Spotify sign-in away from the Spotify app on a re-signed build (the Spotify
 * link fails with "Spotify account couldn't be linked"). Unlike the other steps of the patch, a
 * build without the Spotify sign-in code isn't an error: the patch goes on and says so.
 */
internal fun BytecodePatchContext.routeSpotifyLoginAroundTheApp(patch: String) {
    val found = spotifyAppLoginLookups()
    if (found.isEmpty()) {
        patchLog.warning("$patch: no Spotify sign-in code found in this Instagram build, so the Spotify link is left as it is.")
        return
    }
    var changed = 0
    found.forEach { method ->
        changed += mutableClassDefBy(method.definingClass).methods.single { it.toString() == method.toString() }
            .lookUpSpotifyAppThroughExtension()
    }
    patchLog.info("$patch: sent $changed Spotify app lookup(s) in ${found.size} method(s) through the extension.")
}
