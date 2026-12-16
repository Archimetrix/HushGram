/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.misc;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.shared.diagnostics.HookStatus;

/**
 * Part of "Restore trust on re-signed builds": where Instagram's Spotify link (Notes music,
 * Settings > Spotify) hands off to the Spotify app.
 *
 * <p>Linking Spotify, Instagram first looks for the Spotify app and, when it finds one, asks it to
 * sign the person in for Instagram. Spotify answers only an app whose package name and signing key
 * it has on file for Instagram's client id, so a re-signed Instagram is turned away and the screen
 * shows "Spotify account couldn't be linked". It is the same refusal the Facebook app gives (#760).
 *
 * <p>On a re-signed build the lookup answers that no Spotify app can take the sign-in. Instagram
 * then moves on to its other way in, Spotify's sign-in page in a web view or the browser, which
 * checks the redirect and not the app's key. Only a lookup for Spotify's own sign-in action is
 * touched, so opening a Spotify link or any other lookup keeps the system's answer, as does a build
 * that still carries Meta's key or whose key can't be read. Like the rest of the patch, this reads
 * no setting, so Pause doesn't change it.
 */
public final class SpotifyAppLogin {

    private SpotifyAppLogin() {}

    /** The name Hook status counts a skipped hand-off under. */
    static final String SKIPPED = "spotify app login skipped";

    /** The prefix of the actions Spotify's sign-in screen answers, START_AUTH_FLOW among them. */
    static final String AUTH_ACTION_PREFIX = "com.spotify.sso.";

    static boolean isSpotifyLogin(@Nullable Intent intent) {
        String action = intent == null ? null : intent.getAction();
        return action != null && action.startsWith(AUTH_ACTION_PREFIX);
    }

    private static boolean skip(PackageManager packages, @Nullable Intent intent) {
        try {
            if (isSpotifyLogin(intent) && InstagramSignature.isReSigned(packages)) {
                HookStatus.counted(FamilyNames.RESTORE_TRUST, SKIPPED);
                return true;
            }
        } catch (Throwable failure) {
            HookStatus.threw(FamilyNames.RESTORE_TRUST, "spotify app login", failure);
        }
        return false;
    }

    /** Stands in for {@code packages.resolveActivity(intent, flags)} in the Spotify sign-in code. */
    @Nullable
    public static ResolveInfo resolveActivity(PackageManager packages, Intent intent, int flags) {
        if (skip(packages, intent)) return null;
        return packages.resolveActivity(intent, flags);
    }

    /** Stands in for {@code packages.queryIntentActivities(intent, flags)} in the Spotify sign-in code. */
    public static List<ResolveInfo> queryIntentActivities(PackageManager packages, Intent intent, int flags) {
        if (skip(packages, intent)) return Collections.emptyList();
        return packages.queryIntentActivities(intent, flags);
    }
}
