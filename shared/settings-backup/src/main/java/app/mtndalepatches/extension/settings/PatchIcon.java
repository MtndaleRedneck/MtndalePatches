package app.mtndalepatches.extension.settings;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/**
 * The icon on the Mtndale Patches row in each app's settings: the puzzle piece of ReVanced Extended, taken from
 * revanced_settings_key_icon.xml (visual/icons/extension) in github.com/inotia00/revanced-patches, GPL-3.0.
 * See NOTICE.
 */
public final class PatchIcon extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float density;
    public PatchIcon(Context context) {
        density = context.getResources().getDisplayMetrics().density;
        // The color of the row's text, as on the ReVanced row, in whichever theme the screen uses.
        TypedArray values = context.obtainStyledAttributes(new int[] {android.R.attr.textColorPrimary});
        paint.setColor(values.getColor(0, 0xFF757575));
        values.recycle();
        path.moveTo(359.846f, 800f);
        path.lineTo(190.769f, 800f);
        path.quadTo(178.481f, 800f, 169.24f, 790.76f);
        path.quadTo(160f, 781.519f, 160f, 769.231f);
        path.lineTo(160f, 600.154f);
        path.quadTo(192.461f, 588.231f, 213.192f, 560.654f);
        path.quadTo(233.923f, 533.077f, 233.923f, 498.538f);
        path.quadTo(233.923f, 464f, 213.192f, 436.808f);
        path.quadTo(192.461f, 409.615f, 160f, 396.923f);
        path.lineTo(160f, 227.846f);
        path.quadTo(160f, 215.558f, 169.24f, 206.317f);
        path.quadTo(178.481f, 197.077f, 190.769f, 197.077f);
        path.lineTo(358.538f, 197.077f);
        path.quadTo(374.154f, 164f, 401.115f, 144.307f);
        path.quadTo(428.077f, 124.615f, 462.308f, 124.615f);
        path.quadTo(496.539f, 124.615f, 523.5f, 144.307f);
        path.quadTo(550.462f, 164f, 566.077f, 197.077f);
        path.lineTo(732.154f, 197.077f);
        path.quadTo(744.442f, 197.077f, 753.683f, 206.317f);
        path.quadTo(762.923f, 215.558f, 762.923f, 227.846f);
        path.lineTo(762.923f, 393.923f);
        path.quadTo(796f, 409.538f, 814.962f, 437.346f);
        path.quadTo(833.923f, 465.154f, 833.923f, 499.385f);
        path.quadTo(833.923f, 533.615f, 814.962f, 559.846f);
        path.quadTo(796f, 586.077f, 762.923f, 601.692f);
        path.lineTo(762.923f, 769.231f);
        path.quadTo(762.923f, 781.519f, 753.683f, 790.76f);
        path.quadTo(744.442f, 800f, 732.154f, 800f);
        path.lineTo(563.077f, 800f);
        path.quadTo(549.615f, 765.077f, 521.627f, 745.577f);
        path.quadTo(493.638f, 726.077f, 461.281f, 726.077f);
        path.quadTo(428.923f, 726.077f, 400.731f, 745.577f);
        path.quadTo(372.538f, 765.077f, 359.846f, 800f);
        path.close();
        path.moveTo(190.769f, 769.231f);
        path.lineTo(343.846f, 769.231f);
        path.quadTo(361.154f, 732.077f, 393.102f, 713.692f);
        path.quadTo(425.05f, 695.308f, 461.487f, 695.308f);
        path.quadTo(497.923f, 695.308f, 529.846f, 713.692f);
        path.quadTo(561.769f, 732.077f, 579.077f, 769.231f);
        path.lineTo(732.154f, 769.231f);
        path.lineTo(732.154f, 575.769f);
        path.lineTo(734.077f, 575.769f);
        path.quadTo(768.693f, 571.154f, 785.923f, 548.923f);
        path.quadTo(803.154f, 526.692f, 803.154f, 499.769f);
        path.quadTo(803.154f, 472.846f, 785.923f, 450.231f);
        path.quadTo(768.693f, 427.616f, 734.077f, 423f);
        path.lineTo(732.154f, 423f);
        path.lineTo(732.154f, 227.846f);
        path.lineTo(538.692f, 227.846f);
        path.lineTo(538.692f, 224.461f);
        path.quadTo(534.077f, 189.846f, 511.846f, 172.615f);
        path.quadTo(489.615f, 155.384f, 462.308f, 155.384f);
        path.quadTo(435f, 155.384f, 412.769f, 172.615f);
        path.quadTo(390.539f, 189.846f, 385.923f, 224.461f);
        path.lineTo(385.923f, 227.846f);
        path.lineTo(190.769f, 227.846f);
        path.lineTo(190.769f, 378.615f);
        path.quadTo(225.842f, 394.893f, 245.267f, 427.694f);
        path.quadTo(264.692f, 460.494f, 264.692f, 498.761f);
        path.quadTo(264.692f, 536.869f, 245.192f, 569.819f);
        path.quadTo(225.692f, 602.769f, 190.769f, 618.462f);
        path.lineTo(190.769f, 769.231f);
        path.close();
    }
    @Override public void draw(Canvas canvas) {
        // The path is drawn in the source's 960 by 960 box.
        float unit = Math.min(getBounds().width(), getBounds().height()) / 960f;
        canvas.save();
        canvas.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
        canvas.scale(unit, unit);
        canvas.translate(-480, -480);
        canvas.drawPath(path, paint);
        canvas.restore();
    }
    @Override public int getIntrinsicWidth() { return Math.round(24 * density); }
    @Override public int getIntrinsicHeight() { return Math.round(24 * density); }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
