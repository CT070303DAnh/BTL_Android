package com.example.myapplication.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

public class BeforeAfterImageView extends AppCompatImageView {

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF destination = new RectF();

    private Bitmap beforeBitmap;
    private Bitmap afterBitmap;
    private float splitRatio = 0.5f;
    private boolean comparisonEnabled;

    public BeforeAfterImageView(Context context) {
        super(context);
        init();
    }

    public BeforeAfterImageView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public BeforeAfterImageView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        dividerPaint.setColor(Color.WHITE);
        dividerPaint.setStrokeWidth(dp(3f));
        dividerPaint.setStyle(Paint.Style.STROKE);
        dividerPaint.setShadowLayer(dp(2f), 0f, 0f, 0x88000000);

        handlePaint.setColor(Color.WHITE);
        handlePaint.setStyle(Paint.Style.FILL);
        handlePaint.setShadowLayer(dp(3f), 0f, dp(1f), 0x99000000);

        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public void showComparison(Bitmap before, Bitmap after) {
        beforeBitmap = before;
        afterBitmap = after;
        comparisonEnabled = beforeBitmap != null && afterBitmap != null;
        splitRatio = 0.5f;
        invalidate();
    }

    public void clearComparison() {
        beforeBitmap = null;
        afterBitmap = null;
        comparisonEnabled = false;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!comparisonEnabled) {
            super.onDraw(canvas);
            return;
        }

        drawCenterCrop(canvas, beforeBitmap);

        float splitX = getWidth() * splitRatio;
        int save = canvas.save();
        canvas.clipRect(splitX, 0f, getWidth(), getHeight());
        drawCenterCrop(canvas, afterBitmap);
        canvas.restoreToCount(save);

        canvas.drawLine(splitX, 0f, splitX, getHeight(), dividerPaint);
        canvas.drawCircle(splitX, getHeight() / 2f, dp(16f), handlePaint);
        canvas.drawLine(splitX - dp(7f), getHeight() / 2f, splitX - dp(2f), getHeight() / 2f, dividerPaint);
        canvas.drawLine(splitX + dp(2f), getHeight() / 2f, splitX + dp(7f), getHeight() / 2f, dividerPaint);
    }

    private void drawCenterCrop(Canvas canvas, Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled() || getWidth() == 0 || getHeight() == 0) {
            return;
        }

        float viewWidth = getWidth();
        float viewHeight = getHeight();
        float scale = Math.max(viewWidth / bitmap.getWidth(), viewHeight / bitmap.getHeight());
        float scaledWidth = bitmap.getWidth() * scale;
        float scaledHeight = bitmap.getHeight() * scale;
        float left = (viewWidth - scaledWidth) / 2f;
        float top = (viewHeight - scaledHeight) / 2f;
        destination.set(left, top, left + scaledWidth, top + scaledHeight);
        canvas.drawBitmap(bitmap, null, destination, bitmapPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!comparisonEnabled) {
            return super.onTouchEvent(event);
        }

        if (event.getAction() == MotionEvent.ACTION_DOWN
                || event.getAction() == MotionEvent.ACTION_MOVE
                || event.getAction() == MotionEvent.ACTION_UP) {
            splitRatio = Math.max(0f, Math.min(1f, event.getX() / Math.max(1f, getWidth())));
            invalidate();
            return true;
        }
        return true;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
