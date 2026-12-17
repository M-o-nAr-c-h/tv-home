package com.home.tvlauncher;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.View;

/**
 * The remote's click when focus moves. Android plays it only when it moves focus itself; scrolling rows
 * (HorizontalScrollView, ScrollView) take the arrow keys and move focus without a sound, so rows were silent.
 * Each screen calls {@link #after} from dispatchKeyEvent: when a view consumed an arrow key and focus moved, the
 * click plays here (when nothing consumed it, Android moves focus and plays the click itself, so it is not doubled).
 * It follows the TV's own "sound effects" setting, as Android's click does.
 */
final class KeySound {
    private KeySound() { }

    static boolean after(Activity a, KeyEvent e, View before, boolean handled) {
        if (!handled || e.getAction() != KeyEvent.ACTION_DOWN) return handled;
        int sound;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT: sound = SoundEffectConstants.NAVIGATION_LEFT; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: sound = SoundEffectConstants.NAVIGATION_RIGHT; break;
            case KeyEvent.KEYCODE_DPAD_UP: sound = SoundEffectConstants.NAVIGATION_UP; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: sound = SoundEffectConstants.NAVIGATION_DOWN; break;
            default: return handled;
        }
        View now = a.getCurrentFocus();
        if (now != null && now != before) {
            now.playSoundEffect(sound);
            if (android.util.Log.isLoggable("TVHomeFocus", android.util.Log.VERBOSE)) android.util.Log.v("TVHomeFocus", "click");
        }
        return handled;
    }
}
