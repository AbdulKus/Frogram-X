/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.widget;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.config.Config;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;

import java.util.concurrent.TimeUnit;

import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.lambda.Destroyable;

/** Compact pinned-channel card row aligned with the 64dp profile text column. */
public final class PersonalChannelView extends FrameLayoutFix implements Destroyable {
  public static final int HEIGHT_DP = 62;

  private final AvatarView avatarView;
  private final TextView titleView;
  private final TextView dateView;
  private final TextView subtitleView;

  private @Nullable Tdlib tdlib;
  private long chatId;
  private int bindGeneration;

  public PersonalChannelView (Context context) {
    super(context);
    setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(HEIGHT_DP)));
    setLayoutDirection(Lang.rtl() ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
    Views.setClickable(this);

    avatarView = new AvatarView(context);
    LayoutParams avatarParams = newParams(Screen.dp(38f), Screen.dp(38f), Gravity.CENTER_VERTICAL | Lang.gravity());
    avatarParams.setMarginStart(Screen.dp(14f));
    addView(avatarView, avatarParams);

    LinearLayout column = new LinearLayout(context);
    column.setOrientation(LinearLayout.VERTICAL);
    column.setGravity(Gravity.CENTER_VERTICAL);
    LayoutParams colParams = newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_VERTICAL);
    colParams.setMarginStart(Screen.dp(64f));
    colParams.setMarginEnd(Screen.dp(20f));
    addView(column, colParams);

    LinearLayout topRow = new LinearLayout(context);
    topRow.setOrientation(LinearLayout.HORIZONTAL);
    topRow.setGravity(Gravity.CENTER_VERTICAL);
    column.addView(topRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    titleView = new TextView(context);
    titleView.setTypeface(Fonts.getRobotoMedium());
    titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
    titleView.setSingleLine(true);
    titleView.setEllipsize(TextUtils.TruncateAt.END);
    titleView.setIncludeFontPadding(false);
    titleView.setGravity(Lang.gravity());
    topRow.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    dateView = new TextView(context);
    dateView.setTypeface(Fonts.getRobotoRegular());
    dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
    dateView.setSingleLine(true);
    dateView.setIncludeFontPadding(false);
    LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    dateParams.setMarginStart(Screen.dp(8f));
    topRow.addView(dateView, dateParams);

    subtitleView = new TextView(context);
    subtitleView.setTypeface(Fonts.getRobotoRegular());
    subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
    subtitleView.setSingleLine(true);
    subtitleView.setEllipsize(TextUtils.TruncateAt.END);
    subtitleView.setIncludeFontPadding(false);
    subtitleView.setGravity(Lang.gravity());
    LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    subParams.topMargin = Screen.dp(3f);
    column.addView(subtitleView, subParams);

    applyThemeColors();
  }

  public void applyThemeColors () {
    titleView.setTextColor(Theme.getColor(ColorId.text));
    dateView.setTextColor(Theme.getColor(ColorId.textLight));
    subtitleView.setTextColor(Theme.getColor(ColorId.textLight));
    invalidate();
  }

  public void setChat (@Nullable Tdlib tdlib, long chatId) {
    this.tdlib = tdlib;
    this.chatId = chatId;
    final int generation = ++bindGeneration;
    applyThemeColors();
    if (tdlib == null || chatId == 0) {
      avatarView.setChat(tdlib, null);
      titleView.setText(Lang.getString(R.string.FrogramPersonalChannel));
      dateView.setText("");
      subtitleView.setText("");
      return;
    }

    TdApi.Chat cached = tdlib.chat(chatId);
    if (cached != null) {
      bindChat(tdlib, cached, generation);
    } else {
      avatarView.setChat(tdlib, null);
      titleView.setText(Lang.getString(R.string.LoadingInformation));
      dateView.setText("");
      subtitleView.setText("");
      tdlib.client().send(new TdApi.GetChat(chatId), response -> {
        if (response instanceof TdApi.Chat) {
          UI.post(() -> {
            if (generation == bindGeneration && this.chatId == chatId) {
              bindChat(tdlib, (TdApi.Chat) response, generation);
            }
          });
        }
      });
    }
  }

  private void bindChat (Tdlib tdlib, TdApi.Chat chat, int generation) {
    avatarView.setChat(tdlib, chat);
    titleView.setText(chat.title);
    int lastDate = chat.lastMessage != null ? chat.lastMessage.date : 0;
    dateView.setText(lastDate > 0 ? Lang.timeOrDateShort(lastDate, TimeUnit.SECONDS) : "");
    dateView.setVisibility(lastDate > 0 ? VISIBLE : GONE);

    int memberCount = tdlib.chatMemberCount(chat.id);
    if (memberCount > 0) {
      subtitleView.setText(Lang.plural(TD.isChannel(chat.type) ? Config.CHANNEL_MEMBER_STRING : R.string.xMembers, memberCount));
    } else {
      subtitleView.setText(Lang.getString(R.string.Channel));
      if (chat.type instanceof TdApi.ChatTypeSupergroup) {
        long supergroupId = ((TdApi.ChatTypeSupergroup) chat.type).supergroupId;
        tdlib.cache().supergroupFull(supergroupId, full -> {
          if (full != null && full.memberCount > 0) {
            UI.post(() -> {
              if (generation == bindGeneration && this.chatId == chat.id) {
                subtitleView.setText(Lang.plural(TD.isChannel(chat.type) ? Config.CHANNEL_MEMBER_STRING : R.string.xMembers, full.memberCount));
              }
            });
          }
        });
      }
    }
  }

  @Override
  public void invalidate () {
    if (titleView != null) {
      titleView.setTextColor(Theme.getColor(ColorId.text));
      dateView.setTextColor(Theme.getColor(ColorId.textLight));
      subtitleView.setTextColor(Theme.getColor(ColorId.textLight));
    }
    super.invalidate();
  }

  @Override
  public void performDestroy () {
    bindGeneration++;
    avatarView.performDestroy();
  }
}
