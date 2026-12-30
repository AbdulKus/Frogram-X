package org.thunderdog.challegram.navigation;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewTreeObserver;

import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.ui.MessagesController;
import org.thunderdog.challegram.ui.ProfileController;
import org.thunderdog.challegram.unsorted.Size;
import org.thunderdog.challegram.util.GlassNavigationMotion;
import org.thunderdog.challegram.widget.ChatGlassDrawable;

import java.util.ArrayList;
import java.util.function.IntSupplier;

import me.vkryl.core.ColorUtils;

/** Stationary navigation chrome; the actual pages keep their usual slide animation. */
public final class GlassNavigationTransition extends View implements ViewTreeObserver.OnPreDrawListener {
  public static final class Scene {
    private final View page, surface;
    private final ChatGlassDrawable glass;
    private final ArrayList<ChatGlassDrawable> drawables = new ArrayList<>();
    private final ArrayList<HiddenView> hidden = new ArrayList<>();
    private final ArrayList<Layer> top = new ArrayList<>(), bottom = new ArrayList<>();
    private final ArrayList<Surface> bottomSurfaces = new ArrayList<>();
    private final RectF bounds = new RectF();
    private final RectF playerBounds = new RectF(), playerContentBounds = new RectF();
    private final int[] position = new int[2];
    private ChatGlassDrawable playerGlass;
    private HiddenView player;
    private final RectF headerPlayerContent = new RectF();
    private float headerPlayerAlpha;
    private boolean prepared;
    private final boolean sharedHeader;

    public Scene (View page, View surface, ChatGlassDrawable glass) {
      this(page, surface, glass, false);
    }

    private Scene (View page, View surface, ChatGlassDrawable glass, boolean sharedHeader) {
      this.page = page;
      this.surface = surface;
      this.glass = glass;
      this.sharedHeader = sharedHeader;
      if (!sharedHeader) hide(surface);
      freeze(glass);
    }

    /** Reserved headers live in HeaderView, outside the sliding page hierarchy. */
    public static Scene header (View page, HeaderView header, ChatGlassDrawable glass) {
      return new Scene(page, header, glass, true);
    }

    public Scene freeze (ChatGlassDrawable drawable) {
      if (drawable != null && !drawables.contains(drawable)) drawables.add(drawable);
      return this;
    }

    public Scene hide (View view) {
      if (view != null && findHidden(view) == null) hidden.add(new HiddenView(view));
      return this;
    }

    private HiddenView findHidden (View view) {
      for (HiddenView entry : hidden) if (entry.view == view) return entry;
      return null;
    }

    public Scene top (View view, IntSupplier height) {
      if (view != null) { hide(view); top.add(new Layer(findHidden(view), height, true)); }
      return this;
    }

    public Scene bottom (View view) {
      if (view != null) { hide(view); bottom.add(new Layer(findHidden(view), view::getHeight, false)); }
      return this;
    }

    public Scene bottomSurface (View view, ChatGlassDrawable drawable) {
      if (view != null && drawable != null) { hide(view); freeze(drawable); bottomSurfaces.add(new Surface(view, drawable)); }
      return this;
    }

    public Scene player (View view, ChatGlassDrawable drawable) {
      if (view != null) { hide(view); player = findHidden(view); playerGlass = drawable; freeze(drawable); }
      return this;
    }

    public Scene headerPlayer (ChatGlassDrawable drawable, int top, int bottom, float alpha) {
      playerGlass = drawable;
      headerPlayerContent.set(0, top, surface.getWidth(), bottom);
      headerPlayerAlpha = alpha;
      freeze(drawable);
      return this;
    }

    private float playerAlpha () {
      return player != null ? (player.view.getVisibility() == VISIBLE ? player.alpha : 0f) : headerPlayerAlpha;
    }

    private void position (View view, View root, RectF rect, int height) {
      root.getLocationInWindow(position);
      int rootX = position[0], rootY = position[1];
      view.getLocationInWindow(position);
      float x = position[0] - rootX - (sharedHeader ? 0 : Math.round(page.getTranslationX())), y = position[1] - rootY - (sharedHeader ? 0 : Math.round(page.getTranslationY()));
      rect.set(x, y, x + view.getWidth(), y + height);
    }

    private boolean prepare (View root) {
      if (prepared) return true;
      if (surface.getWidth() == 0 || surface.getHeight() == 0) return false;
      if (page != null && (page.getWidth() == 0 || page.getHeight() == 0)) return false;
      // View backgrounds acquire their bounds during draw; prepare them before freezing.
      if (!sharedHeader && surface.getBackground() != null) surface.getBackground().setBounds(0, 0, surface.getWidth(), surface.getHeight());
      if (player != null && player.view.getBackground() != null) player.view.getBackground().setBounds(0, 0, player.view.getWidth(), player.view.getHeight());
      refresh(root);
      for (ChatGlassDrawable drawable : drawables) drawable.freezeForNavigation(true);
      // RecyclerView already reuses its children's hardware display lists.
      // A temporary layer for the entire list allocates/uploads a full-screen
      // texture at the first frame and rebuilds it for every animated row.
      prepared = true;
      return true;
    }

    private void refresh (View root) {
      for (HiddenView entry : hidden) entry.refreshAlpha();
      for (Surface entry : bottomSurfaces) entry.update(this, root);
      updateBounds(root);
    }

    private void captureForeground (View root, float topVisibility, float bottomVisibility) {
      // Incoming controls stay hidden until the shell has finished expanding.
      // Capturing them during that expansion repeats software drawing, bitmap
      // allocation and blur whenever a pinned/reply row changes height.
      if (topVisibility > 0f) for (Layer layer : top) capture(layer, root);
      if (bottomVisibility > 0f) for (Layer layer : bottom) capture(layer, root);
    }

    private void updateBounds (View root) {
      position(surface, root, bounds, surface.getHeight());
      float x = bounds.left, y = bounds.top;
      glass.getNavigationBounds(bounds);
      bounds.offset(x, y);
      if (player != null && playerGlass != null && player.view.getHeight() > 0) {
        position(player.view, root, playerContentBounds, player.view.getHeight());
        playerGlass.getNavigationBounds(playerBounds);
        playerBounds.offset(playerContentBounds.left, playerContentBounds.top);
      } else if (!headerPlayerContent.isEmpty() && playerGlass != null) {
        playerContentBounds.set(headerPlayerContent);
        playerContentBounds.offset(x, y);
        playerGlass.getNavigationBounds(playerBounds);
        playerBounds.offset(x, y);
      }
    }

    private void capture (Layer layer, View root) {
      View view = layer.hidden.view;
      int height = Math.min(view.getHeight(), layer.height.getAsInt());
      // A child of a hidden composer can remain VISIBLE itself. Capturing it
      // would both spend a frame rasterizing it and reveal a ghost control.
      layer.visible = view.isShown() && layer.hidden.alpha > 0f && height > 0;
      if (!layer.visible) return;
      position(view, root, layer.bounds, height);
      layer.clipped = view.getClipBounds(layer.clip);
      if (!layer.captured || layer.capturedHeight != height) {
        layer.captured = layer.snapshot.capture(view, height, layer.useHardware);
        layer.capturedHeight = height;
      }
    }

    private void hideViews () {
      for (HiddenView entry : hidden) entry.hide();
    }

    private void refreshBackdrop () {
      glass.refreshNavigationBackdrop();
      if (playerGlass != null && playerAlpha() > 0f) playerGlass.refreshNavigationBackdrop();
      for (Surface entry : bottomSurfaces) entry.glass.refreshNavigationBackdrop();
    }

    private void drawHeaderBacking (Canvas canvas, float bottom) {
      if (!sharedHeader || page instanceof org.thunderdog.challegram.navigation.GlassPageContent) return;
      // Reserved page content starts below the header. While it slides in, its
      // status area otherwise exposes the black window beyond the outgoing page.
      canvas.drawRect(page.getTranslationX(), 0, page.getTranslationX() + page.getWidth(), bottom,
        org.thunderdog.challegram.tool.Paints.fillingPaint(org.thunderdog.challegram.theme.Theme.getColor(ColorId.background)));
    }

    private void drawBackdrop (Canvas canvas, RectF area, boolean playerSurface, float expandLeft, float expandRight) {
      ChatGlassDrawable drawable = playerSurface ? playerGlass : glass;
      if (drawable != null) drawable.drawNavigationBackdrop(canvas, area, page.getTranslationX(), page.getWidth(), page.getAlpha(), expandLeft, expandRight);
    }

    private void restore () {
      for (HiddenView entry : hidden) entry.restore();
      for (ChatGlassDrawable drawable : drawables) drawable.freezeForNavigation(false);
      prepared = false;
      for (Layer layer : top) layer.captured = false;
      for (Layer layer : bottom) layer.captured = false;
    }

    private void draw (Canvas canvas, ArrayList<Layer> layers, float alpha) {
      if (alpha <= 0f) return;
      for (Layer layer : layers) {
        if (!layer.visible || !layer.captured) continue;
        int save = canvas.save();
        if (layer.clipped) canvas.clipRect(layer.bounds.left + layer.clip.left, layer.bounds.top + layer.clip.top,
          layer.bounds.left + layer.clip.right, layer.bounds.top + layer.clip.bottom);
        layer.snapshot.draw(canvas, layer.bounds.left, layer.bounds.top, alpha * layer.hidden.alpha);
        canvas.restoreToCount(save);
      }
    }

    private void drawBottom (Canvas canvas, float alpha) {
      if (alpha <= 0f) return;
      for (Surface entry : bottomSurfaces) if (entry.view.getVisibility() == VISIBLE) entry.glass.drawNavigationSurface(canvas, entry.bounds, page.getTranslationX(), page.getWidth(), alpha);
      draw(canvas, bottom, alpha);
    }
  }

  private static final class Surface {
    final View view;
    final ChatGlassDrawable glass;
    final RectF bounds = new RectF();
    Surface (View view, ChatGlassDrawable glass) { this.view = view; this.glass = glass; }
    void update (Scene scene, View root) {
      if (view.getBackground() != null) view.getBackground().setBounds(0, 0, view.getWidth(), view.getHeight());
      scene.position(view, root, bounds, view.getHeight());
      float x = bounds.left, y = bounds.top;
      glass.getNavigationBounds(bounds);
      bounds.offset(x, y);
    }
  }

  private static final class HiddenView {
    final View view;
    float alpha;
    boolean hidden;
    HiddenView (View view) { this.view = view; alpha = view.getAlpha(); }
    void refreshAlpha () { if (!hidden || view.getAlpha() != 0f) alpha = view.getAlpha(); }
    void hide () {
      // Keep animator updates (reply/player visibility) rather than restoring stale state.
      refreshAlpha();
      hidden = true;
      if (view.getAlpha() != 0f) view.setAlpha(0f);
    }
    void restore () { if (hidden) { view.setAlpha(alpha); hidden = false; } }
  }

  private static final class Layer {
    final HiddenView hidden;
    final IntSupplier height;
    final RectF bounds = new RectF();
    final GlassContentSnapshot snapshot = new GlassContentSnapshot();
    final Rect clip = new Rect();
    int capturedHeight;
    boolean captured, visible, clipped;
    final boolean useHardware;
    Layer (HiddenView hidden, IntSupplier height, boolean useHardware) { this.hidden = hidden; this.height = height; this.useHardware = useHardware; }
  }

  private final HeaderView header;
  private final RectF shell = new RectF(), playerBounds = new RectF(), playerContentBounds = new RectF();
  private final Path clip = new Path();
  private final Paint status = new Paint(Paint.ANTI_ALIAS_FLAG);
  private static final float SEAM_FEATHER_DP = 24f;
  private static final float[] SEAM_STOPS = {0f, .25f, .5f, .75f, 1f};
  private static final int[] SEAM_COLORS_LTR = {0x00000000, 0x26000000, 0x80000000, 0xd9000000, 0xffffffff};
  private static final int[] SEAM_COLORS_RTL = {0xffffffff, 0xd9000000, 0x80000000, 0x26000000, 0x00000000};
  private final Paint seamMaskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Matrix seamMaskMatrix = new Matrix();
  private final PorterDuffXfermode seamDstIn = new PorterDuffXfermode(PorterDuff.Mode.DST_IN);
  private LinearGradient seamShaderLtr, seamShaderRtl;
  private Scene from, to;
  private ViewController<?> fromController, toController;
  private boolean forward;
  private float progress;
  private boolean prepared;
  private boolean sharedAccountTransition;
  private GlassNavigationMotion.Geometry geometry;
  private ViewTreeObserver observer;

  public GlassNavigationTransition (Context context, HeaderView header) {
    super(context);
    this.header = header;
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    setVisibility(INVISIBLE);
  }

  public void begin (ViewController<?> left, ViewController<?> right, boolean forward) {
    finish();
    Scene leftScene = left.createGlassNavigationScene(), rightScene = right.createGlassNavigationScene();
    if (leftScene == null || rightScene == null) return;
    from = forward ? leftScene : rightScene;
    to = forward ? rightScene : leftScene;
    fromController = forward ? left : right;
    toController = forward ? right : left;
    this.forward = forward;
    progress = 0f;
    prepared = false;
    int color = org.thunderdog.challegram.util.StatusBarScrim.backgroundColor();
    int fadeHeight = org.thunderdog.challegram.util.StatusBarScrim.height(header.getEffectiveTopOffset());
    status.setShader(org.thunderdog.challegram.util.StatusBarScrim.create(color, header.getEffectiveTopOffset(), fadeHeight));
    observer = getViewTreeObserver();
    observer.addOnPreDrawListener(this);
    setVisibility(VISIBLE);
    boolean accountHeader = keepsSharedAccountHeader(left, right);
    this.sharedAccountTransition = accountHeader;
    header.setGlassNavigationActive(true, keepsCompactChatIdentity(left, right) || accountHeader, accountHeader);
  }

  static boolean isSharedAccountTransition (ViewController<?> left, ViewController<?> right) {
    return keepsSharedAccountHeader(left, right);
  }

  private static boolean keepsSharedAccountHeader (ViewController<?> left, ViewController<?> right) {
    boolean drawerAndSettings =
      (left instanceof DrawerController && right instanceof org.thunderdog.challegram.ui.SettingsController) ||
      (left instanceof org.thunderdog.challegram.ui.SettingsController && right instanceof DrawerController);
    if (!drawerAndSettings || left.inTransformMode() || right.inTransformMode() ||
        !left.hasFloatingHeader() || !right.hasFloatingHeader() ||
        left.tdlibId() == org.thunderdog.challegram.telegram.TdlibAccount.NO_ID ||
        left.tdlibId() != right.tdlibId()) {
      return false;
    }
    View leftTitle = left.getCustomHeaderCell();
    View rightTitle = right.getCustomHeaderCell();
    return leftTitle instanceof ComplexHeaderView && rightTitle instanceof ComplexHeaderView &&
      ((ComplexHeaderView) leftTitle).hasAvatarPhoto() == ((ComplexHeaderView) rightTitle).hasAvatarPhoto();
  }

  private static boolean keepsCompactChatIdentity (ViewController<?> chat, ViewController<?> profile) {
    if (!(chat instanceof MessagesController) || !(profile instanceof ProfileController) ||
        ((MessagesController) chat).getMessageThread() != null || chat.getChatId() == 0 ||
        chat.getChatId() != profile.getChatId() || chat.inTransformMode() || profile.inTransformMode() ||
        chat.getHeaderHeight() != Size.getHeaderPortraitSize() || profile.getHeaderHeight() != Size.getHeaderPortraitSize()) {
      return false;
    }
    View chatTitle = chat.getCustomHeaderCell();
    View profileTitle = profile.getCustomHeaderCell();
    return chatTitle instanceof ComplexHeaderView && profileTitle instanceof ComplexHeaderView &&
      !((ComplexHeaderView) chatTitle).hasAvatarPhoto() && !((ComplexHeaderView) profileTitle).hasAvatarPhoto();
  }

  public boolean isActive () { return from != null; }
  public boolean isReady () { return isActive() && prepared; }
  public float getProgress () { return progress; }

  public void setProgress (float progress) {
    this.progress = Math.max(0f, Math.min(1f, progress));
    invalidate();
  }

  @Override public boolean onPreDraw () {
    if (!isActive()) return true;
    if (!prepared) {
      try {
        if (!from.prepare(this) || !to.prepare(this)) return true;
        prepared = true;
        if (!from.glass.hasSample()) from.refreshBackdrop();
        if (!to.glass.hasSample()) to.refreshBackdrop();
        geometry = new GlassNavigationMotion.Geometry(from.bounds.bottom, to.bounds.bottom);
      } catch (RuntimeException | OutOfMemoryError error) {
        android.util.Log.w("GlassNavigation", "Foreground capture unavailable", error);
        finish();
        return true;
      }
    }
    try {
      from.refresh(this);
      to.refresh(this);
      geometry.retarget(to.bounds.bottom, progress);
      float outgoing = GlassNavigationMotion.outgoing(progress);
      from.captureForeground(this, outgoing, outgoing);
      to.captureForeground(this, geometry.incoming(progress), GlassNavigationMotion.incomingBottom(progress));
      // Clean captures are cached. A newly decoded photo must reach the shell
      // on the same frame as the sliding message list.
      from.refreshBackdrop();
      to.refreshBackdrop();
    } catch (RuntimeException | OutOfMemoryError error) {
      android.util.Log.w("GlassNavigation", "Foreground update unavailable", error);
      finish();
      return true;
    }
    updateShell();
    header.setGlassNavigationBounds(shell, this);
    header.setGlassNavigationReveal(GlassNavigationMotion.outgoing(progress), geometry.incoming(progress));
    if (sharedAccountTransition) {
      header.setGlassNavigationAccountProgress(progress);
    }
    from.hideViews();
    to.hideViews();
    return true;
  }

  private void updateShell () {
    float factor = GlassNavigationMotion.geometry(progress);
    shell.set(from.bounds.left + (to.bounds.left - from.bounds.left) * factor,
      from.bounds.top + (to.bounds.top - from.bounds.top) * factor,
      from.bounds.right + (to.bounds.right - from.bounds.right) * factor,
      geometry.value(progress));
  }

  /** Keep the morphing glass shell visible until an occluded hero cover arrives to replace it. */
  static float computeChromeAlpha (boolean fromOccluded, boolean toOccluded, float outgoing, float incoming) {
    if (fromOccluded && toOccluded) return 0f;
    if (!fromOccluded && !toOccluded) return 1f;
    if (!fromOccluded) {
      return incoming <= .75f ? 1f : Math.max(0f, 1f - (incoming - .75f) / .25f);
    }
    return Math.max(0f, Math.min(1f, 1f - outgoing));
  }

  /** Fade the top status scrim once the incoming surface takes over the header area. */
  static float computeStatusScrimAlpha (boolean fromOccluded, boolean toOccluded, float outgoing, float incoming) {
    if (fromOccluded && toOccluded) return 0f;
    if (!fromOccluded && !toOccluded) return 1f;
    if (!fromOccluded) {
      return Math.max(0f, Math.min(1f, 1f - incoming));
    }
    return Math.max(0f, Math.min(1f, 1f - outgoing));
  }

  @Override protected void onDraw (Canvas canvas) {
    if (!prepared) return;
    updateShell();
    float factor = GlassNavigationMotion.geometry(progress);
    from.drawHeaderBacking(canvas, shell.top);
    to.drawHeaderBacking(canvas, shell.top);
    boolean fromOccluded = fromController != null && fromController.isHeaderBackgroundOccludedForTransition();
    boolean toOccluded = toController != null && toController.isHeaderBackgroundOccludedForTransition();
    if (sharedAccountTransition && fromOccluded != toOccluded) {
      ViewController<?> activeHeader = forward ? fromController : toController;
      if (activeHeader != null && activeHeader.isHeaderBackgroundOccludedForTransition()) {
        fromOccluded = true;
        toOccluded = true;
      }
    }
    float outgoing = GlassNavigationMotion.outgoing(progress);
    float incoming = geometry.incoming(progress);
    float chromeAlpha = computeChromeAlpha(fromOccluded, toOccluded, outgoing, incoming);
    float statusAlpha = computeStatusScrimAlpha(fromOccluded, toOccluded, outgoing, incoming);
    int save;
    float shellRadius = Math.min(Screen.dp(26f), Math.min(shell.width(), shell.height()) / 2f);
    clip.reset();
    clip.addRoundRect(shell, shellRadius, shellRadius, Path.Direction.CW);
    if (chromeAlpha > 0f) {
      save = canvas.save();
      canvas.clipPath(clip);
      if (chromeAlpha < 1f) {
        canvas.saveLayerAlpha(shell, Math.round(chromeAlpha * 255f));
      }
      drawBackdrops(canvas, shell, false);
      canvas.restoreToCount(save);
      // Chrome clips its fill itself and paints the full stroke outside that clip,
      // just like the settled drawable. An outer clip would cut the stroke in half.
      from.glass.drawNavigationChrome(canvas, shell, to.glass, factor, chromeAlpha);
    }
    if (statusAlpha > 0f) {
      // Settled surfaces draw their background first, then this status fade in
      // View.onDraw. Keep that same order where the fade overlaps the glass.
      status.setAlpha(Math.round(255f * statusAlpha));
      canvas.drawRect(0, 0, getWidth(), org.thunderdog.challegram.util.StatusBarScrim.height(header.getEffectiveTopOffset()), status);
      status.setAlpha(255);
    }
    if (outgoing > 0f || incoming > 0f) {
      save = canvas.save();
      canvas.clipPath(clip);
      from.draw(canvas, from.top, outgoing);
      to.draw(canvas, to.top, incoming);
      canvas.restoreToCount(save);
    }
    from.drawBottom(canvas, outgoing);
    to.drawBottom(canvas, GlassNavigationMotion.incomingBottom(progress));
    Scene playerScene = !from.playerBounds.isEmpty() ? from : to;
    float playerAlpha = from.sharedHeader || to.sharedHeader ? blend(from.playerAlpha(), to.playerAlpha(), factor) : Math.max(from.playerAlpha(), to.playerAlpha());
    if (playerScene.playerGlass != null && playerAlpha > 0f) {
      Scene playerFrom = from.playerBounds.isEmpty() ? playerScene : from;
      Scene playerTo = to.playerBounds.isEmpty() ? playerScene : to;
      // Use the actual player panel and content origins, including the half-dp
      // stroke inset. Reconstructing them from header height shifts the endpoint.
      playerBounds.set(shell.left + blend(playerFrom.playerBounds.left - playerFrom.bounds.left, playerTo.playerBounds.left - playerTo.bounds.left, factor),
        shell.bottom + blend(playerFrom.playerBounds.top - playerFrom.bounds.bottom, playerTo.playerBounds.top - playerTo.bounds.bottom, factor),
        shell.right + blend(playerFrom.playerBounds.right - playerFrom.bounds.right, playerTo.playerBounds.right - playerTo.bounds.right, factor), 0);
      playerBounds.bottom = playerBounds.top + blend(playerFrom.playerBounds.height(), playerTo.playerBounds.height(), factor);
      playerContentBounds.set(playerBounds.left + blend(playerFrom.playerContentBounds.left - playerFrom.playerBounds.left, playerTo.playerContentBounds.left - playerTo.playerBounds.left, factor),
        playerBounds.top + blend(playerFrom.playerContentBounds.top - playerFrom.playerBounds.top, playerTo.playerContentBounds.top - playerTo.playerBounds.top, factor),
        playerBounds.right + blend(playerFrom.playerContentBounds.right - playerFrom.playerBounds.right, playerTo.playerContentBounds.right - playerTo.playerBounds.right, factor),
        playerBounds.bottom + blend(playerFrom.playerContentBounds.bottom - playerFrom.playerBounds.bottom, playerTo.playerContentBounds.bottom - playerTo.playerBounds.bottom, factor));
      save = canvas.save();
      if (playerAlpha < 1f) canvas.saveLayerAlpha(0, playerContentBounds.top, getWidth(), playerContentBounds.bottom, Math.round(playerAlpha * 255f));
      int backgroundSave = canvas.save();
      clip.reset();
      float radius = Math.min(Screen.dp(26f), playerBounds.height() / 2f);
      clip.addRoundRect(playerBounds, radius, radius, Path.Direction.CW);
      canvas.clipPath(clip);
      drawBackdrops(canvas, playerBounds, true);
      canvas.restoreToCount(backgroundSave);
      playerScene.playerGlass.drawNavigationChrome(canvas, playerBounds,
        to.playerGlass != null ? to.playerGlass : playerScene.playerGlass, factor);
      clip.reset();
      clip.addRoundRect(playerContentBounds.left + Screen.dp(8f), playerContentBounds.top,
        playerContentBounds.right - Screen.dp(8f), playerContentBounds.bottom, Screen.dp(18f), Screen.dp(18f), Path.Direction.CW);
      canvas.clipPath(clip);
      canvas.translate(playerContentBounds.left, playerContentBounds.top);
      header.getFilling().drawFloatingPlayer(canvas, Math.round(playerContentBounds.height()), playerFrom.playerGlass, playerTo.playerGlass, factor);
      canvas.restoreToCount(save);
    }
  }

  private static float blend (float from, float to, float factor) { return from + (to - from) * factor; }

  private void drawBackdrops (Canvas canvas, RectF area, boolean playerSurface) {
    // The right-hand page stays in front both while opening and while closing.
    Scene back = forward ? from : to;
    Scene front = forward ? to : from;
    float frontX = front.page.getTranslationX();
    float backX = back.page.getTranslationX();
    boolean frontIsRight = frontX >= backX;
    float seamX = frontIsRight ? frontX : frontX + front.page.getWidth();
    float feather = Math.min(Screen.dp(SEAM_FEATHER_DP), Math.min(seamX - area.left, area.right - seamX));
    if (feather <= 0f || front.page.getAlpha() <= 0f || back.page.getAlpha() <= 0f) {
      back.drawBackdrop(canvas, area, playerSurface, 0f, 0f);
      front.drawBackdrop(canvas, area, playerSurface, 0f, 0f);
      return;
    }
    back.drawBackdrop(canvas, area, playerSurface, frontIsRight ? 0f : feather, frontIsRight ? feather : 0f);
    int layer = canvas.saveLayer(area, null);
    front.drawBackdrop(canvas, area, playerSurface, frontIsRight ? feather : 0f, frontIsRight ? 0f : feather);
    LinearGradient shader = frontIsRight ? seamShaderLtr : seamShaderRtl;
    if (shader == null) {
      shader = new LinearGradient(0f, 0f, 1f, 0f,
        frontIsRight ? SEAM_COLORS_LTR : SEAM_COLORS_RTL, SEAM_STOPS, Shader.TileMode.CLAMP);
      if (frontIsRight) seamShaderLtr = shader; else seamShaderRtl = shader;
    }
    seamMaskMatrix.setScale(feather * 2f, 1f);
    seamMaskMatrix.postTranslate(seamX - feather, 0f);
    shader.setLocalMatrix(seamMaskMatrix);
    seamMaskPaint.setShader(shader);
    seamMaskPaint.setXfermode(seamDstIn);
    canvas.drawRect(area, seamMaskPaint);
    seamMaskPaint.setXfermode(null);
    canvas.restoreToCount(layer);
  }

  public void finish () {
    if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
    observer = null;
    if (from != null) from.restore();
    if (to != null) to.restore();
    from = to = null;
    fromController = toController = null;
    prepared = false;
    sharedAccountTransition = false;
    geometry = null;
    header.setGlassNavigationActive(false, false, false);
    setVisibility(INVISIBLE);
  }

  @Override protected void onDetachedFromWindow () {
    finish();
    super.onDetachedFromWindow();
  }
}
