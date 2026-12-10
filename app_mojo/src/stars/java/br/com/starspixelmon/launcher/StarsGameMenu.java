package br.com.starspixelmon.launcher;

import android.app.Activity;
import android.view.View;
import android.widget.ListAdapter;
import android.widget.ListView;
import androidx.annotation.NonNull;
import androidx.drawerlayout.widget.DrawerLayout;
import git.artdeell.mojo.R;

/**
 * In the game, Mojo's side menu item "Controles personalizados" turns on the controls editor and
 * closes the menu; its options (add, load, save, set default, leave) are only in the menu after
 * opening it again. This opens it again by itself, right as the editor starts.
 */
final class StarsEditorMenu {
    private StarsEditorMenu() {}

    /** Hooks the game screen's side menu (GameActivity), once. */
    static void attach(Activity activity) {
        DrawerLayout drawer = activity.findViewById(R.id.main_drawer_options);
        ListView menu = activity.findViewById(R.id.main_navigation_view);
        if (drawer == null || menu == null || drawer.getTag(R.id.main_navigation_view) != null) return;
        drawer.setTag(R.id.main_navigation_view, Boolean.TRUE);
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
}
