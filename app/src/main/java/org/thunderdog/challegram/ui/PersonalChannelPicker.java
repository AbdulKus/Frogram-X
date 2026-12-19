/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui;

import android.widget.Toast;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.util.StringList;

import java.util.ArrayList;

import me.vkryl.core.collection.IntList;
import me.vkryl.core.lambda.RunnableLong;

/** Shared picker for pinning, changing or removing the user's personal channel. */
final class PersonalChannelPicker {
  private static final int ACTION_OPEN = -1;
  private static final int ACTION_REMOVE = -2;

  private PersonalChannelPicker () { }

  static void show (ViewController<?> owner, long currentChatId, RunnableLong onChanged) {
    if (owner.isDestroyed()) return;
    Tdlib tdlib = owner.tdlib();
    tdlib.client().send(new TdApi.GetSuitablePersonalChats(), response -> UI.post(() -> {
      if (owner.isDestroyed()) return;
      long[] chatIds = response instanceof TdApi.Chats ? ((TdApi.Chats) response).chatIds : new long[0];
      if (chatIds.length == 0 && currentChatId == 0) {
        MessageDialogStyle panel = new MessageDialogStyle(owner, Lang.getString(R.string.FrogramPersonalChannel), true);
        panel.addScrollable(panel.label(Lang.getString(R.string.FrogramPersonalChannelEmpty), 15, Theme.getColor(ColorId.glassText), false), 10, 180);
        panel.add(panel.button(Lang.getOK(), Theme.getColor(ColorId.glassActive), false, panel::dismiss), 14);
        panel.show();
        return;
      }

      ArrayList<Long> mappedChats = new ArrayList<>(chatIds.length);
      IntList ids = new IntList(chatIds.length + 2);
      StringList strings = new StringList(chatIds.length + 2);
      IntList colors = new IntList(chatIds.length + 2);
      IntList icons = new IntList(chatIds.length + 2);

      if (currentChatId != 0) {
        ids.append(ACTION_OPEN);
        strings.append(Lang.getString(R.string.FrogramPersonalChannelOpen));
        colors.append(ViewController.OptionColor.NORMAL);
        icons.append(R.drawable.baseline_bullhorn_24);
      }

      for (int i = 0; i < chatIds.length; i++) {
        long chatId = chatIds[i];
        TdApi.Chat chat = tdlib.chat(chatId);
        String title = chat != null ? chat.title : Long.toString(chatId);
        mappedChats.add(chatId);
        ids.append(i);
        strings.append(title);
        colors.append(chatId == currentChatId ? ViewController.OptionColor.BLUE : ViewController.OptionColor.NORMAL);
        icons.append(chatId == currentChatId ? R.drawable.baseline_check_24 : R.drawable.baseline_bullhorn_24);
      }

      if (currentChatId != 0) {
        ids.append(ACTION_REMOVE);
        strings.append(Lang.getString(R.string.FrogramPersonalChannelRemove));
        colors.append(ViewController.OptionColor.RED);
        icons.append(R.drawable.baseline_delete_24);
      }

      owner.showOptions(Lang.getString(R.string.FrogramPersonalChannel),
        ids.get(), strings.get(), colors.get(), icons.get(), (itemView, id) -> {
          if (id == ACTION_OPEN) {
            tdlib.ui().openChat(owner, currentChatId, new TdlibUi.ChatOpenParameters().keepStack().removeDuplicates());
          } else if (id == ACTION_REMOVE) {
            apply(owner, 0, onChanged);
          } else if (id >= 0 && id < mappedChats.size()) {
            long selected = mappedChats.get(id);
            if (selected != currentChatId) {
              apply(owner, selected, onChanged);
            }
          }
          return true;
        });
    }));
  }

  private static void apply (ViewController<?> owner, long chatId, RunnableLong onChanged) {
    owner.tdlib().client().send(new TdApi.SetPersonalChat(chatId), response -> UI.post(() -> {
      if (owner.isDestroyed()) return;
      if (response instanceof TdApi.Ok) {
        onChanged.runWithLong(chatId);
      } else {
        UI.showToast(R.string.FrogramPersonalChannelFailed, Toast.LENGTH_SHORT);
      }
    }));
  }
}
