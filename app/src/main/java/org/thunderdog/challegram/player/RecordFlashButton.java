package org.thunderdog.challegram.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.ui.MessagesController;
import org.thunderdog.challegram.widget.GlassRippleDrawable;

import me.vkryl.core.ColorUtils;

final class RecordFlashButton extends RecordControllerButton {
  private final Drawable off, on;

  RecordFlashButton (Context context) {
    super(context);
    off = Drawables.get(getResources(), R.drawable.baseline_flash_off_24);
    on = Drawables.get(getResources(), R.drawable.baseline_flash_on_24);
    setContentDescription(Lang.getString(R.string.FrogramRoundFlash));
    if (Build.VERSION.SDK_INT >= 21) {
      setForeground(new GlassRippleDrawable(ColorUtils.alphaColor(.14f, Theme.getColor(ColorId.glassActive)), true));
    }
  }

  @Override public void setActive (boolean active, boolean animated) {
    super.setActive(active, animated);
    setSelected(active);
  }

  @Override protected void dispatchDraw (@NonNull Canvas canvas) {
    super.dispatchDraw(canvas);
    float active = getActiveFactor();
    float x = getWidth() / 2f, y = getHeight() / 2f;
    int normal = Theme.getColor(hasGlassSurface() ? MessagesController.getGlassIconColorId() : ColorId.icon);
    int accent = Theme.getColor(hasGlassSurface() ? ColorId.glassActive : ColorId.fillingPositiveContent);
    int color = adaptiveIconColor(ColorUtils.fromToArgb(normal, accent, active));
    if (active < 1f) Drawables.drawCentered(canvas, off, x, y, Paints.getPorterDuffPaint(ColorUtils.alphaColor(1f - active, color)));
    if (active > 0f) Drawables.drawCentered(canvas, on, x, y, Paints.getPorterDuffPaint(ColorUtils.alphaColor(active, color)));
  }
}
