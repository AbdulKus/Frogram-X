package org.thunderdog.challegram.navigation;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.v.CustomRecyclerView;
import org.thunderdog.challegram.widget.RootFrameLayout;

import me.vkryl.android.widget.FrameLayoutFix;

/** Extends painting above reserved headers without changing page/list coordinates. */
public final class GlassPageContent extends FrameLayoutFix implements RootFrameLayout.InsetsChangeListener {
  private final Runnable invalidation;
  private RootFrameLayout root;
  private int overflow;
  private boolean capturing, notifying;
  private final Rect pageClip = new Rect();
  private final java.util.Set<RecyclerView> lists = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
  private final java.util.Set<ViewGroup> observedGroups = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
  private final java.util.Map<View, Integer> viewportInsets = new java.util.IdentityHashMap<>();

  /** Opening the list's clip must not let a row's drawColor erase other rows. */
  private static final class RowClips implements RecyclerView.OnChildAttachStateChangeListener, View.OnLayoutChangeListener {
    private final java.util.WeakHashMap<View, Rect> originals = new java.util.WeakHashMap<>();
    private final Rect bounds = new Rect();

    private void clip (View view) {
      if (view.getWidth() <= 0 || view.getHeight() <= 0) return;
      bounds.set(0, 0, view.getWidth(), view.getHeight());
      Rect original = originals.get(view);
      if (original != null && !bounds.intersect(original)) bounds.setEmpty();
      view.setClipBounds(bounds);
    }

    @Override public void onChildViewAttachedToWindow (@NonNull View view) {
      if (!originals.containsKey(view)) originals.put(view, view.getClipBounds());
      view.addOnLayoutChangeListener(this);
      clip(view);
    }

    @Override public void onChildViewDetachedFromWindow (@NonNull View view) {
      view.removeOnLayoutChangeListener(this);
      view.setClipBounds(originals.remove(view));
    }

    @Override public void onLayoutChange (View view, int l, int t, int r, int b, int oldL, int oldT, int oldR, int oldB) { clip(view); }
  }

  public GlassPageContent (Context context, View content, Runnable invalidation) {
    super(context);
    this.invalidation = invalidation;
    setClipChildren(false);
    setClipToPadding(false);
    setWillNotDraw(false);
    setLayoutParams(FrameLayoutFix.newParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    addView(content);
  }

  private void updateInset (int inset) {
    boolean supportsMargins = getLayoutParams() instanceof ViewGroup.MarginLayoutParams;
    int next = supportsMargins ? HeaderView.getSize(false) + inset : 0;
    if (overflow != next) {
      overflow = next;
      // These cancel: the original content keeps its previous screen position
      // and viewport height. Only this wrapper extends to the window's top.
      if (supportsMargins) Views.setTopMargin(this, -next);
      setPadding(0, next, 0, 0);
      invalidation.run();
    }
  }

  @Override protected void onAttachedToWindow () {
    super.onAttachedToWindow();
    root = Views.findAncestor(this, RootFrameLayout.class, true);
    if (root != null) { root.addInsetsChangeListener(this); updateInset(root.getTopInset()); }
  }

  @Override protected void onDetachedFromWindow () {
    if (root != null) root.removeInsetsChangeListener(this);
    root = null;
    super.onDetachedFromWindow();
  }

  @Override public void onInsetsChanged (RootFrameLayout view, Rect effective, Rect withoutIme, Rect system, Rect systemWithoutIme, boolean update) {
    updateInset(effective.top);
  }

  private int ancestorTopMargin (View view) {
    int extra = 0;
    Object parent = view.getParent();
    while (parent instanceof View && parent != this) {
      View parentView = (View) parent;
      ViewGroup.LayoutParams lp = parentView.getLayoutParams();
      if (lp instanceof ViewGroup.MarginLayoutParams) {
        extra += Math.max(0, ((ViewGroup.MarginLayoutParams) lp).topMargin);
      }
      parent = parentView.getParent();
    }
    return extra;
  }

  public static int extraLayoutSpace (View view) {
    View current = view;
    while (current != null) {
      if (current instanceof GlassPageContent) {
        GlassPageContent page = (GlassPageContent) current;
        Integer inset = page.viewportInsets.get(view);
        if (inset != null) return Math.max(page.overflow, inset);
        return page.overflow + (view != null ? page.ancestorTopMargin(view) : 0);
      }
      current = current.getParent() instanceof View ? (View) current.getParent() : null;
    }
    return 0;
  }

  /** Physical space added above a settings list; its logical content origin stays put. */
  public static int viewportInset (View list) {
    View view = list;
    while (view != null) {
      if (view instanceof GlassPageContent) {
        Integer inset = ((GlassPageContent) view).viewportInsets.get(list);
        return inset != null ? inset : 0;
      }
      view = view.getParent() instanceof View ? (View) view.getParent() : null;
    }
    return 0;
  }

  private void extendViewport (RecyclerView list) {
    // Stretch overscroll clips the list's RenderNode to its physical bounds,
    // even with clipChildren disabled. Include the header area in those bounds.
    // Equal extra padding preserves row positions and the scrollable extent.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
    if (!(getTag() instanceof ViewController) || !((ViewController<?>) getTag()).usesSettingsCards()) return;
    if (!(list.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) || list.getLayoutParams().height != ViewGroup.LayoutParams.MATCH_PARENT) return;
    int targetInset = overflow + ancestorTopMargin(list);
    Integer previous = viewportInsets.get(list);
    int delta = targetInset - (previous != null ? previous : 0);
    if (delta == 0) return;
    ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) list.getLayoutParams();
    params.topMargin -= delta;
    viewportInsets.put(list, targetInset);
    list.setLayoutParams(params);
    list.setPadding(list.getPaddingLeft(), list.getPaddingTop() + delta, list.getPaddingRight(), list.getPaddingBottom());
    // A list already laid out keeps its anchor relative to its old physical
    // start. Move that anchor with the padding when an inset changes.
    list.offsetChildrenVertical(delta);
  }

  private boolean openScrollClipping (View view) {
    if (view instanceof RecyclerView) {
      RecyclerView list = (RecyclerView) view;
      RecyclerView.LayoutManager manager = list.getLayoutManager();
      if (!(manager instanceof LinearLayoutManager) || ((LinearLayoutManager) manager).getOrientation() != RecyclerView.VERTICAL) return false;
      extendViewport(list);
      if (lists.add(list)) {
        RowClips clips = new RowClips();
        list.addOnChildAttachStateChangeListener(clips);
        for (int i = 0; i < list.getChildCount(); i++) clips.onChildViewAttachedToWindow(list.getChildAt(i));
      }
      if (list instanceof org.thunderdog.challegram.v.CustomRecyclerView) {
        ((org.thunderdog.challegram.v.CustomRecyclerView) list).setGlassOverlay(true);
      }
      if (list.getClipChildren()) list.setClipChildren(false);
      if (list.getClipToPadding()) list.setClipToPadding(false);
      return true;
    }
    if (!(view instanceof ViewGroup)) return false;
    ViewGroup group = (ViewGroup) view;
    if (group instanceof androidx.viewpager.widget.ViewPager && observedGroups.add(group)) {
      group.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
        @Override public void onChildViewAdded (View parent, View child) {
          if (openScrollClipping(child)) {
            if (group.getClipChildren()) group.setClipChildren(false);
            if (group.getClipToPadding()) group.setClipToPadding(false);
          }
        }
        @Override public void onChildViewRemoved (View parent, View child) { }
      });
    }
    boolean scrolls = false;
    for (int i = 0; i < group.getChildCount(); i++) scrolls |= openScrollClipping(group.getChildAt(i));
    if (scrolls) {
      if (group.getClipChildren()) group.setClipChildren(false);
      if (group.getClipToPadding()) group.setClipToPadding(false);
    }
    return scrolls;
  }

  @Override protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    // Establish padding before the first list layout, including landscape.
    openScrollClipping(getChildAt(0));
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
  }

  @Override protected void onLayout (boolean changed, int l, int t, int r, int b) {
    super.onLayout(changed, l, t, r, b);
    // Lists may overflow upward inside this extended viewport, but cached pager
    // neighbours must never escape sideways over the chat during back navigation.
    pageClip.set(0, 0, getWidth(), getHeight());
    setClipBounds(pageClip);
    openScrollClipping(getChildAt(0));
  }

  @Override protected void onDraw (@NonNull Canvas canvas) {
    canvas.drawRect(0, 0, getWidth(), getHeight(), org.thunderdog.challegram.tool.Paints.fillingPaint(Theme.getColor(ColorId.background)));
  }

  @Override public boolean dispatchTouchEvent (MotionEvent event) {
    // The added viewport is for painting behind the header, not new row targets.
    // Continue gestures started in the body when they move into this area.
    if (event.getActionMasked() == MotionEvent.ACTION_DOWN && event.getY() < getPaddingTop()) return false;
    return super.dispatchTouchEvent(event);
  }

  @Override public void onDescendantInvalidated (View child, View target) {
    super.onDescendantInvalidated(child, target);
    if (child instanceof CustomRecyclerView && target == child) return;
    if (!insideGlassPanel(target)) invalidateBackdropFromContent();
  }

  private boolean insideGlassPanel (View view) {
    while (view != null && view != this) {
      if (view instanceof org.thunderdog.challegram.widget.GlassPanelLayout) return true;
      view = view.getParent() instanceof View ? (View) view.getParent() : null;
    }
    return false;
  }

  @Override public android.view.ViewParent invalidateChildInParent (int[] location, Rect dirty) {
    invalidateBackdropFromContent();
    return super.invalidateChildInParent(location, dirty);
  }

  private void invalidateBackdropFromContent () {
    if (capturing || notifying) return;
    notifying = true;
    try { invalidation.run(); } finally { notifying = false; }
  }

  public void drawForGlass (Canvas canvas) {
    capturing = true;
    try { drawBackdrop(canvas, this); } finally { capturing = false; }
  }

  public static void drawViewForGlass (Canvas canvas, View view) { drawBackdrop(canvas, view); }

  private static void drawBackdrop (Canvas canvas, View view) {
    if (view instanceof org.thunderdog.challegram.widget.GlassPanelLayout) return;
    if (view.getVisibility() != VISIBLE || view.getAlpha() <= 0f) return;
    int alphaSave = canvas.save();
    if (view.getAlpha() < 1f) canvas.saveLayerAlpha(null, Math.round(view.getAlpha() * 255f));
    if (view instanceof GlassPageContent) {
      // Manual backdrop traversal must respect the same page boundary as HWUI.
      canvas.clipRect(0, 0, view.getWidth(), view.getHeight());
      canvas.drawColor(Theme.getColor(ColorId.background));
    }
    if (view instanceof CustomRecyclerView) {
      ((CustomRecyclerView) view).drawForGlass(canvas);
    } else if (view instanceof ViewGroup && !(view instanceof RecyclerView)) {
      if (view.getBackground() != null) view.getBackground().draw(canvas);
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        View child = group.getChildAt(i);
        int save = canvas.save();
        canvas.translate(child.getLeft() - view.getScrollX(), child.getTop() - view.getScrollY());
        canvas.concat(child.getMatrix());
        drawBackdrop(canvas, child);
        canvas.restoreToCount(save);
      }
    } else if (!canvas.quickReject(0, 0, view.getWidth(), view.getHeight(), Canvas.EdgeType.AA)) {
      view.draw(canvas);
    }
    canvas.restoreToCount(alphaSave);
  }
}
