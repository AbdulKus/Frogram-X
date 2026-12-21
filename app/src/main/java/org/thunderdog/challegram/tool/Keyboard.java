/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * File created on 23/04/2015 at 19:19
 */
package org.thunderdog.challegram.tool;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.IBinder;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.InputMethodManager;

import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.unsorted.Settings;

public class Keyboard {
  public static void show (View view) {
    if (view != null) {
      try {
        view.requestFocus();

        InputMethodManager manager;

        manager = (InputMethodManager) UI.getAppContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        manager.showSoftInput(view, 0);
      } catch (Throwable throwable) {
        Log.e("Cannot show keyboard", throwable);
      }
    }
  }

  public static void showSuggestions (View view, CompletionInfo[] suggestions) {
    if (view != null) {
      try {
        InputMethodManager manager;

        manager = (InputMethodManager) UI.getAppContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        manager.displayCompletions(view, suggestions);
      } catch (Throwable throwable) {
        Log.e("Cannot show suggestions", throwable);
      }
    }
  }

  public static void hide (View view) {
    if (view != null) {
      InputMethodManager manager = (InputMethodManager) UI.getAppContext().getSystemService(Context.INPUT_METHOD_SERVICE);
      IBinder token = view.getWindowToken();
      Activity activity = UI.getContext(view.getContext());
      Window window = activity != null ? activity.getWindow() : null;
      if (token == null && window != null) {
        View focused = window.getCurrentFocus();
        token = focused != null ? focused.getWindowToken() : window.getDecorView().getWindowToken();
      }
      if (manager != null && token != null) {
        manager.hideSoftInputFromWindow(token, 0);
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && window != null) {
        WindowInsetsController controller = window.getInsetsController();
        if (controller != null) {
          controller.hide(WindowInsets.Type.ime());
        }
      }
    }
  }

  /*public static void hideForAll (ViewGroup group) {
    final int size = group.getChildCount();
    for (int i = 0; i < size; i++) {
      View view = group.getChildAt(i);
      if (view instanceof ViewGroup) {
        hideForAll((ViewGroup) view);
      } else if (view instanceof EditText) {
        Keyboard.hide(view);
      }
    }
  }*/

  public static void hideList (View... views) {
    for (View view : views) {
      hide(view);
    }
  }

  /*public static void clearSizes () {
    SharedPreferences.Editor editor;
    editor = Prefs.instance().getStorage(Prefs.KEYBOARD_STORAGE_KEY).edit();
    editor.remove("size" + Configuration.ORIENTATION_LANDSCAPE);
    editor.remove("size" + Configuration.ORIENTATION_PORTRAIT);
    editor.remove("size" + Configuration.ORIENTATION_UNDEFINED);
    editor.apply();
  }*/

  public static void processSize (int size) {
    if (size > 0) {
      //int prevSize = getSize(0);
      //if (force || size > prevSize || prevSize - size > Screen.dp(56f)) {
      Settings.instance().setKeyboardSize(UI.getOrientation(), size);
      //}
    }
  }

  public static int getSize () {
    return getSize(Math.round((float) Screen.currentActualHeight() * .45f));
  }

  public static int getSize (int defValue) {
    int size = Settings.instance().getKeyboardSize(UI.getOrientation(), defValue);
    return Math.max(size, Screen.dp(75f));
  }

  public interface OnStateChangeListener {
    void onKeyboardStateChanged (boolean isVisible);
    void closeAdditionalKeyboards ();
  }
}
