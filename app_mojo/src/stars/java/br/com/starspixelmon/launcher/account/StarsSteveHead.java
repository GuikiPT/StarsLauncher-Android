package br.com.starspixelmon.launcher.account;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.core.StarsFiles;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

import git.artdeell.mojo.authenticator.accounts.SkinHeadRenderer;
import git.artdeell.mojo.extra.ExtraConstants;
import git.artdeell.mojo.extra.ExtraCore;

/**
 * Head shown for offline ("Conta Pirata") accounts, which have no skin of their own: Steve.
 * The skin comes once from the site Mojo uses for Microsoft heads and is drawn with Mojo's
 * head renderer, so both kinds of head look alike. Cached in the Stars folder.
 */
public final class StarsSteveHead {
    private static final String SKIN_URL = "https://mineskin.eu/skin/MHF_Steve";
    private static Bitmap sHead;
    private static boolean sLoading;

    private StarsSteveHead() {}

    /** The head, or null while it is being fetched (the account list refreshes when it is ready). */
    static Bitmap get(Context context) {
        if (sHead != null || sLoading) return sHead;
        File file = new File(StarsFiles.dir(context.getApplicationContext()), "steve-head.webp");
        if (file.isFile()) {
            sHead = BitmapFactory.decodeFile(file.getPath());
            if (sHead != null) return sHead;
        }
        sLoading = true;
        StarsConfig.EXECUTOR.execute(() -> {
            Bitmap head = fetch(file);
            StarsConfig.MAIN.post(() -> {
                sLoading = false;
                if (head == null) return; // offline: tried again next time the list is drawn
                sHead = head;
                ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
            });
        });
        return null;
    }

    private static Bitmap fetch(File file) {
        File skinFile = new File(file.getParentFile(), "steve-skin.png");
        try {
            if (!StarsFiles.download(null, SKIN_URL, skinFile, false)) return null;
            Bitmap skin = BitmapFactory.decodeFile(skinFile.getPath());
            if (skin == null) return null;
            Bitmap head = new SkinHeadRenderer().render(100, skin);
            skin.recycle();
            if (head == null) return null;
            try (FileOutputStream out = new FileOutputStream(file)) {
                head.compress(Bitmap.CompressFormat.WEBP, 90, out);
            }
            return head;
        } catch (IOException | RuntimeException e) {
            return null;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            skinFile.delete();
        }
    }
}
