package com.limelight.utils;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import com.limelight.R;

/**
 * What the app's own window shows while a stream is on a PICO headset.
 *
 * The picture itself is in the stereo screen window, so this view has nothing to show but a
 * line saying so. It is a SurfaceView only because that is what the stream container expects
 * to be handed; touch, mouse and keys on it reach the stream exactly as on any other device.
 *
 * Where the picture is in the app's own window (PicoHost) there is nothing to say, and nothing
 * is drawn: a SurfaceView's surface stays in sight when the views above it are made invisible.
 */
final class PicoStreamView extends SurfaceView implements SurfaceHolder.Callback {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final boolean clear;

    /** @param clear the picture is in this very window: draw nothing at all */
    PicoStreamView(Context context, boolean clear) {
        super(context);
        this.clear = clear;
        if (clear) {
            getHolder().setFormat(android.graphics.PixelFormat.TRANSLUCENT);
        }
        paint.setColor(Color.LTGRAY);
        paint.setTextAlign(Paint.Align.CENTER);
        getHolder().addCallback(this);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        Canvas canvas = null;
        try {
            canvas = holder.lockCanvas();
            if (canvas == null) {
                return;
            }
            if (clear) {
                canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR);
                return;
            }
            canvas.drawColor(Color.BLACK);
            paint.setTextSize(Math.max(24f, height / 22f));
            String[] lines = getResources().getString(R.string.pico_stream_view_hint).split("\n");
            float lineHeight = paint.getTextSize() * 1.5f;
            float y = height / 2f - lineHeight * (lines.length - 1) / 2f;
            for (String line : lines) {
                canvas.drawText(line, width / 2f, y, paint);
                y += lineHeight;
            }
        } catch (Throwable ignored) {
            // A hint that could not be drawn is not worth a stream.
        } finally {
            if (canvas != null) {
                try {
                    holder.unlockCanvasAndPost(canvas);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
    }
}
