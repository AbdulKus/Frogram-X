package org.thunderdog.challegram.component.chat;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.attach.CustomItemAnimator;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.DoubleTextWrapper;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.widget.ChatGlassDrawable;
import org.thunderdog.challegram.widget.GlassAdaptiveForeground;
import org.thunderdog.challegram.widget.GlassDialogStyle;
import org.thunderdog.challegram.widget.GlassMenuStyle;
import org.thunderdog.challegram.widget.GlassStyle;
import me.vkryl.core.ColorUtils;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibCache;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeInvalidateListener;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.ui.ListItem;
import org.thunderdog.challegram.ui.MessagesController;
import org.thunderdog.challegram.ui.SettingsAdapter;
import org.thunderdog.challegram.v.CustomRecyclerView;
import org.thunderdog.challegram.widget.CheckBoxView;
import org.thunderdog.challegram.widget.EmptySmartView;
import org.thunderdog.challegram.widget.NoScrollTextView;
import org.thunderdog.challegram.widget.SmallChatView;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ArrayUtils;
import me.vkryl.core.StringUtils;
import me.vkryl.core.lambda.CancellableRunnable;
import tgx.td.Td;

public class ChatSearchMembersView extends FrameLayout implements TdlibCache.BasicGroupDataChangeListener, ThemeInvalidateListener {
  private final MessagesController controller;
  private final FrameLayout menu;
  private final View footerDivider;
  private final TextView[] footerButtons = new TextView[2];
  private final GlassAdaptiveForeground adaptiveForeground = new GlassAdaptiveForeground();
  private final @Nullable ChatGlassDrawable menuGlass;
  private final CustomRecyclerView usersRecyclerView;
  private final SettingsAdapter adapter;
  private final Tdlib tdlib;
  private long chatId;
  private Delegate delegate;

  private boolean isLoading;
  private @Nullable String currentQuery;
  private CancellableRunnable searchTask;

  private final ChatMembersSearcher membersSearcher;
  private boolean canLoadMore;
  private boolean useGlobalSearch;
  private ArrayList<DoubleTextWrapper> foundUsers;
  private ArrayList<ListItem> reuse = new ArrayList<>();


  public ChatSearchMembersView (@NonNull Context context, MessagesController controller) {
    super(context);
    this.controller = controller;
    this.chatId = controller.getChatId();
    this.tdlib = controller.tdlib();

    this.membersSearcher = new ChatMembersSearcher(tdlib);

    setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    setOnClickListener(v -> {
      if (delegate != null) delegate.onClose();
    });
    menu = new FrameLayout(context) {
      @Override protected void onMeasure (int widthSpec, int heightSpec) {
        int width = Math.min(MeasureSpec.getSize(widthSpec), Screen.dp(320f));
        int height = Math.min(MeasureSpec.getSize(heightSpec), Screen.dp(356f));
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
          MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
      }
    };
    menu.setClickable(true);
    int pad = Screen.dp(GlassMenuStyle.PADDING_DP);
    menu.setPadding(pad, pad, pad, pad);
    menuGlass = controller.createMenuGlassSurface(menu);
    if (menuGlass != null) {
      menuGlass.setAdaptiveForegroundListener(drawable ->
        adaptiveForeground.apply(drawable, footerButtons[0], footerButtons[1]));
      menu.setBackground(menuGlass);
    }
    GlassDialogStyle.clipRoundRect(menu, GlassMenuStyle.RADIUS_DP);
    addView(menu, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START));
    adapter = new SettingsAdapter(controller, this::onClickUserItem, controller) {
      @Override
      protected void modifyChatView (ListItem item, SmallChatView chatView, @Nullable CheckBoxView checkBox, boolean isUpdate) {
        if (item.getViewType() == ListItem.TYPE_CHAT_SMALL) {
          TdApi.MessageSender sender = chatView.getSenderId();
          boolean selected = Td.getSenderId(sender) == Td.getSenderId(selectedSender);
          chatView.setCheckboxIconVisible(selected);
          chatView.setBackground(GlassMenuStyle.rowBackground(selected));
        }
      }
    };
    adapter.setNoEmptyProgress();

    CustomItemAnimator itemAnimator = new CustomItemAnimator(null, 180L);
    usersRecyclerView = (CustomRecyclerView) Views.inflate(context, R.layout.recycler_custom, this);
    usersRecyclerView.setBackground(null);
    usersRecyclerView.setLayoutManager(new LinearLayoutManager(context, RecyclerView.VERTICAL, false));
    usersRecyclerView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP, 0, 0, 0, Screen.dp(50)));
    usersRecyclerView.setAdapter(adapter);
    usersRecyclerView.setItemAnimator(itemAnimator);
    usersRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrolled (@NonNull RecyclerView recyclerView, int dx, int dy) {
        loadMoreIfNeeded();
        List<ListItem> items = adapter.getItems();
        if (items.size() == 1 && items.get(0).getViewType() == ListItem.TYPE_SMART_EMPTY) {
          View view = recyclerView.getLayoutManager().findViewByPosition(0);
          if (view != null) {
            view.invalidate();
          }
        }
      }
    });
    usersRecyclerView.setMinimumHeight(Screen.dp(56f));
    Views.setScrollBarPosition(usersRecyclerView);
    menu.addView(usersRecyclerView);

    footerDivider = new View(context);
    footerDivider.setBackgroundColor(ColorUtils.alphaColor(.10f, Theme.getColor(ColorId.glassText)));
    LayoutParams dividerParams = new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, Screen.dp(.75f)), Gravity.BOTTOM);
    dividerParams.leftMargin = dividerParams.rightMargin = Screen.dp(10f);
    dividerParams.bottomMargin = Screen.dp(49f);
    menu.addView(footerDivider, dividerParams);

    android.widget.LinearLayout footer = new android.widget.LinearLayout(context);
    menu.addView(footer, new LayoutParams(LayoutParams.MATCH_PARENT, Screen.dp(44f), Gravity.BOTTOM));
    for (int i = 0; i < 2; i++) {
      TextView button = new NoScrollTextView(context);
      int colorId = i == 0 ? ColorId.glassText : ColorId.glassActive;
      button.setTextColor(i == 0 ? Theme.getColor(colorId) : GlassDialogStyle.actionColor(ThemeManager.instance().currentTheme(false)));
      if (i == 0) controller.addThemeTextColorListener(button, colorId);
      button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
      // Avoid setSingleLine(true), which can create a VERY_WIDE layout that centers text offscreen.
      button.setMaxLines(1);
      button.setHorizontallyScrolling(false);
      button.setEllipsize(android.text.TextUtils.TruncateAt.END);
      button.setPadding(Screen.dp(8f), 0, Screen.dp(8f), 0);
      button.setOnClickListener(this::onClickControlButtons);
      button.setBackground(GlassMenuStyle.rowBackground(false));
      button.setGravity(Gravity.CENTER);
      button.setId(i == 0 ? R.id.btn_cancel : R.id.btn_clear);
      button.setText(Lang.getString(i == 0 ? R.string.Cancel : R.string.Clear));
      Views.updateMediumTypeface(button, button.getText());
      android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
      if (i == 1) lp.setMarginStart(Screen.dp(4f));
      footer.addView(button, lp);
      footerButtons[i] = button;
    }
    controller.addThemeInvalidateListener(this);
  }

  @Override
  public void onThemeInvalidate (boolean isTempUpdate) {
    adaptiveForeground.resetTargets();
    footerDivider.setBackgroundColor(ColorUtils.alphaColor(.10f, Theme.getColor(ColorId.glassText)));
    for (int i = 0; i < footerButtons.length; i++) {
      TextView button = footerButtons[i];
      if (button != null) {
        button.setBackground(GlassMenuStyle.rowBackground(false));
        if (i == 1) button.setTextColor(GlassDialogStyle.actionColor(ThemeManager.instance().currentTheme(false)));
      }
    }
    if (menuGlass != null) {
      menuGlass.invalidateBackdrop();
      menuGlass.invalidateForeground();
    }
    invalidate();
  }

  public void setMenuInsets (int top, int bottom) {
    int side = Screen.dp(GlassStyle.SIDE_DP);
    setPadding(side, top + side, side, bottom + Screen.dp(GlassMenuStyle.GAP_DP));
  }

  public void setReveal (float factor) {
    menu.setAlpha(factor);
    menu.setTranslationY(Screen.dp(12f) * (1f - factor));
    menu.setPivotX(Screen.dp(72f));
    menu.setPivotY(menu.getHeight());
    menu.setScaleX(.94f + .06f * factor);
    menu.setScaleY(.94f + .06f * factor);
  }

  public void setDelegate (Delegate delegate) {
    this.delegate = delegate;
  }

  public void setMessageSender (TdApi.MessageSender sender) {
    setMessageSender(sender, true);
  }

  public void search (String query) {
    if (!StringUtils.equalsOrBothEmpty(currentQuery, query)) {
      loadMembers(query, true);
    }
  }

  public void prepare () {
    reset();
    loadMembers("", true);
  }

  public void dismiss () {
    reset();
  }

  private void onResult (ChatMembersSearcher.Result result) {
    final boolean canLoadMore = result.canLoadMore;
    final TdApi.Object object = result.result;
    final int usedFilter = result.type;
    UI.post(() -> {
      this.useGlobalSearch = usedFilter == ChatMembersSearcher.FILTER_TYPE_GLOBAL_LOCAL || usedFilter == ChatMembersSearcher.FILTER_TYPE_GLOBAL_GLOBAL;
      this.canLoadMore = canLoadMore;
      this.isLoading = false;
      processData(object);
    });
  }

  private void loadMembers (final String query, boolean isStart) {
    if (tdlib.isChannel(chatId)) return;

    TdApi.Supergroup supergroup = tdlib.chatToSupergroup(chatId);
    if (supergroup != null && !TD.canAccessMembers(supergroup)) {
      return;
    }

    boolean queryWasChanged = !StringUtils.equalsOrBothEmpty(query, currentQuery);
    if (this.isLoading && !queryWasChanged) {
      return;
    }

    this.currentQuery = query;
    this.isLoading = true;

    if (searchTask != null) {
      searchTask.cancel();
      searchTask = null;
    }

    if (queryWasChanged) {
      this.foundUsers = null;
      this.useGlobalSearch = false;
      this.canLoadMore = false;
      buildCells();
    }

    if (isStart || queryWasChanged) {
      searchTask = new CancellableRunnable() {
        @Override
        public void act () {
          membersSearcher.search(chatId, query, ChatSearchMembersView.this::onResult);
        }
      };
      searchTask.removeOnCancel(UI.getAppHandler());
      UI.post(searchTask, 300L);
    } else {
      membersSearcher.next(this::onResult);
    }
  }

  private void processData (final TdApi.Object object) {
    final ArrayList<DoubleTextWrapper> items;
    switch (object.getConstructor()) {
      case TdApi.Chats.CONSTRUCTOR: {
        long[] chatIds = ((TdApi.Chats) object).chatIds;
        items = new ArrayList<>(chatIds.length);
        for (long chatId : chatIds) {
          DoubleTextWrapper parsedItem;
          if (tdlib.isUserChat(chatId)) {
            parsedItem = parseObject(tdlib.chatUser(chatId));
          } else {
            parsedItem = parseObject(tdlib.chat(chatId));
          }
          if (parsedItem != null) {
            items.add(parsedItem);
          }
        }
        break;
      }
      case TdApi.Users.CONSTRUCTOR: {
        long[] userIds = ((TdApi.Users) object).userIds;
        ArrayList<TdApi.User> users = tdlib.cache().users(userIds);
        items = new ArrayList<>(users.size());
        for (TdApi.User user : users) {
          DoubleTextWrapper parsedItem = parseObject(user);
          if (parsedItem != null) {
            items.add(parsedItem);
          }
        }
        break;
      }
      case TdApi.ChatMembers.CONSTRUCTOR: {
        TdApi.ChatMembers members = (TdApi.ChatMembers) object;
        items = new ArrayList<>(members.members.length);
        for (TdApi.ChatMember member : members.members) {
          DoubleTextWrapper parsedItem = parseObject(member);
          if (parsedItem != null) {
            items.add(parsedItem);
          }
        }
        break;
      }
      case TdApi.Error.CONSTRUCTOR: {
        UI.showError(object);
        items = new ArrayList<>(0);
        break;
      }
      default: {
        throw new UnsupportedOperationException(object.toString());
      }
    }

    if (controller.isDestroyed()) return;

    final boolean isFirstResult = foundUsers == null;

    if (foundUsers == null) {
      foundUsers = new ArrayList<>();
      TdApi.Chat chat = tdlib.chat(chatId);
      if (chat != null && tdlib.isSupergroup(chatId) && StringUtils.isEmpty(currentQuery)) {
        items.add(0, new DoubleTextWrapper(tdlib, chat));
      }
    }

    addItems(items, isFirstResult);
    bringMemberToTop(selectedSender);
    loadMoreIfNeeded();
  }

  private void buildCells () {
    ArrayList<ListItem> items = new ArrayList<>();
    if (foundUsers != null && foundUsers.isEmpty()) {
      if (adapter.getItems().size() == 1 && adapter.getItems().get(0).getViewType() == ListItem.TYPE_SMART_EMPTY) {
        return;
      }
      setOverScrollMode(View.OVER_SCROLL_NEVER);
      items.add(new ListItem(ListItem.TYPE_SMART_EMPTY).setIntValue(EmptySmartView.MODE_EMPTY_MEMBERS).setBoolValue(tdlib.isChannel(chatId)));
    } else if (foundUsers == null) {
      setOverScrollMode(View.OVER_SCROLL_NEVER);
      if (adapter.getItems().size() == 1 && adapter.getItems().get(0).getViewType() == ListItem.TYPE_SMART_PROGRESS) {
        return;
      }
      items.add(new ListItem(ListItem.TYPE_SMART_PROGRESS));
    } else {
      addItems(reuse, foundUsers, 0, items, null);
    }

    adapter.setItems(items, false);
  }

  private void addItems (ArrayList<DoubleTextWrapper> newData, boolean reset) {
    ArrayList<DoubleTextWrapper> target = foundUsers;

    if (target == null || target.isEmpty() || reset) {
      foundUsers = newData;
      buildCells();
    } else if (!newData.isEmpty()) {
      int startIndex = target.size();
      target.addAll(newData);
      addItems(reuse, target, startIndex, adapter.getItems(), adapter);
    }
  }

  private void addItems (List<ListItem> reuse, ArrayList<DoubleTextWrapper> dateItems, int offset, List<ListItem> out, @Nullable SettingsAdapter adapter) {
    if (dateItems.isEmpty()) {
      return;
    }

    final int currentEndIndex = out.size();
    reuse.clear();
    ArrayUtils.ensureCapacity(reuse, dateItems.size());

    final int size = dateItems.size();
    for (int i = offset; i < size; i++) {
      DoubleTextWrapper item = dateItems.get(i);
      if (offset == 0 && i == 0) {
        if (useGlobalSearch) {
          reuse.add(new ListItem(ListItem.TYPE_HEADER, 0, 0, Lang.getString(R.string.Global), false));
        }
      }
      reuse.add(new ListItem(ListItem.TYPE_CHAT_SMALL).setData(item).setLongId(Td.getSenderId(item.getSenderId())));
    }

    if (offset == 0) {
      // reuse.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
      // reuse.add(new ListItem(ListItem.TYPE_LIST_INFO_VIEW, R.id.search_counter).setIntValue(-1));
      out.addAll(reuse);
      if (adapter != null) {
        adapter.notifyItemRangeInserted(currentEndIndex, reuse.size());
      }
    } else {
      out.addAll(currentEndIndex /*- 2*/, reuse);
      if (adapter != null) {
        adapter.notifyItemRangeInserted(currentEndIndex /*- 2*/, reuse.size());
      }
    }

  }










  /////////////////////////////////////////////////////////

  private void reset () {
    isLoading = false;
    selectedSender = null;
    currentQuery = null;
    searchTask = null;
    reuse = new ArrayList<>();
    chatId = controller.getChatId();
    adapter.replaceItems(new ArrayList<>());
    foundUsers = null;
    useGlobalSearch = false;
    canLoadMore = false;
    isLoading = false;
    membersSearcher.reset();
  }

  private void loadMoreIfNeeded () {
    if ( canLoadMore && !isLoading ) {
      LinearLayoutManager manager = (LinearLayoutManager) usersRecyclerView.getLayoutManager();
      int lastVisibleItemPosition = manager.findLastVisibleItemPosition();
      if (lastVisibleItemPosition != -1 && lastVisibleItemPosition + 6 >= adapter.getItems().size()) {
        loadMembers(currentQuery, false);
      }
    }
  }



  private static int indexOfMember (ArrayList<DoubleTextWrapper> array, TdApi.MessageSender memberId) {
    if (array == null || array.isEmpty()) {
      return -1;
    }
    int i = 0;
    for (DoubleTextWrapper wrapper : array) {
      if (Td.equalsTo(wrapper.getSenderId(), memberId)) {
        return i;
      }
      i++;
    }
    return -1;
  }

  private void bringMemberToTop (TdApi.MessageSender memberId) {
    bringMemberToTop(foundUsers, memberId);
  }

  private void bringMemberToTop (ArrayList<DoubleTextWrapper> array, TdApi.MessageSender memberId) {
    if (array == null || memberId == null)
      return;
    int fromIndex = indexOfMember(array, memberId);
    int newIndex = 0;
    if (!array.isEmpty() && tdlib.isSelfUserId(array.get(0).getUserId())) {
      newIndex++;
    }
    if (fromIndex != -1 && fromIndex > newIndex) {
      DoubleTextWrapper wrapper = array.remove(fromIndex);
      array.add(newIndex, wrapper);
      int fromAdapter = adapter.indexOfViewByLongId(Td.getSenderId(memberId));
      int toAdapter = adapter.indexOfViewByLongId(Td.getSenderId(array.get(newIndex == 0 ? 1 : 0).getSenderId()));
      if (newIndex > 0 && toAdapter != -1) toAdapter++;
      if (fromAdapter != -1 && toAdapter != -1 && fromAdapter != toAdapter && toAdapter < adapter.getItems().size()) {
        ListItem contentItem = adapter.getItems().remove(fromAdapter);
        if (toAdapter > fromAdapter) toAdapter--;
        adapter.getItems().add(toAdapter, contentItem);
        adapter.notifyItemMoved(fromAdapter, toAdapter);
      }
    }
  }



  /////////////////////////////////////////////////////////////

  private int getHeaderItemCount () {
    int i = adapter.indexOfViewById(R.id.shadowTop);
    return i != -1 ? i + 1 : 0;
  }

  private DoubleTextWrapper parseObject (TdApi.Object object) {
    if (object == null) return null;

    switch (object.getConstructor()) {
      case TdApi.Chat.CONSTRUCTOR: {
        return new DoubleTextWrapper(tdlib, (TdApi.Chat) object);
      }
      case TdApi.ChatMember.CONSTRUCTOR: {
        return DoubleTextWrapper.valueOf(tdlib, (TdApi.ChatMember) object, false, true);
      }
      case TdApi.User.CONSTRUCTOR: {
        return new DoubleTextWrapper(tdlib, ((TdApi.User) object).id, true, DoubleTextWrapper.SubtitleOption.SHOW_ACCESS_TO_MESSAGE_PRIVACY);
      }
    }
    return null;
  }

  private TdApi.MessageSender selectedSender = null;

  private boolean setMessageSender (TdApi.MessageSender sender, boolean force) {
    final TdApi.MessageSender oldSenderId = selectedSender;
    final TdApi.MessageSender newSenderId = (Td.getSenderId(sender) == Td.getSenderId(oldSenderId) && !force) ? null : sender;

    if (Td.getSenderId(oldSenderId) == Td.getSenderId(newSenderId)) return false;

    selectedSender = newSenderId;

    final int oldSenderPosition = oldSenderId != null ? adapter.indexOfViewByLongId(Td.getSenderId(oldSenderId)) : -1;
    final int newSenderPosition = newSenderId != null ? adapter.indexOfViewByLongId(Td.getSenderId(newSenderId)) : -1;
    if (oldSenderPosition != -1) {
      adapter.notifyItemChanged(oldSenderPosition);
    }
    if (newSenderPosition != -1) {
      adapter.notifyItemChanged(newSenderPosition);
    }

    if (newSenderId != null) {
      usersRecyclerView.scrollToPosition(0);
      bringMemberToTop(newSenderId);
    }

    if (delegate != null && !force) {
      delegate.onSetMessageSender(newSenderId);
    }

    return true;
  }

  private void onClickControlButtons (View v) {
    final int viewId = v.getId();
    if (viewId == R.id.btn_cancel) {
      if (delegate != null) {
        delegate.onClose();
      }
    } else if (viewId == R.id.btn_clear) {
      if (!setMessageSender(null, false)) {
        if (delegate != null) {
          delegate.onClose();
        }
      }
    }
  }

  private void onClickUserItem (View v) {
    if (v instanceof SmallChatView) {
      SmallChatView chatView = (SmallChatView) v;
      TdApi.MessageSender sender = chatView.getSenderId();
      setMessageSender(sender, false);
    }
  }

  public interface Delegate {
    void onSetMessageSender (@Nullable TdApi.MessageSender sender);
    void onClose ();
  }
}
