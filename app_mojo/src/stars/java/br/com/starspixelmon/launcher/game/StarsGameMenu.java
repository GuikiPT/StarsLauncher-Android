package br.com.starspixelmon.launcher.game;

import android.app.Activity;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import git.artdeell.mojo.R;

/**
 * Mojo's side menu in the game (the gear button): force close, log, custom key, quick settings
 * and the controls editor's options.
 *
 * It gets the Stars look: the purple panel, white Avenir text and magenta lines between items.
 *
 * Its item "Controles personalizados" turns on the controls editor and closes the menu, while the
 * editor's options (add, load, save, set default, leave) are only in the menu after opening it
 * again. The menu opens again by itself, right as the editor starts.
 */
public final class StarsGameMenu {
    private StarsGameMenu() {}

    /** Hooks the game screen's side menu (GameActivity), once. */
    static void attach(Activity activity) {
        DrawerLayout drawer = activity.findViewById(R.id.main_drawer_options);
        ListView menu = activity.findViewById(R.id.main_navigation_view);
        if (drawer == null || menu == null || drawer.getTag(R.id.main_navigation_view) != null) return;
        drawer.setTag(R.id.main_navigation_view, Boolean.TRUE);
        style(menu);
        drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            private ListAdapter mOpenedWith;

            @Override
            public void onDrawerOpened(@NonNull View view) {
                mOpenedWith = menu.getAdapter();
            }

            @Override
            public void onDrawerClosed(@NonNull View view) {
                ListAdapter now = menu.getAdapter();
                boolean editorStarted = mOpenedWith != null && now != mOpenedWith && isEditorMenu(now);
                mOpenedWith = null;
                if (editorStarted) drawer.post(() -> drawer.openDrawer(menu));
            }

            private boolean isEditorMenu(ListAdapter adapter) {
                if (adapter == null || adapter.getCount() == 0) return false;
                String first = activity.getResources().getStringArray(R.array.menu_customcontrol)[0];
                return first.equals(String.valueOf(adapter.getItem(0)));
            }
        });
    }

    private static void style(ListView menu) {
        menu.setBackground(ContextCompat.getDrawable(menu.getContext(), R.drawable.stars_side_menu));
        menu.setDivider(ContextCompat.getDrawable(menu.getContext(), R.drawable.stars_side_menu_divider));
        menu.setDividerHeight(dp(menu, 1));
        Typeface font = ResourcesCompat.getFont(menu.getContext(), R.font.avenir_heavy);
        // Items are Mojo's plain list rows; each new row is styled as the list adds it (rows the
        // list reuses, also after the editor swaps the items, are already styled).
        for (int i = 0; i < menu.getChildCount(); i++) styleItem(menu.getChildAt(i), font);
        menu.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) { styleItem(child, font); }
            @Override public void onChildViewRemoved(View parent, View child) {}
        });
    }

    private static void styleItem(View item, Typeface font) {
        if (!(item instanceof TextView)) return;
        TextView text = (TextView) item;
        text.setTextColor(0xFFFFFFFF);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        if (font != null) text.setTypeface(font);
        text.setPaddingRelative(dp(item, 20), text.getPaddingTop(), dp(item, 16), text.getPaddingBottom());
    }

    private static int dp(View view, int dp) {
        return Math.round(dp * view.getResources().getDisplayMetrics().density);
    }
}
