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
 * File created on 18/02/2016 at 18:52
 */
package org.thunderdog.challegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.annotation.UiThread;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.base.SettingView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.BackHeaderButton;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.util.Unlockable;
import org.thunderdog.challegram.v.CustomRecyclerView;

public class InviteLinkController extends SettingsPageController<InviteLinkController.Arguments> implements View.OnClickListener, Unlockable {
  private static final int FLAG_GETTING_LINK = 0x01;

  private long chatId;
  private @Nullable TdApi.ChatInviteLink inviteLink;
  private Callback callback;
  private SettingsAdapter adapter;
  private boolean isChannel;
  private int flags;

  public InviteLinkController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public CharSequence getName () {
    return Lang.getString(R.string.InviteLink);
  }

  public void setCallback (Callback callback) {
    this.callback = callback;
  }

  @Override
  public void setArguments (Arguments args) {
    super.setArguments(args);

    chatId = args.chatId;
    inviteLink = args.inviteLink;

    isChannel = tdlib.isChannel(args.chatId);
  }

  @Override
  public int getId () {
    return R.id.controller_inviteLink;
  }

  @Override
  protected void onCreateView (Context context, CustomRecyclerView recyclerView) {
    adapter = new SettingsAdapter(this) {
      @Override
      protected void setValuedSetting (ListItem item, SettingView view, boolean isUpdate) {
        if (item.getId() == R.id.btn_inviteLink) {
          view.setData(inviteLink != null ? inviteLink.inviteLink : Lang.getString(R.string.GeneratingLink));
        }
      }
    };
    adapter.setItems(new ListItem[] {
      new ListItem(ListItem.TYPE_SHADOW_TOP),
      new ListItem(ListItem.TYPE_VALUED_SETTING, R.id.btn_inviteLink, R.drawable.baseline_link_24, R.string.InviteLink),
      new ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      new ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, isChannel ? R.string.ChannelLinkInfo : R.string.LinkInfo),
      new ListItem(ListItem.TYPE_SHADOW_TOP),
      new ListItem(ListItem.TYPE_SETTING, R.id.btn_copyLink, 0, R.string.CopyLink),
      new ListItem(ListItem.TYPE_SEPARATOR_FULL),
      new ListItem(ListItem.TYPE_SETTING, R.id.btn_revokeLink, 0, R.string.RevokeLink),
      new ListItem(ListItem.TYPE_SEPARATOR_FULL),
      new ListItem(ListItem.TYPE_SETTING, R.id.btn_share, 0, R.string.ShareLink),
      new ListItem(ListItem.TYPE_SHADOW_BOTTOM)
    }, false);
    recyclerView.setAdapter(adapter);

    if (inviteLink == null) {
      tdlib.getPrimaryChatInviteLink(chatId, (inviteLink, error) -> runOnUiThread(() ->
        processInviteLink(inviteLink, error)
      ));
    }
  }

  @UiThread
  private void processInviteLink (TdApi.ChatInviteLink newInviteLink, @Nullable TdApi.Error error) {
    if (error != null) {
      UI.showError(error);
      if (!isDestroyed()) {
        UI.unlock(this);
      }
      return;
    }
    if (callback != null) {
      callback.onInviteLinkChanged(newInviteLink);
    }
    if (!isDestroyed()) {
      inviteLink = newInviteLink;
      adapter.updateValuedSettingById(R.id.btn_inviteLink);
      flags &= ~FLAG_GETTING_LINK;
    }
  }

  @Override
  protected int getBackButton () {
    return BackHeaderButton.TYPE_BACK;
  }

  private void exportLink () {
    if ((flags & FLAG_GETTING_LINK) == 0) {
      flags |= FLAG_GETTING_LINK;
      tdlib.send(new TdApi.ReplacePrimaryChatInviteLink(chatId), (newInviteLink, error) -> runOnUiThread(() ->
        processInviteLink(newInviteLink, error)
      ));
    }
  }

  @Override
  public void unlock () {
    flags &= ~FLAG_GETTING_LINK;
  }

  @Override
  public void onClick (View v) {
    final int viewId = v.getId();
    if (viewId == R.id.btn_copyLink || viewId == R.id.btn_inviteLink) {
      if (inviteLink != null) {
        UI.copyText(inviteLink.inviteLink, R.string.CopiedLink);
      } else {
        UI.showToast(R.string.GeneratingLink, Toast.LENGTH_SHORT);
      }
    } else if (viewId == R.id.btn_revokeLink) {
      exportLink();
    } else if (viewId == R.id.btn_share) {
      if (inviteLink != null) {
        String url = inviteLink.inviteLink;
        String chatName = tdlib.chatTitle(chatId);

        String exportText = Lang.getString(tdlib.isChannel(chatId) ? R.string.ShareTextChannelLink : R.string.ShareTextChatLink, chatName, url);
        String text = Lang.getString(R.string.ShareTextLink, chatName, url);

        ShareController c = new ShareController(context, tdlib);
        c.setArguments(new ShareController.Args(text).setShare(exportText, null));
        c.show();
      } else {
        UI.showToast(R.string.GeneratingLink, Toast.LENGTH_SHORT);
      }
    }
  }

  public static class Arguments {
    long chatId;
    TdApi.ChatInviteLink inviteLink;

    public Arguments (long chatId, TdApi.ChatInviteLink inviteLink) {
      this.chatId = chatId;
      this.inviteLink = inviteLink;
    }
  }

  public interface Callback {
    void onInviteLinkChanged (TdApi.ChatInviteLink newInviteLink);
  }
}
