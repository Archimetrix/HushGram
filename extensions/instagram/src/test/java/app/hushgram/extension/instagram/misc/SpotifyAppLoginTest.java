/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.misc;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.Signature;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.shared.SettingsContextRule;
import app.hushgram.extension.shared.diagnostics.HookStatus;

/**
 * The Spotify link: a re-signed build is told no Spotify app can sign it in, so Instagram uses
 * Spotify's web sign-in. Other lookups, a Meta-signed build and an unreadable key keep the system's
 * answer.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 37})
public class SpotifyAppLoginTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final Signature OUR_KEY = new Signature("308201a0b1c2d3");
    private static final String SPOTIFY = "com.spotify.music";

    private PackageManager packages;
    private Intent login;
    private Intent link;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        packages = context.getPackageManager();
        InstagramSignature.ownSigners = null;
        HookStatus.clear();
        login = answered(new Intent("com.spotify.sso.action.START_AUTH_FLOW").setPackage(SPOTIFY));
        link = answered(new Intent(Intent.ACTION_VIEW).setPackage(SPOTIFY));
    }

    @After
    public void tearDown() {
        InstagramSignature.ownSigners = null;
        HookStatus.clear();
    }

    private Intent answered(Intent intent) {
        ResolveInfo resolved = new ResolveInfo();
        resolved.activityInfo = new ActivityInfo();
        resolved.activityInfo.packageName = SPOTIFY;
        resolved.activityInfo.name = "com.spotify.Screen";
        shadowOf(packages).addResolveInfoForIntent(intent, resolved);
        return intent;
    }

    private static String trustLine() {
        for (String line : HookStatus.report()) {
            if (line.startsWith(FamilyNames.RESTORE_TRUST + ":")) return line;
        }
        return "";
    }

    @Test
    public void aReSignedBuildFindsNoSpotifyAppToSignInWith() {
        InstagramSignature.ownSigners = new Signature[]{OUR_KEY};
        assertNull(SpotifyAppLogin.resolveActivity(packages, login, 0));
        assertTrue(SpotifyAppLogin.queryIntentActivities(packages, login, 0).isEmpty());
        assertTrue(trustLine(), trustLine().contains(SpotifyAppLogin.SKIPPED + " 2"));
    }

    @Test
    public void otherLookupsKeepTheSystemsAnswer() {
        InstagramSignature.ownSigners = new Signature[]{OUR_KEY};
        assertNotNull(SpotifyAppLogin.resolveActivity(packages, link, 0));
        List<ResolveInfo> found = SpotifyAppLogin.queryIntentActivities(packages, link, 0);
        assertFalse(found.isEmpty());
        assertFalse(trustLine(), trustLine().contains(SpotifyAppLogin.SKIPPED));
    }

    @Test
    public void aMetaSignedBuildStillHandsOffToSpotify() {
        PackageInfo self = new PackageInfo();
        self.packageName = OwnPackage.name();
        List<Signature> meta = InstagramSignature.originalSigners(self);
        InstagramSignature.ownSigners = meta.toArray(new Signature[0]);
        assertNotNull(SpotifyAppLogin.resolveActivity(packages, login, 0));
        assertFalse(trustLine(), trustLine().contains(SpotifyAppLogin.SKIPPED));
    }

    @Test
    public void anUnreadableKeyKeepsTheSystemsAnswer() {
        assertNotNull(SpotifyAppLogin.resolveActivity(packages, login, 0));
        assertFalse(SpotifyAppLogin.queryIntentActivities(packages, login, 0).isEmpty());
    }
}
