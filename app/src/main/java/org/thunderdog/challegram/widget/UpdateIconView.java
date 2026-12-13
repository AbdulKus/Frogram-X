/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.widget.ImageView;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.util.GlassPalette;

import me.vkryl.core.ColorUtils;

public final class UpdateIconView extends ImageView {
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private int accent;

  public static int actionColorId () {
    int accent = Theme.getColor(ColorId.glassActive);
    int fill = GlassPalette.blend(ProfileCardBackground.fillingColor(), accent, .12f);
    return GlassPalette.ratio(accent, fill) >= 4.5 ? ColorId.glassActive : ColorId.glassText;
  }

  public UpdateIconView (Context context) {
    super(context);
    setImageResource(R.drawable.baseline_system_update_24);
    setScaleType(ScaleType.CENTER);
  }

  @Override
  protected void onDraw (Canvas canvas) {
    int color = Theme.getColor(actionColorId());
    if (accent != color) {
      accent = color;
      setColorFilter(color);
      paint.setColor(ColorUtils.alphaColor(.12f, color));
    }
    canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) / 2f, paint);
    super.onDraw(canvas);
  }
}
