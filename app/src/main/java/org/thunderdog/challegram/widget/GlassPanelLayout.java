package org.thunderdog.challegram.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import org.thunderdog.challegram.navigation.GlassPageContent;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.tool.Screen;

import me.vkryl.android.widget.FrameLayoutFix;

/** A floating secondary panel; excluded from captures to avoid sampling glass again. */
public final class GlassPanelLayout extends FrameLayoutFix {
  private final ChatGlassDrawable glass;
  private final GlassAdaptiveForeground adaptiveForeground = new GlassAdaptiveForeground();

  public GlassPanelLayout (Context context, View source) {
    super(context);
    setWillNotDraw(false);
    glass = new ChatGlassDrawable(source, this, ColorId.filling,
      canvas -> GlassPageContent.drawViewForGlass(canvas, source));
    glass.setAdaptiveForegroundListener(drawable -> adaptiveForeground.apply(drawable, this));
  }

  @Override protected void onDraw (Canvas canvas) {
    int side = Screen.dp(GlassStyle.SIDE_DP), edge = Screen.dp(GlassStyle.HEADER_EDGE_DP);
    glass.setBounds(side, edge, getWidth() - side, getHeight() - edge);
    glass.draw(canvas);
  }

  @Override protected void onLayout (boolean changed, int left, int top, int right, int bottom) {
    super.onLayout(changed, left, top, right, bottom);
    adaptiveForeground.apply(glass, this);
  }

  public void invalidateBackdrop () { glass.invalidateBackdrop(); }
  public void setGlassEnabled (boolean enabled) { glass.setEnabled(enabled); }
  public void release () { glass.release(); }
}
