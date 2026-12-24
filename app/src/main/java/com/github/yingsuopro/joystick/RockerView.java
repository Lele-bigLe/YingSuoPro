package com.github.yingsuopro.joystick;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.github.yingsuopro.R;
import com.github.yingsuopro.utils.ThemeHelper;

public class RockerView extends View {
    private Paint outerCirclePaint;
    private Paint outerRingPaint;
    private Paint innerCirclePaint;
    private Paint innerIconPaint;
    /** 内圆中心x坐标 */
    private float innerCenterX;
    /** 内圆中心y坐标 */
    private float innerCenterY;
    /** view中心点x坐标 */
    private float viewCenterX;
    /** view中心点y坐标 */
    private float viewCenterY;
    /** 外圆半径 */
    private int outerCircleRadius;
    /** 内圆半径 */
    private int innerCircleRadius;

    private Bitmap mRockerBitmap = null;
    private boolean isAuto = false;
    private boolean isClick = false;

    private RockerViewClickListener mListener;
    private final Context mContext;

    private Rect srcRect = null;
    private final Rect dstRect = new Rect();

    public RockerView(Context context) {
        super(context);
        mContext = context;
        init();
    }

    public RockerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mContext = context;
        init();
    }

    private void init() {
        outerCirclePaint = new Paint();
        outerCirclePaint.setColor(ContextCompat.getColor(mContext, R.color.surface_container_lowest));
        outerCirclePaint.setAlpha(215);
        outerCirclePaint.setAntiAlias(true);

        outerRingPaint = new Paint();
        outerRingPaint.setColor(ContextCompat.getColor(mContext, R.color.outline_variant));
        outerRingPaint.setAlpha(220);
        outerRingPaint.setStyle(Paint.Style.STROKE);
        outerRingPaint.setStrokeWidth(1f * mContext.getResources().getDisplayMetrics().density);
        outerRingPaint.setAntiAlias(true);

        innerCirclePaint = new Paint();
        innerCirclePaint.setColor(ThemeHelper.colorPrimaryContainer(mContext));
        innerCirclePaint.setAlpha(240);
        innerCirclePaint.setAntiAlias(true);

        innerIconPaint = new Paint();
        innerIconPaint.setAlpha(255);
        innerIconPaint.setAntiAlias(true);
        innerIconPaint.setFilterBitmap(true);
        innerIconPaint.setColorFilter(new PorterDuffColorFilter(
                ThemeHelper.colorOnPrimaryContainer(mContext),
                PorterDuff.Mode.SRC_IN));

        isAuto = true;
        mRockerBitmap = getBitmap(getContext(), R.drawable.ic_lock_close);
        srcRect = new Rect(0, 0, mRockerBitmap.getWidth(), mRockerBitmap.getHeight());
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);

        int width = getMeasuredWidth();
        int height = getMeasuredHeight();
        int size = Math.min(width, height);
        if (size <= 0) {
            size = Math.max(width, height);
        }
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);

        int size = Math.min(w, h);
        if (size <= 0) {
            return;
        }
        viewCenterX = size / 2f;
        viewCenterY = size / 2f;
        outerCircleRadius = size / 2;
        innerCircleRadius = Math.max(1, Math.round(size * 0.22f));
        innerCenterX = viewCenterX;
        innerCenterY = viewCenterY;
        updateIconDstRect();
    }

    private void updateIconDstRect() {
        int iconHalf = Math.max(1, Math.round(innerCircleRadius * 0.52f));
        dstRect.set(
                Math.round(innerCenterX - iconHalf),
                Math.round(innerCenterY - iconHalf),
                Math.round(innerCenterX + iconHalf),
                Math.round(innerCenterY + iconHalf));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (outerCircleRadius <= 0) {
            return;
        }

        float strokeHalf = 0.5f * mContext.getResources().getDisplayMetrics().density;
        canvas.drawCircle(viewCenterX, viewCenterY, outerCircleRadius - strokeHalf, outerCirclePaint);
        canvas.drawCircle(viewCenterX, viewCenterY, outerCircleRadius - strokeHalf, outerRingPaint);
        /* 摇杆的控制部分由两部分组成 */
        canvas.drawCircle(innerCenterX, innerCenterY, innerCircleRadius, innerCirclePaint);
        if (mRockerBitmap != null && srcRect != null) {
            canvas.drawBitmap(mRockerBitmap, srcRect, dstRect, innerIconPaint);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                /* 仅当初始落点在内圆中时才判定为点击切换锁定 */
                if (event.getX() < innerCenterX - innerCircleRadius || event.getX() > innerCenterX + innerCircleRadius
                        || event.getY() < innerCenterY - innerCircleRadius || event.getY() > innerCenterY + innerCircleRadius) {
                    isClick = false;
                    return true;
                }
                isClick = true;
                break;
            case MotionEvent.ACTION_MOVE:
                moveToPosition(event.getX(), event.getY());
                isClick = false;
                break;
            case MotionEvent.ACTION_UP:
                if (isClick) {
                    isClick = false;
                    toggleLockCtrl();
                    invalidate();
                }
                if (!isAuto) {
                    moveToPosition(viewCenterX, viewCenterY);
                }
                performClick();
                break;
            case MotionEvent.ACTION_CANCEL:
                isClick = false;
                if (!isAuto) {
                    moveToPosition(viewCenterX, viewCenterY);
                }
                break;
            default:
                break;
        }

        return true;
    }

    private void moveToPosition(float x, float y) {
        int maxDistance = outerCircleRadius - innerCircleRadius;
        if (maxDistance <= 0) {
            return;
        }
        float distance = (float) Math.hypot(x - viewCenterX, y - viewCenterY);

        if (distance < maxDistance) {
            // 在自由域之内，触摸点实时作为内圆圆心
            innerCenterX = x;
            innerCenterY = y;
        } else {
            // 在自由域之外，内圆圆心在触摸点与外圆圆心的线段上
            innerCenterX = (x - viewCenterX) * maxDistance / distance + viewCenterX;
            innerCenterY = (y - viewCenterY) * maxDistance / distance + viewCenterY;
        }

        updateIconDstRect();
        invalidate();

        if (mListener != null) {
            double angle = Math.toDegrees(Math.atan2((innerCenterX - viewCenterX), (innerCenterY - viewCenterY))) - 90;
            double r = Math.hypot(innerCenterX - viewCenterX, innerCenterY - viewCenterY) / maxDistance;
            mListener.clickAngleInfo(true, angle, r);
        }
    }

    private static Bitmap getBitmap(VectorDrawable vectorDrawable) {
        Bitmap bitmap = Bitmap.createBitmap(vectorDrawable.getIntrinsicWidth(),
                vectorDrawable.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        vectorDrawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        vectorDrawable.draw(canvas);
        return bitmap;
    }

    private static Bitmap getBitmap(Context context, int drawableId) {
        Drawable drawable = ContextCompat.getDrawable(context, drawableId);
        if (drawable instanceof BitmapDrawable) {
            return BitmapFactory.decodeResource(context.getResources(), drawableId);
        } else if (drawable instanceof VectorDrawable) {
            return getBitmap((VectorDrawable) drawable);
        } else {
            throw new IllegalArgumentException("unsupported drawable type");
        }
    }

    private void toggleLockCtrl() {
        isAuto = !isAuto;

        Bitmap bitmap = getBitmap(getContext(), isAuto ? R.drawable.ic_lock_close : R.drawable.ic_lock_open);
        if (mRockerBitmap != null) {
            mRockerBitmap.recycle();
        }
        mRockerBitmap = bitmap;
        srcRect = new Rect(0, 0, mRockerBitmap.getWidth(), mRockerBitmap.getHeight());
        updateIconDstRect();
    }

    public void setListener(RockerViewClickListener mListener) {
        this.mListener = mListener;
    }

    public interface RockerViewClickListener {
        /**
         * 点击的角度信息
         */
        void clickAngleInfo(boolean auto, double angle, double r);
    }
}
