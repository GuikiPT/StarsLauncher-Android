package br.com.starspixelmon.launcher.account;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.core.StarsFiles;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.util.AttributeSet;
import android.view.View;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;

import com.kdt.mcgui.MineButton;

import java.net.HttpURLConnection;
import java.util.regex.Pattern;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;

/**
 * The Conta Pirata login button. Before Mojo creates the account, it asks Mojang whether the
 * name already belongs to an original Minecraft account. The server treats such a name as
 * its owner and asks for that account's login, which a Conta Pirata can't give ("Invalid
 * session"), so the player is warned and can pick another name.
 * Without internet, or if Mojang doesn't answer, the account is created as before.
 */
public class StarsOfflineLoginButton extends MineButton {
    /** Same rule as Mojo's LocalLoginFragment; other names are refused there. */
    private static final Pattern VALID = Pattern.compile("^[a-zA-Z0-9_]{3,16}$");
    private static final String PROFILE_URL = "https://api.mojang.com/users/profiles/minecraft/";

    /** A name the player chose to use anyway. */
    private String mAccepted;
    private boolean mChecking;

    public StarsOfflineLoginButton(Context context) {
        super(context);
    }

    public StarsOfflineLoginButton(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean performClick() {
        EditText field = findField();
        String name = field == null ? "" : field.getText().toString().trim();
        if (!VALID.matcher(name).matches() || name.equals(mAccepted)) return super.performClick();
        if (mChecking) return true;
        mChecking = true;
        setEnabled(false);
        StarsConfig.EXECUTOR.execute(() -> {
            boolean taken = isTaken(name);
            Tools.runOnUiThread(() -> {
                mChecking = false;
                setEnabled(true);
                if (!isAttachedToWindow()) return;
                if (!taken) {
                    super.performClick();
                    return;
                }
                warn(name, field);
            });
        });
        return true;
    }

    private void warn(String name, EditText field) {
        Activity activity = findActivity();
        if (activity == null || activity.isFinishing()) return;
        new AlertDialog.Builder(activity)
                .setTitle(R.string.stars_name_taken_title)
                .setMessage(activity.getString(R.string.stars_name_taken_msg, name))
                .setPositiveButton(R.string.stars_name_taken_change, (d, w) -> {
                    field.requestFocus();
                    field.selectAll();
                })
                .setNegativeButton(R.string.stars_name_taken_use, (d, w) -> {
                    mAccepted = name;
                    super.performClick();
                })
                .show();
    }

    /** True only when Mojang says the name has an owner (any error counts as free). */
    private static boolean isTaken(String name) {
        HttpURLConnection c = null;
        try {
            c = StarsFiles.open(PROFILE_URL + name);
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            return c.getResponseCode() == 200;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private EditText findField() {
        View root = getRootView();
        View v = root == null ? null : root.findViewById(R.id.login_edit_email);
        return v instanceof EditText ? (EditText) v : null;
    }

    private Activity findActivity() {
        Context c = getContext();
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
