package org.thunderdog.challegram.widget;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.thunderdog.challegram.component.base.SettingView;
import org.thunderdog.challegram.FillingDrawable;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.ui.ListItem;
import org.thunderdog.challegram.ui.SettingsAdapter;
import org.thunderdog.challegram.v.CustomRecyclerView;

/** Opt-in page styling: sheet/dialog adapters and chat lists keep their own layout. */
public final class SettingsCards extends RecyclerView.ItemDecoration {
  private final SettingsAdapter adapter;
  private final Path clip = new Path();
  private final RectF bounds = new RectF();
  private final float[] radii = new float[8];
  private final SettingsCardSurface surface = new SettingsCardSurface();
  private View animatingGroupHeader;
  private float animatingGroupBottom;
  private final RectF animatingGroupRect = new RectF();
  private final java.util.WeakHashMap<View, Rect> cachedOffsets = new java.util.WeakHashMap<>();

  public void setAnimatingGroup (View header, float bottom) {
    this.animatingGroupHeader = header;
    this.animatingGroupBottom = bottom;
  }

  public void clearAnimatingGroup () {
    this.animatingGroupHeader = null;
    this.animatingGroupBottom = 0f;
  }

  private SettingsCards (SettingsAdapter adapter) { this.adapter = adapter; }

  public static void install (View view) { install(view, null); }

  public static void install (View view, ViewController<?> themeProvider) {
    if (view instanceof CustomRecyclerView) {
      CustomRecyclerView list = (CustomRecyclerView) view;
      if (list.getLayoutManager() instanceof LinearLayoutManager &&
          ((LinearLayoutManager) list.getLayoutManager()).getOrientation() == RecyclerView.VERTICAL) {
        list.enableSettingsCards();
        // Row invalidation alone does not redraw the list's decoration display list.
        if (themeProvider != null && list.getSettingsCards() == null) themeProvider.addThemeInvalidateListener(list);
      }
      if (list.getAdapter() instanceof SettingsAdapter && list.getLayoutManager() instanceof LinearLayoutManager &&
          ((LinearLayoutManager) list.getLayoutManager()).getOrientation() == RecyclerView.VERTICAL && list.getSettingsCards() == null) {
        SettingsAdapter adapter = (SettingsAdapter) list.getAdapter();
        boolean topClearance = list.hasSettingsCardTopClearance();
        adapter.setCardStyle();
        adapter.setCardTopClearance(topClearance);
        SettingsCards cards = new SettingsCards(adapter);
        list.setSettingsCards(cards);
        list.addItemDecoration(cards);
        if (topClearance && (adapter.getItems().isEmpty() || adapter.getItemViewType(0) != ListItem.TYPE_EMPTY_OFFSET) && list.getPaddingTop() < Screen.dp(GlassStyle.PAGE_CLEARANCE_DP)) {
          list.setPadding(list.getPaddingLeft(), Screen.dp(GlassStyle.PAGE_CLEARANCE_DP), list.getPaddingRight(), list.getPaddingBottom());
        }
        for (int i = 0; i < list.getChildCount(); i++) {
          View child = list.getChildAt(i);
          int position = list.getChildAdapterPosition(child);
          if (position >= 0 && position < adapter.getItemCount()) applyRow(adapter, child, position, adapter.getItemViewType(position), topClearance);
        }
      }
      return; // Nested carousels manage their own cards and widths.
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) install(group.getChildAt(i), themeProvider);
    }
  }

  public static boolean isRow (int type) {
    if (type <= ListItem.TYPE_CUSTOM || type == ListItem.TYPE_CUSTOM_SINGLE) return true;
    switch (type) {
      case ListItem.TYPE_SETTING:
      case ListItem.TYPE_VALUED_SETTING:
      case ListItem.TYPE_INFO_SETTING:
      case ListItem.TYPE_INFO_MULTILINE:
      case ListItem.TYPE_VALUED_SETTING_RED_STUPID:
      case ListItem.TYPE_RADIO_SETTING:
      case ListItem.TYPE_RADIO_SETTING_WITH_NEGATIVE_STATE:
      case ListItem.TYPE_CHECKBOX_OPTION:
      case ListItem.TYPE_CHECKBOX_OPTION_REVERSE:
      case ListItem.TYPE_CHECKBOX_OPTION_WITH_AVATAR:
      case ListItem.TYPE_CHECKBOX_OPTION_DOUBLE_LINE:
      case ListItem.TYPE_CHECKBOX_OPTION_MULTILINE:
      case ListItem.TYPE_RADIO_OPTION:
      case ListItem.TYPE_RADIO_OPTION_LEFT:
      case ListItem.TYPE_RADIO_OPTION_WITH_AVATAR:
      case ListItem.TYPE_VALUED_SETTING_WITH_RADIO:
      case ListItem.TYPE_VALUED_SETTING_COMPACT:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_COLOR:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_RADIO:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_RADIO_2:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_CHECKBOX:
      case ListItem.TYPE_SLIDER:
      case ListItem.TYPE_SLIDER_BRIGHTNESS:
      case ListItem.TYPE_EDITTEXT:
      case ListItem.TYPE_EDITTEXT_COUNTERED:
      case ListItem.TYPE_EDITTEXT_NO_PADDING:
      case ListItem.TYPE_EDITTEXT_NO_PADDING_REUSABLE:
      case ListItem.TYPE_EDITTEXT_REUSABLE:
      case ListItem.TYPE_EDITTEXT_WITH_PHOTO:
      case ListItem.TYPE_EDITTEXT_CHANNEL_DESCRIPTION:
      case ListItem.TYPE_SESSION:
      case ListItem.TYPE_SESSION_WITH_AVATAR:
      case ListItem.TYPE_USER:
      case ListItem.TYPE_USER_SMALL:
      case ListItem.TYPE_CHAT_BETTER:
      case ListItem.TYPE_CHAT_SMALL:
      case ListItem.TYPE_CHAT_SMALL_SELECTABLE:
      case ListItem.TYPE_PERSONAL_CHANNEL:
      case ListItem.TYPE_STICKER_SET:
      case ListItem.TYPE_ARCHIVED_STICKER_SET:
      case ListItem.TYPE_BUTTON:
      case ListItem.TYPE_REACTION_CHECKBOX:
      case ListItem.TYPE_COLOR_PICKER:
      case ListItem.TYPE_COUNTRY:
      case ListItem.TYPE_DRAWER_ITEM_WITH_AVATAR:
        return true;
    }
    return false;
  }

  public static boolean isSeparator (int type) { return type == ListItem.TYPE_SEPARATOR || type == ListItem.TYPE_SEPARATOR_FULL; }

  /** Fixed SettingView heights only; editors, sliders and sessions keep their own measurements. */
  public static int fixedHeight (int type) {
    switch (type) {
      case ListItem.TYPE_CHAT_SMALL:
      case ListItem.TYPE_CHAT_SMALL_SELECTABLE:
        return Screen.dp(62f);
      case ListItem.TYPE_PERSONAL_CHANNEL:
        return Screen.dp(PersonalChannelView.HEIGHT_DP);
      case ListItem.TYPE_VALUED_SETTING:
      case ListItem.TYPE_INFO_SETTING:
      case ListItem.TYPE_VALUED_SETTING_WITH_RADIO:
      case ListItem.TYPE_CHECKBOX_OPTION_DOUBLE_LINE:
      case ListItem.TYPE_VALUED_SETTING_COMPACT:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_COLOR:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_RADIO:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_RADIO_2:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER:
      case ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_CHECKBOX:
        return Screen.dp(68f);
      case ListItem.TYPE_SETTING:
      case ListItem.TYPE_RADIO_SETTING:
      case ListItem.TYPE_RADIO_SETTING_WITH_NEGATIVE_STATE:
      case ListItem.TYPE_CHECKBOX_OPTION:
      case ListItem.TYPE_CHECKBOX_OPTION_REVERSE:
      case ListItem.TYPE_CHECKBOX_OPTION_WITH_AVATAR:
      case ListItem.TYPE_CHECKBOX_OPTION_MULTILINE:
      case ListItem.TYPE_RADIO_OPTION:
      case ListItem.TYPE_RADIO_OPTION_LEFT:
      case ListItem.TYPE_RADIO_OPTION_WITH_AVATAR:
      case ListItem.TYPE_DRAWER_ITEM_WITH_AVATAR:
        return Screen.dp(56f);
    }
    return -1;
  }
  private boolean rowAt (int position) { return position >= 0 && position < adapter.getItemCount() && isRow(adapter.getItemViewType(position)); }
  private boolean partAt (int position) {
    return position >= 0 && position < adapter.getItemCount() &&
      (rowAt(position) || isSeparator(adapter.getItemViewType(position)) && (rowAt(position - 1) || rowAt(position + 1)));
  }

  private static boolean isCollapsibleTopSpacer (int type) {
    switch (type) {
      case ListItem.TYPE_SHADOW_TOP:
      case ListItem.TYPE_SHADOW_BOTTOM:
      case ListItem.TYPE_EMPTY_OFFSET_SMALL:
      case ListItem.TYPE_EMPTY_OFFSET_NO_HEAD:
      case ListItem.TYPE_DRAWER_EMPTY:
        return true;
    }
    return false;
  }

  private static boolean isLeadingItemOrSpacer (SettingsAdapter adapter, int position, boolean expectSpacer) {
    if (adapter == null || position < 0 || position >= adapter.getItemCount()) return false;
    for (int i = 0; i < position; i++) {
      int prevType = adapter.getItemViewType(i);
      if (prevType != ListItem.TYPE_EMPTY_OFFSET && !isCollapsibleTopSpacer(prevType)) return false;
    }
    return !expectSpacer || isCollapsibleTopSpacer(adapter.getItemViewType(position));
  }

  private static boolean isCardOffsetType (int type) {
    if (isRow(type) || isSeparator(type)) return true;
    switch (type) {
      case ListItem.TYPE_HEADER:
      case ListItem.TYPE_HEADER_PADDED:
      case ListItem.TYPE_HEADER_MULTILINE:
      case ListItem.TYPE_DESCRIPTION:
      case ListItem.TYPE_DESCRIPTION_SMALL:
      case ListItem.TYPE_DESCRIPTION_CENTERED:
        return true;
    }
    return false;
  }

  public static void applyRow (View view, int type) {
    applyRow(null, view, -1, type, false);
  }

  public static void applyRow (SettingsAdapter adapter, View view, int position, int type, boolean topClearance) {
    if (isCollapsibleTopSpacer(type)) {
      boolean collapse = topClearance && isLeadingItemOrSpacer(adapter, position, true);
      int height = collapse ? 0 : org.thunderdog.challegram.ui.SettingHolder.measureHeightForType(type);
      ViewGroup.LayoutParams lp = view.getLayoutParams();
      if (lp != null && lp.height != height) {
        lp.height = height;
        view.setLayoutParams(lp);
      }
      return;
    }
    if (type == ListItem.TYPE_HEADER_PADDED && view instanceof android.widget.TextView) {
      boolean collapseTopPad = topClearance && isLeadingItemOrSpacer(adapter, position, false);
      int targetPadTop = collapseTopPad ? 0 : Screen.dp(4f);
      if (view.getPaddingTop() != targetPadTop) {
        view.setPadding(view.getPaddingLeft(), targetPadTop, view.getPaddingRight(), view.getPaddingBottom());
      }
      int targetHeight = Screen.dp(32f) + targetPadTop;
      ViewGroup.LayoutParams lp = view.getLayoutParams();
      if (lp != null && lp.height != targetHeight) {
        lp.height = targetHeight;
        view.setLayoutParams(lp);
      }
      return;
    }
    if (type == ListItem.TYPE_EMPTY_OFFSET) { view.setBackground(null); return; }
    if (view instanceof SeparatorView) { ((SeparatorView) view).setCardStyle(); return; }
    if (!isRow(type)) return;
    if (view instanceof SmallChatView) ((SmallChatView) view).setCardStyle();
    if (type == ListItem.TYPE_CHAT_SMALL_SELECTABLE && view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      view.getLayoutParams().height = Screen.dp(68f);
      for (int i = 0; i < group.getChildCount(); i++) if (group.getChildAt(i) instanceof SmallChatView) ((SmallChatView) group.getChildAt(i)).setCardStyle();
    }
    if (view instanceof SettingView) {
      SettingView setting = (SettingView) view;
      setting.setProfileInformationStyle(true);
      setting.setIconColorId(ColorId.glassIcon);
      if (type == ListItem.TYPE_CHECKBOX_OPTION_WITH_AVATAR || type == ListItem.TYPE_RADIO_OPTION_WITH_AVATAR) {
        setting.forcePadding(Screen.dp(64f), setting.getForcedPaddingRight());
        for (int i = 0; i < setting.getChildCount(); i++) {
          View child = setting.getChildAt(i);
          if (child instanceof AvatarView) {
            me.vkryl.android.widget.FrameLayoutFix.LayoutParams p = (me.vkryl.android.widget.FrameLayoutFix.LayoutParams) child.getLayoutParams();
            p.width = p.height = Screen.dp(28f);
            p.gravity = android.view.Gravity.CENTER_VERTICAL | org.thunderdog.challegram.core.Lang.gravity();
            p.leftMargin = org.thunderdog.challegram.core.Lang.rtl() ? 0 : Screen.dp(18f);
            p.rightMargin = org.thunderdog.challegram.core.Lang.rtl() ? Screen.dp(18f) : 0;
            child.setLayoutParams(p);
          }
        }
      }
    }
    if (view instanceof org.thunderdog.challegram.component.RelativeSessionLayout) ((org.thunderdog.challegram.component.RelativeSessionLayout) view).setCardStyle();
    if (view instanceof ViewGroup && (type == ListItem.TYPE_EDITTEXT || type == ListItem.TYPE_EDITTEXT_COUNTERED ||
        type == ListItem.TYPE_EDITTEXT_NO_PADDING || type == ListItem.TYPE_EDITTEXT_NO_PADDING_REUSABLE || type == ListItem.TYPE_EDITTEXT_REUSABLE)) {
      view.setPadding(view.getPaddingLeft(), Screen.dp(8f), view.getPaddingRight(), Screen.dp(8f));
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) if (group.getChildAt(i) instanceof MaterialEditTextGroup) ((MaterialEditTextGroup) group.getChildAt(i)).setCompactCardStyle();
    }
    android.graphics.drawable.Drawable background = view.getBackground();
    if (!(background instanceof ProfileCardBackground) &&
        (background == null || background instanceof android.graphics.drawable.ColorDrawable ||
         background instanceof android.graphics.drawable.RippleDrawable || background instanceof FillingDrawable)) {
      view.setBackground(new ProfileCardBackground());
    }
  }

  private boolean reactionTile (int position) {
    return position >= 0 && position < adapter.getItemCount() && adapter.getItemViewType(position) == ListItem.TYPE_REACTION_CHECKBOX;
  }

  @Override public void getItemOffsets (@NonNull Rect out, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
    int position = parent.getChildAdapterPosition(view);
    if (position == RecyclerView.NO_POSITION) {
      Rect cached = cachedOffsets.get(view);
      if (cached != null) {
        out.set(cached);
        return;
      }
      RecyclerView.ViewHolder holder = parent.getChildViewHolder(view);
      if (holder != null && isCardOffsetType(holder.getItemViewType())) {
        out.left = out.right = Screen.dp(GlassStyle.SIDE_DP);
      }
      return;
    }
    if (reactionTile(position) && parent.getLayoutManager() instanceof androidx.recyclerview.widget.GridLayoutManager) {
      androidx.recyclerview.widget.GridLayoutManager grid = (androidx.recyclerview.widget.GridLayoutManager) parent.getLayoutManager();
      int count = grid.getSpanCount();
      int column = grid.getSpanSizeLookup().getSpanIndex(position, count);
      int gap = Screen.dp(GlassStyle.SIDE_DP);
      out.left = gap - column * gap / count;
      out.right = (column + 1) * gap / count;
      if (parent.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) { int left = out.left; out.left = out.right; out.right = left; }
      out.top = out.bottom = Screen.dp(4f);
    } else if (partAt(position)) {
      out.left = out.right = Screen.dp(GlassStyle.SIDE_DP);
    } else if (position < adapter.getItemCount()) {
      switch (adapter.getItemViewType(position)) {
        case ListItem.TYPE_HEADER:
        case ListItem.TYPE_HEADER_PADDED:
        case ListItem.TYPE_HEADER_MULTILINE:
        case ListItem.TYPE_DESCRIPTION:
        case ListItem.TYPE_DESCRIPTION_SMALL:
        case ListItem.TYPE_DESCRIPTION_CENTERED:
          out.left = out.right = Screen.dp(GlassStyle.SIDE_DP);
          break;
      }
    }
    Rect cached = cachedOffsets.get(view);
    if (cached == null) {
      cachedOffsets.put(view, new Rect(out));
    } else {
      cached.set(out);
    }
  }

  /** Called by both the screen renderer and software backdrop capture. */
  public boolean clipChild (Canvas canvas, View view, RecyclerView parent) {
    if (view.getHeight() <= 0) return false;
    int position = parent.getChildAdapterPosition(view);
    if (position < 0 || position >= adapter.getItemCount()) return true;
    int type = adapter.getItemViewType(position);
    if (type == ListItem.TYPE_SHADOW_TOP || type == ListItem.TYPE_SHADOW_BOTTOM || type == ListItem.TYPE_EMPTY_OFFSET) return false;
    if (!partAt(position)) return true;
    bounds.set(view.getX(), view.getY(), view.getX() + view.getWidth(), view.getY() + view.getHeight());
    // RecordingCanvas reports the list's original viewport, not the overflow
    // shown by HWUI below an unclipped ancestor. Let HWUI cull those child nodes.
    if (!canvas.isHardwareAccelerated() && canvas.quickReject(bounds, Canvas.EdgeType.AA)) return false;
    boolean roundTop = reactionTile(position) || !partAt(position - 1);
    boolean roundBottom = reactionTile(position) || !partAt(position + 1);
    if (!roundTop && !roundBottom) {
      canvas.clipRect(bounds);
    } else {
      float radius = Math.min(Screen.dp(GlassStyle.RADIUS_DP), view.getHeight() / 2f);
      java.util.Arrays.fill(radii, 0, 4, roundTop ? radius : 0);
      java.util.Arrays.fill(radii, 4, 8, roundBottom ? radius : 0);
      clip.reset();
      clip.addRoundRect(bounds, radii, Path.Direction.CW);
      canvas.clipPath(clip);
    }
    if (view instanceof SeparatorView) {
      SeparatorView separator = (SeparatorView) view;
      separator.setCardStyle();
      ListItem next = adapter.getItem(position + 1);
      boolean noStartGlyph = next == null || (next.getIconResource() == 0 && next.getViewType() != ListItem.TYPE_DRAWER_ITEM_WITH_AVATAR);
      separator.setOffsets(Screen.dp(type == ListItem.TYPE_SEPARATOR_FULL || noStartGlyph ? 16f : 64f), Screen.dp(20f));
    }
    return true;
  }

  private boolean isInSameGroup (int headerPosition, int position) {
    if (headerPosition < 0 || position <= headerPosition) return position == headerPosition;
    for (int i = headerPosition + 1; i <= position; i++) {
      if (!partAt(i)) return false;
    }
    return true;
  }

  private void drawSurfaces (Canvas canvas, RecyclerView parent, boolean foreground) {
    int animatedHeader = -1;
    if (animatingGroupHeader != null && animatingGroupHeader.getParent() == parent) {
      animatedHeader = parent.getChildAdapterPosition(animatingGroupHeader);
      if (animatedHeader >= 0) {
        float left = animatingGroupHeader.getX();
        float top = animatingGroupHeader.getY();
        float right = left + animatingGroupHeader.getWidth();
        float bottom = Math.max(top + animatingGroupHeader.getHeight(), animatingGroupBottom);
        animatingGroupRect.set(left, top, right, bottom);
        surface.drawGroup(canvas, animatingGroupRect, foreground);
      }
    }
    View first = null, last = null;
    int firstPosition = -1, lastPosition = -1;
    for (int i = 0; i <= parent.getChildCount(); i++) {
      View row = i < parent.getChildCount() ? parent.getChildAt(i) : null;
      int position = row != null ? parent.getChildAdapterPosition(row) : -1;
      boolean drawable = position >= 0 && partAt(position) &&
        (animatedHeader < 0 || !isInSameGroup(animatedHeader, position));
      // A joined group needs one shadow and contour, not a blurred full-width
      // rounded rectangle for every row and separator. Keep independently moving,
      // fading or tiled rows separate while RecyclerView runs other animations.
      boolean joins = drawable && last != null && position == lastPosition + 1 &&
        !reactionTile(lastPosition) && !reactionTile(position) &&
        first.getAlpha() == row.getAlpha() && first.getX() == row.getX() &&
        first.getWidth() == row.getWidth() && Math.abs(row.getY() - last.getY() - last.getHeight()) < .5f;
      if (first != null && !joins) {
        surface.drawRows(canvas, first, last, reactionTile(firstPosition) || !partAt(firstPosition - 1),
          reactionTile(lastPosition) || !partAt(lastPosition + 1), foreground);
        first = last = null;
      }
      if (drawable) {
        if (first == null) {
          first = row;
          firstPosition = position;
        }
        last = row;
        lastPosition = position;
      }
    }
  }
  @Override public void onDraw (@NonNull Canvas canvas, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) { drawSurfaces(canvas, parent, false); }
  @Override public void onDrawOver (@NonNull Canvas canvas, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) { drawSurfaces(canvas, parent, true); }
}
