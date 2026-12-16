package br.com.starspixelmon.launcher.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import java.text.DateFormat;
import java.util.Date;

import git.artdeell.mojo.BuildConfig;
import git.artdeell.mojo.R;

/**
 * "Sobre" in the Ferramentas menu: version, where the app came from, build date, contact and the
 * privacy policy. Google Play asks for the contact and the policy inside the app, and Mojang's
 * brand rules ask for the "not official" line.
 */
public final class StarsAbout {
    private StarsAbout() {}

    /** @param privacyUrl launcher.yml's links.privacy, or null for the built-in link */
    public static void show(Activity activity, String privacyUrl) {
        String version = BuildConfig.VERSION_NAME;
        int channel = BuildConfig.DEBUG ? R.string.stars_about_channel_debug
                : BuildConfig.STARS_PLAY ? R.string.stars_about_channel_play
                : R.string.stars_about_channel_github;
        String built = BuildConfig.STARS_BUILD_TIME > 0
                ? DateFormat.getDateInstance(DateFormat.LONG).format(new Date(BuildConfig.STARS_BUILD_TIME))
                : "-";
        String policy = privacyUrl != null ? privacyUrl : BuildConfig.STARS_PRIVACY_URL;

        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(R.string.stars_about_title)
                .setMessage(activity.getString(R.string.stars_about_msg,
                        version, activity.getString(channel), built, BuildConfig.STARS_CONTACT))
                .setPositiveButton(R.string.stars_about_close, null)
                .setNeutralButton(R.string.stars_about_privacy,
                        (d, w) -> open(activity, new Intent(Intent.ACTION_VIEW, Uri.parse(policy))))
                .setNegativeButton(R.string.stars_about_contact,
                        (d, w) -> open(activity, new Intent(Intent.ACTION_SENDTO,
                                Uri.parse("mailto:" + BuildConfig.STARS_CONTACT))))
                .show();
    }

    private static void open(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
        } catch (Exception ignored) {
            // No browser or e-mail app: nothing to open it with.
        }
    }
}
