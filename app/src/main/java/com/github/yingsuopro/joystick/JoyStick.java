package com.github.yingsuopro.joystick;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SimpleAdapter;
import android.widget.TextView;
import android.widget.SearchView;

import androidx.preference.PreferenceManager;

import com.baidu.mapapi.map.BaiduMap;
import com.baidu.mapapi.map.MapPoi;
import com.baidu.mapapi.map.MapStatus;
import com.baidu.mapapi.map.MapStatusUpdateFactory;
import com.baidu.mapapi.map.MapView;
import com.baidu.mapapi.map.MarkerOptions;
import com.baidu.mapapi.map.MyLocationData;
import com.baidu.mapapi.model.LatLng;
import com.baidu.mapapi.search.core.SearchResult;
import com.baidu.mapapi.search.sug.SuggestionResult;
import com.baidu.mapapi.search.sug.SuggestionSearch;
import com.baidu.mapapi.search.sug.SuggestionSearchOption;
import com.github.yingsuopro.database.DataBaseHistoryLocation;
import com.github.yingsuopro.HistoryActivity;
import com.github.yingsuopro.MainActivity;
import com.github.yingsuopro.R;
import com.github.yingsuopro.utils.ThemeHelper;
import com.github.yingsuopro.utils.GoUtils;
import com.github.yingsuopro.utils.MapUtils;
import com.github.yingsuopro.utils.PlaceSearchHelper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class JoyStick extends View {
    private static final int DivGo = 1000;    /* 移动的时间间隔，单位 ms */
    private static final int WINDOW_TYPE_JOYSTICK = 0;
    private static final int WINDOW_TYPE_MAP = 1;
    private static final int WINDOW_TYPE_HISTORY = 2;
    private static final int WINDOW_FLAGS_DEFAULT = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE      // 不添加这个将导致游戏无法启动（MIUI12）,添加之后导致键盘无法显示
            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
    private static final int WINDOW_FLAGS_FOCUSABLE = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

    private final Context mContext;
    private WindowManager.LayoutParams mWindowParamCurrent;
    private WindowManager mWindowManager;
    private int mCurWin = WINDOW_TYPE_JOYSTICK;
    private int mJoystickX;
    private int mJoystickY;
    private final LayoutInflater inflater;
    private boolean isWalk;
    private ImageButton btnWalk;
    private boolean isRun;
    private ImageButton btnRun;
    private boolean isBike;
    private ImageButton btnBike;
    private JoyStickClickListener mListener;

    // 移动
    private View mJoystickLayout;
    private GoUtils.TimeCount mTimer;
    private boolean isMove;
    private double mSpeed = 1.2;        /* 默认的速度，单位 m/s */
    private double mAltitude = 55.0;
    private double mAngle = 0;
    private double mR = 0;
    private double disLng = 0;
    private double disLat = 0;
    private final SharedPreferences sharedPreferences;
    /* 历史记录悬浮窗相关 */
    private FrameLayout mHistoryLayout;
    private final List<Map<String, Object>> mAllRecord = new ArrayList<> ();
    private TextView noRecordText;
    private ListView mRecordListView;
    /* 地图悬浮窗相关 */
    private FrameLayout mMapLayout;
    private MapView mMapView;
    private BaiduMap mBaiduMap;
    private LatLng mCurMapLngLat;
    private LatLng mMarkMapLngLat;
    private SuggestionSearch mSuggestionSearch;
    private ListView mSearchList;
    private LinearLayout mSearchLayout;
    private final Handler mSearchHandler = new Handler(Looper.getMainLooper());
    private Runnable mSearchRunnable;
    private Runnable mBaiduTimeoutRunnable;
    private String mPendingSearchKeyword = null;

    public JoyStick(Context context) {
        super(context);
        this.mContext = context;

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(mContext);

        initWindowManager();

        inflater = LayoutInflater.from(mContext);

        if (inflater != null) {
            initJoyStickView();

            initJoyStickMapView();

            initHistoryView();
        }
    }

    public JoyStick(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        this.mContext = context;

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(mContext);

        initWindowManager();

        inflater = LayoutInflater.from(mContext);

        if (inflater != null) {
            initJoyStickView();

            initJoyStickMapView();

            initHistoryView();
        }
    }

    public JoyStick(Context context, AttributeSet attrs) {
        super(context, attrs);
        this.mContext = context;

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(mContext);

        initWindowManager();

        inflater = LayoutInflater.from(mContext);

        if (inflater != null) {
            initJoyStickView();

            initJoyStickMapView();

            initHistoryView();
        }
    }

    public void setCurrentPosition(double lng, double lat, double alt) {
        double[] lngLat = MapUtils.wgs2bd09(lng, lat);
        mCurMapLngLat = new LatLng(lngLat[1], lngLat[0]);
        mAltitude = alt;

        resetBaiduMap();
    }

    public void show() {
        switch (mCurWin) {
            case WINDOW_TYPE_MAP:
                if (mJoystickLayout.getParent() != null) {
                    mWindowManager.removeView(mJoystickLayout);
                }
                if (mHistoryLayout.getParent() != null) {
                    mWindowManager.removeView(mHistoryLayout);
                }
                if (mMapLayout.getParent() == null) {
                    prepareWindowParamsFor(WINDOW_TYPE_MAP);
                    resetBaiduMap();
                    mWindowManager.addView(mMapLayout, mWindowParamCurrent);
                }
                break;
            case WINDOW_TYPE_HISTORY:
                if (mMapLayout.getParent() != null) {
                    mWindowManager.removeView(mMapLayout);
                }
                if (mJoystickLayout.getParent() != null) {
                    mWindowManager.removeView(mJoystickLayout);
                }
                if (mHistoryLayout.getParent() == null) {
                    fetchAllRecord();
                    showHistory(mAllRecord);
                    prepareWindowParamsFor(WINDOW_TYPE_HISTORY);
                    mWindowManager.addView(mHistoryLayout, mWindowParamCurrent);
                }
                break;
            case WINDOW_TYPE_JOYSTICK:
                if (mMapLayout.getParent() != null) {
                    mWindowManager.removeView(mMapLayout);
                }
                if (mHistoryLayout.getParent() != null) {
                    mWindowManager.removeView(mHistoryLayout);
                }
                if (isJoystickDisabled()) {
                    if (mJoystickLayout.getParent() != null) {
                        mWindowManager.removeViewImmediate(mJoystickLayout);
                    }
                    break;
                }
                if (mJoystickLayout.getParent() == null) {
                    prepareWindowParamsFor(WINDOW_TYPE_JOYSTICK);
                    mWindowManager.addView(mJoystickLayout, mWindowParamCurrent);
                }
                break;
        }
    }

    public void hide() {
        if (mMapLayout.getParent() != null) {
            mWindowManager.removeViewImmediate(mMapLayout);
        }

        if (mJoystickLayout.getParent() != null) {
            mWindowManager.removeViewImmediate(mJoystickLayout);
        }

        if (mHistoryLayout.getParent() != null) {
            mWindowManager.removeViewImmediate(mHistoryLayout);
        }
    }

    public void destroy() {
        sharedPreferences.unregisterOnSharedPreferenceChangeListener(mPrefListener);
        if (mTimer != null) {
            mTimer.cancel();
        }
        mSearchHandler.removeCallbacksAndMessages(null);
        if (mSuggestionSearch != null) {
            mSuggestionSearch.destroy();
        }
        if (mMapLayout.getParent() != null) {
            mWindowManager.removeViewImmediate(mMapLayout);
        }

        if (mJoystickLayout.getParent() != null) {
            mWindowManager.removeViewImmediate(mJoystickLayout);
        }

        if (mHistoryLayout.getParent() != null) {
            mWindowManager.removeViewImmediate(mHistoryLayout);
        }

        mBaiduMap.setMyLocationEnabled(false);
        mMapView.onDestroy();
    }

    public void setListener(JoyStickClickListener mListener) {
        this.mListener = mListener;
    }

    private void initWindowManager() {
        mWindowManager = (WindowManager) mContext.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        mJoystickX = dpToPx(16);
        mJoystickY = Math.max(dpToPx(96), dm.heightPixels / 3);

        mWindowParamCurrent = new WindowManager.LayoutParams();
        mWindowParamCurrent.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        mWindowParamCurrent.format = PixelFormat.RGBA_8888;
        mWindowParamCurrent.flags = WINDOW_FLAGS_DEFAULT;
        mWindowParamCurrent.gravity = Gravity.START | Gravity.TOP;
        mWindowParamCurrent.width = WindowManager.LayoutParams.WRAP_CONTENT;
        mWindowParamCurrent.height = WindowManager.LayoutParams.WRAP_CONTENT;
        mWindowParamCurrent.x = mJoystickX;
        mWindowParamCurrent.y = mJoystickY;
    }

    private int dpToPx(int dp) {
        return Math.round(dp * mContext.getResources().getDisplayMetrics().density);
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }

    private void prepareWindowParamsFor(int windowType) {
        DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;
        mWindowParamCurrent.flags = WINDOW_FLAGS_DEFAULT;

        if (windowType == WINDOW_TYPE_JOYSTICK) {
            mWindowParamCurrent.width = WindowManager.LayoutParams.WRAP_CONTENT;
            mWindowParamCurrent.height = WindowManager.LayoutParams.WRAP_CONTENT;
            int viewW = mJoystickLayout != null && mJoystickLayout.getWidth() > 0
                    ? mJoystickLayout.getWidth() : dpToPx(104);
            int viewH = mJoystickLayout != null && mJoystickLayout.getHeight() > 0
                    ? mJoystickLayout.getHeight() : dpToPx(172);
            mJoystickX = clamp(mJoystickX, 0, Math.max(0, screenW - viewW));
            mJoystickY = clamp(mJoystickY, 0, Math.max(0, screenH - viewH));
            mWindowParamCurrent.x = mJoystickX;
            mWindowParamCurrent.y = mJoystickY;
        } else {
            int desiredW = mContext.getResources().getDimensionPixelSize(R.dimen.joystick_popup_width);
            int desiredH = mContext.getResources().getDimensionPixelSize(R.dimen.joystick_popup_height);
            int popupW = Math.min(desiredW, (int) (screenW * 0.88f));
            int popupH = Math.min(desiredH, (int) (screenH * 0.68f));
            mWindowParamCurrent.width = popupW;
            mWindowParamCurrent.height = popupH;
            mWindowParamCurrent.x = Math.max(0, (screenW - popupW) / 2);
            mWindowParamCurrent.y = clamp((screenH - popupH) / 3, dpToPx(36), Math.max(dpToPx(36), screenH - popupH));
        }
    }

    private void updateWindowFlags(View targetView, int flags) {
        mWindowParamCurrent.flags = flags;
        if (targetView != null && targetView.getParent() != null) {
            mWindowManager.updateViewLayout(targetView, mWindowParamCurrent);
        }
    }

    @SuppressLint("InflateParams")
    private void initJoyStickView() {
        /* 移动计时器 */
        mTimer = new GoUtils.TimeCount(DivGo, DivGo);
        mTimer.setListener(new GoUtils.TimeCount.TimeCountListener() {
            @Override
            public void onTick(long millisUntilFinished) {

            }

            @Override
            public void onFinish() {
                // 注意：这里的 x y 与 圆中角度的对应问题（以 X 轴正向为 0 度）且转换为 km
                disLng = mSpeed * (double)(DivGo / 1000) * mR * Math.cos(mAngle * 2 * Math.PI / 360) / 1000;// 注意安卓中的三角函数使用的是弧度
                disLat = mSpeed * (double)(DivGo / 1000) * mR * Math.sin(mAngle * 2 * Math.PI / 360) / 1000;// 注意安卓中的三角函数使用的是弧度
                mListener.onMoveInfo(mSpeed, disLng, disLat, 90.0F-mAngle);
                mTimer.start();
            }
        });
        // 获取参数区设置的速度
        try {
            mSpeed = Double.parseDouble(sharedPreferences.getString("setting_walk", getResources().getString(R.string.setting_walk_default)));
        } catch (NumberFormatException e) {  // GOOD: The exception is caught.
            mSpeed = 1.2;
        }
        mJoystickLayout = inflater.inflate(R.layout.joystick, null);

        /* 整个摇杆拖动事件处理 */
        mJoystickLayout.setOnTouchListener(new JoyStickOnTouchListener());

        /* 位置按钮点击事件处理 */
        ImageButton btnPosition = mJoystickLayout.findViewById(R.id.joystick_position);
        btnPosition.setOnClickListener(v -> {
            if (mMapLayout.getParent() == null) {
                mCurWin = WINDOW_TYPE_MAP;
                show();
            }
        });

        /* 历史按钮点击事件处理 */
        ImageButton btnHistory = mJoystickLayout.findViewById(R.id.joystick_history);
        btnHistory.setOnClickListener(v -> {
            if (mHistoryLayout.getParent() == null) {
                mCurWin = WINDOW_TYPE_HISTORY;
                show();
            }
        });

        /* 步行按键的点击处理 */
        btnWalk = mJoystickLayout.findViewById(R.id.joystick_walk);
        btnWalk.setOnClickListener(v -> {
            if (!isWalk) {
                btnWalk.setColorFilter(ThemeHelper.colorPrimary(mContext));
                isWalk = true;
                btnRun.setColorFilter(getResources().getColor(R.color.muted, mContext.getTheme()));
                isRun = false;
                btnBike.setColorFilter(getResources().getColor(R.color.muted, mContext.getTheme()));
                isBike = false;
                try {
                    mSpeed = Double.parseDouble(sharedPreferences.getString("setting_walk", getResources().getString(R.string.setting_walk_default)));
                } catch (NumberFormatException e) {  // GOOD: The exception is caught.
                    mSpeed = 1.2;
                }
            }
        });
        /* 默认为步行 */
        isWalk = true;
        btnWalk.setColorFilter(ThemeHelper.colorPrimary(mContext));
        /* 跑步按键的点击处理 */
        isRun = false;
        btnRun = mJoystickLayout.findViewById(R.id.joystick_run);
        btnRun.setOnClickListener(v -> {
            if (!isRun) {
                btnRun.setColorFilter(ThemeHelper.colorPrimary(mContext));
                isRun = true;
                btnWalk.setColorFilter(getResources().getColor(R.color.muted, mContext.getTheme()));
                isWalk = false;
                btnBike.setColorFilter(getResources().getColor(R.color.muted, mContext.getTheme()));
                isBike = false;
                try {
                    mSpeed = Double.parseDouble(sharedPreferences.getString("setting_run", getResources().getString(R.string.setting_run_default)));
                } catch (NumberFormatException e) {  // GOOD: The exception is caught.
                    mSpeed = 3.6;
                }
            }
        });
        /* 自行车按键的点击处理 */
        isBike = false;
        btnBike = mJoystickLayout.findViewById(R.id.joystick_bike);
        btnBike.setOnClickListener(v -> {
            if (!isBike) {
                btnBike.setColorFilter(ThemeHelper.colorPrimary(mContext));
                isBike = true;
                btnWalk.setColorFilter(getResources().getColor(R.color.muted, mContext.getTheme()));
                isWalk = false;
                btnRun.setColorFilter(getResources().getColor(R.color.muted, mContext.getTheme()));
                isRun = false;
                try {
                    mSpeed = Double.parseDouble(sharedPreferences.getString("setting_bike", getResources().getString(R.string.setting_bike_default)));
                } catch (NumberFormatException e) {  // GOOD: The exception is caught.
                    mSpeed = 10.0;
                }
            }
        });
        /* 方向键点击处理 */
        RockerView rckView = mJoystickLayout.findViewById(R.id.joystick_rocker);
        rckView.setListener(this::processDirection);

        /* 方向键点击处理 */
        ButtonView btnView = mJoystickLayout.findViewById(R.id.joystick_button);
        btnView.setListener(this::processDirection);

        /* 这里用来决定摇杆类型：0 圆形、1 按键、2 关闭 */
        updateJoystickTypeVisibility();

        sharedPreferences.registerOnSharedPreferenceChangeListener(mPrefListener);
    }

    private boolean isJoystickDisabled() {
        return "2".equals(sharedPreferences.getString("setting_joystick_type", "2"));
    }

    private void updateJoystickTypeVisibility() {
        if (mJoystickLayout == null) {
            return;
        }
        RockerView rckView = mJoystickLayout.findViewById(R.id.joystick_rocker);
        ButtonView btnView = mJoystickLayout.findViewById(R.id.joystick_button);
        String type = sharedPreferences.getString("setting_joystick_type", "2");
        if ("0".equals(type)) {
            rckView.setVisibility(VISIBLE);
            btnView.setVisibility(GONE);
        } else if ("1".equals(type)) {
            rckView.setVisibility(GONE);
            btnView.setVisibility(VISIBLE);
        } else {
            rckView.setVisibility(GONE);
            btnView.setVisibility(GONE);
        }
        mJoystickLayout.requestLayout();
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener =
            (prefs, key) -> {
                if (!"setting_joystick_type".equals(key)) {
                    return;
                }
                updateJoystickTypeVisibility();
                if (isJoystickDisabled()) {
                    if (mJoystickLayout.getParent() != null) {
                        mWindowManager.removeViewImmediate(mJoystickLayout);
                    }
                } else if (mCurWin == WINDOW_TYPE_JOYSTICK && mJoystickLayout.getParent() == null) {
                    show();
                }
            };

    private void processDirection(boolean auto, double angle, double r) {
        if (r <= 0) {
            mTimer.cancel();
            isMove = false;
        } else {
            mAngle = angle;
            mR = r;
            if (auto) {
                if (!isMove) {
                    mTimer.start();
                    isMove = true;
                }
            } else {
                mTimer.cancel();
                isMove = false;
                // 注意：这里的 x y 与 圆中角度的对应问题（以 X 轴正向为 0 度）且转换为 km
                disLng = mSpeed * (double)(DivGo / 1000) * mR * Math.cos(mAngle * 2 * Math.PI / 360) / 1000;// 注意安卓中的三角函数使用的是弧度
                disLat = mSpeed * (double)(DivGo / 1000) * mR * Math.sin(mAngle * 2 * Math.PI / 360) / 1000;// 注意安卓中的三角函数使用的是弧度
                mListener.onMoveInfo(mSpeed, disLng, disLat, 90.0F-mAngle);
            }
        }
    }

    private class JoyStickOnTouchListener implements OnTouchListener {
        private int x;
        private int y;

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    x = (int) event.getRawX();
                    y = (int) event.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int nowX = (int) event.getRawX();
                    int nowY = (int) event.getRawY();
                    int movedX = nowX - x;
                    int movedY = nowY - y;
                    x = nowX;
                    y = nowY;

                    DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
                    int maxX = Math.max(0, dm.widthPixels - view.getWidth());
                    int maxY = Math.max(0, dm.heightPixels - view.getHeight());
                    mWindowParamCurrent.x = clamp(mWindowParamCurrent.x + movedX, 0, maxX);
                    mWindowParamCurrent.y = clamp(mWindowParamCurrent.y + movedY, 0, maxY);
                    if (view == mJoystickLayout) {
                        mJoystickX = mWindowParamCurrent.x;
                        mJoystickY = mWindowParamCurrent.y;
                    }
                    if (view.getParent() != null) {
                        mWindowManager.updateViewLayout(view, mWindowParamCurrent);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    view.performClick();
                    return true;
                default:
                    return false;
            }
        }
    }

    public interface JoyStickClickListener {
        void onMoveInfo(double speed, double disLng, double disLat, double angle);
        void onPositionInfo(double lng, double lat, double alt);
    }


    @SuppressLint({"InflateParams", "ClickableViewAccessibility"})
    private void initJoyStickMapView() {
        mMapLayout = (FrameLayout)inflater.inflate(R.layout.joystick_map, null);
        mMapLayout.setOnTouchListener(new JoyStickOnTouchListener());

        mSearchList = mMapLayout.findViewById(R.id.map_search_list_view);
        mSearchLayout = mMapLayout.findViewById(R.id.map_search_linear);
        mSuggestionSearch = SuggestionSearch.newInstance();
        mSuggestionSearch.setOnGetSuggestionResultListener(suggestionResult -> {
            if (mBaiduTimeoutRunnable != null) {
                mSearchHandler.removeCallbacks(mBaiduTimeoutRunnable);
                mBaiduTimeoutRunnable = null;
            }

            if (suggestionResult != null
                    && suggestionResult.error == SearchResult.ERRORNO.NO_ERROR
                    && suggestionResult.getAllSuggestions() != null) {
                List<Map<String, Object>> data = getMapList(suggestionResult);
                if (!data.isEmpty()) {
                    showSearchResults(data);
                    return;
                }
            }

            if (suggestionResult != null && suggestionResult.error != null) {
                if (suggestionResult.error == SearchResult.ERRORNO.KEY_ERROR
                        || suggestionResult.error == SearchResult.ERRORNO.PERMISSION_UNFINISHED
                        || suggestionResult.error == SearchResult.ERRORNO.NO_ADVANCED_PERMISSION
                        || suggestionResult.error == SearchResult.ERRORNO.REQUEST_ERROR) {
                    PlaceSearchHelper.markBaiduUnavailable();
                }
            }

            if (mPendingSearchKeyword != null) {
                searchWithFallback(mPendingSearchKeyword);
            }
        });
        mSearchList.setOnItemClickListener((parent, view, position, id) -> {
            mSearchLayout.setVisibility(View.GONE);

            String lng = ((TextView) view.findViewById(R.id.poi_longitude)).getText().toString();
            String lat = ((TextView) view.findViewById(R.id.poi_latitude)).getText().toString();
            markBaiduMap(new LatLng(Double.parseDouble(lat), Double.parseDouble(lng)));
        });

        TextView tips = mMapLayout.findViewById(R.id.joystick_map_tips);
        SearchView mSearchView = mMapLayout.findViewById(R.id.joystick_map_searchView);
        mSearchView.setOnSearchClickListener(v -> {
            tips.setVisibility(GONE);

            // 特殊处理：这里让搜索框获取焦点，以显示输入法
            updateWindowFlags(mMapLayout, WINDOW_FLAGS_FOCUSABLE);
        });
        mSearchView.setOnCloseListener(() -> {
            tips.setVisibility(VISIBLE);
            mSearchLayout.setVisibility(GONE);

            // 关闭时清除焦点
            updateWindowFlags(mMapLayout, WINDOW_FLAGS_DEFAULT);

            return false;       /* 这里必须返回false，否则需要自行处理搜索框的折叠 */
        });
        mSearchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                if (query != null && !query.trim().isEmpty()) {
                    cancelScheduledSearch();
                    performSearch(query.trim());
                }
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                if (newText != null && !newText.trim().isEmpty()) {
                    scheduleSearch(newText.trim());
                } else {
                    cancelScheduledSearch();
                    mSearchLayout.setVisibility(GONE);
                }

                return true;
            }
        });

        ImageButton btnGo = mMapLayout.findViewById(R.id.btnGo);
        btnGo.setOnClickListener(v -> {
            // 关闭时清除焦点
            updateWindowFlags(mMapLayout, WINDOW_FLAGS_DEFAULT);

            tips.setVisibility(VISIBLE);
            mSearchView.clearFocus();
            mSearchView.onActionViewCollapsed();

            if (mMarkMapLngLat == null) {
                GoUtils.DisplayToast(mContext, getResources().getString(R.string.app_error_location));
            } else {
                if (mCurMapLngLat != mMarkMapLngLat) {
                    mCurMapLngLat = mMarkMapLngLat;
                    mMarkMapLngLat = null;

                    double[] lngLat = MapUtils.bd2wgs(mCurMapLngLat.longitude, mCurMapLngLat.latitude);
                    mListener.onPositionInfo(lngLat[0], lngLat[1], mAltitude);

                    resetBaiduMap();

                    GoUtils.DisplayToast(mContext, getResources().getString(R.string.app_location_ok));
                }
            }
        });
        btnGo.setColorFilter(ThemeHelper.colorPrimary(mContext));

        ImageButton btnClose = mMapLayout.findViewById(R.id.map_close);
        btnClose.setOnClickListener(v -> {
            // 关闭时清除焦点
            mWindowParamCurrent.flags = WINDOW_FLAGS_DEFAULT;

            tips.setVisibility(VISIBLE);
            mSearchLayout.setVisibility(GONE);
            mSearchView.clearFocus();
            mSearchView.onActionViewCollapsed();

            mCurWin = WINDOW_TYPE_JOYSTICK;
            show();
        });

        ImageButton btnBack = mMapLayout.findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> resetBaiduMap());
        btnBack.setColorFilter(ThemeHelper.colorPrimary(mContext));

        initBaiduMap();
    }

    /* 输入停止 350ms 后再发起搜索，避免每敲一个字都请求一次网络 */
    private void scheduleSearch(final String keyword) {
        cancelScheduledSearch();
        mPendingSearchKeyword = keyword;
        if (mBaiduTimeoutRunnable != null) {
            mSearchHandler.removeCallbacks(mBaiduTimeoutRunnable);
            mBaiduTimeoutRunnable = null;
        }
        mSearchRunnable = () -> performSearch(keyword);
        mSearchHandler.postDelayed(mSearchRunnable, 350);
    }

    private void cancelScheduledSearch() {
        if (mSearchRunnable != null) {
            mSearchHandler.removeCallbacks(mSearchRunnable);
            mSearchRunnable = null;
        }
    }

    /* 优先使用百度地点建议；百度 AK 不可用或超时时自动切换到开源 OSM 搜索 */
    private void performSearch(final String keyword) {
        mPendingSearchKeyword = keyword;

        if (mBaiduTimeoutRunnable != null) {
            mSearchHandler.removeCallbacks(mBaiduTimeoutRunnable);
            mBaiduTimeoutRunnable = null;
        }

        if (PlaceSearchHelper.isBaiduAvailable()) {
            try {
                String city = TextUtils.isEmpty(MainActivity.mCurrentCity) ? "全国" : MainActivity.mCurrentCity;
                mSuggestionSearch.requestSuggestion(new SuggestionSearchOption()
                        .keyword(keyword)
                        .city(city));

                mBaiduTimeoutRunnable = () -> {
                    if (keyword.equals(mPendingSearchKeyword)) {
                        PlaceSearchHelper.markBaiduUnavailable();
                        searchWithFallback(keyword);
                    }
                };
                mSearchHandler.postDelayed(mBaiduTimeoutRunnable, 1800);
                return;
            } catch (Exception e) {
                PlaceSearchHelper.markBaiduUnavailable();
            }
        }

        searchWithFallback(keyword);
    }

    private void searchWithFallback(final String keyword) {
        PlaceSearchHelper.searchFallback(mContext, keyword, items -> {
            if (!keyword.equals(mPendingSearchKeyword)) {
                return;
            }
            if (items.isEmpty()) {
                mSearchLayout.setVisibility(GONE);
                GoUtils.DisplayToast(mContext, getResources().getString(R.string.app_search_null));
                return;
            }

            List<Map<String, Object>> data = new ArrayList<>();
            for (PlaceSearchHelper.Poi poi : items) {
                Map<String, Object> poiItem = new HashMap<>();
                poiItem.put(MainActivity.POI_NAME, poi.name);
                poiItem.put(MainActivity.POI_ADDRESS, poi.address);
                poiItem.put(MainActivity.POI_LONGITUDE, String.valueOf(poi.longitude));
                poiItem.put(MainActivity.POI_LATITUDE, String.valueOf(poi.latitude));
                data.add(poiItem);
            }
            showSearchResults(data);
        });
    }

    private void showSearchResults(List<Map<String, Object>> data) {
        if (mSearchList == null || data == null || data.isEmpty()) {
            return;
        }
        SimpleAdapter simAdapt = new SimpleAdapter(
                mContext,
                data,
                R.layout.search_poi_item,
                new String[] {MainActivity.POI_NAME, MainActivity.POI_ADDRESS, MainActivity.POI_LONGITUDE, MainActivity.POI_LATITUDE},
                new int[] {R.id.poi_name, R.id.poi_address, R.id.poi_longitude, R.id.poi_latitude});
        mSearchList.setAdapter(simAdapt);
        mSearchLayout.setVisibility(View.VISIBLE);
    }

    private static List<Map<String, Object>> getMapList(SuggestionResult suggestionResult) {
        List<Map<String, Object>> data = new ArrayList<>();
        if (suggestionResult == null || suggestionResult.getAllSuggestions() == null) {
            return data;
        }
        int retCnt = suggestionResult.getAllSuggestions().size();

        for (int i = 0; i < retCnt; i++) {
            SuggestionResult.SuggestionInfo info = suggestionResult.getAllSuggestions().get(i);
            if (info == null || info.pt == null || TextUtils.isEmpty(info.key)) {
                continue;
            }

            String city = info.city == null ? "" : info.city;
            String district = info.district == null ? "" : info.district;

            Map<String, Object> poiItem = new HashMap<>();
            poiItem.put(MainActivity.POI_NAME, info.key);
            poiItem.put(MainActivity.POI_ADDRESS, (city + " " + district).trim());
            poiItem.put(MainActivity.POI_LONGITUDE, "" + info.pt.longitude);
            poiItem.put(MainActivity.POI_LATITUDE, "" + info.pt.latitude);
            data.add(poiItem);
        }
        return data;
    }

    private void initBaiduMap() {
        mMapView = mMapLayout.findViewById(R.id.map_joystick);
        mMapView.showZoomControls(false);
        mBaiduMap = mMapView.getMap();
        mBaiduMap.setMapType(BaiduMap.MAP_TYPE_NORMAL);
        mBaiduMap.setMyLocationEnabled(true);

        mBaiduMap.setOnMapTouchListener(event -> {

        });

        mBaiduMap.setOnMapClickListener(new BaiduMap.OnMapClickListener() {
            /**
             * 单击地图
             */
            @Override
            public void onMapClick(LatLng point) {
                markBaiduMap(point);
            }

            /**
             * 单击地图中的POI点
             */
            @Override
            public void onMapPoiClick(MapPoi poi) {
                markBaiduMap(poi.getPosition());
            }
        });

        mBaiduMap.setOnMapLongClickListener(new BaiduMap.OnMapLongClickListener() {
            /**
             * 长按地图
             */
            @Override
            public void onMapLongClick(LatLng point) {
                markBaiduMap(point);
            }
        });

        mBaiduMap.setOnMapDoubleClickListener(new BaiduMap.OnMapDoubleClickListener() {
            /**
             * 双击地图
             */
            @Override
            public void onMapDoubleClick(LatLng point) {
                markBaiduMap(point);
            }
        });
    }

    private void resetBaiduMap() {
        if (mBaiduMap == null || mCurMapLngLat == null) {
            return;
        }
        mBaiduMap.clear();

        MyLocationData locData = new MyLocationData.Builder()
                .latitude(mCurMapLngLat.latitude)
                .longitude(mCurMapLngLat.longitude)
                .build();
        mBaiduMap.setMyLocationData(locData);

        MapStatus.Builder builder = new MapStatus.Builder();
        builder.target(mCurMapLngLat).zoom(18.0f);
        mBaiduMap.animateMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()));
    }

    private void markBaiduMap(LatLng latLng) {
        mMarkMapLngLat = latLng;

        MarkerOptions ooA = new MarkerOptions().position(latLng).icon(MainActivity.mMapIndicator).anchor(0.5f, 0.5f);
        mBaiduMap.clear();
        mBaiduMap.addOverlay(ooA);

        MapStatus.Builder builder = new MapStatus.Builder();
        builder.target(latLng).zoom(18.0f);
        mBaiduMap.animateMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()));
    }


    @SuppressLint({"InflateParams", "ClickableViewAccessibility"})
    private void initHistoryView() {
        mHistoryLayout = (FrameLayout)inflater.inflate(R.layout.joystick_history, null);
        mHistoryLayout.setOnTouchListener(new JoyStickOnTouchListener());

        TextView tips = mHistoryLayout.findViewById(R.id.joystick_his_tips);
        SearchView mSearchView = mHistoryLayout.findViewById(R.id.joystick_his_searchView);
        mSearchView.setOnSearchClickListener(v -> {
            tips.setVisibility(GONE);

            // 特殊处理：这里让搜索框获取焦点，以显示输入法
            updateWindowFlags(mHistoryLayout, WINDOW_FLAGS_FOCUSABLE);
        });
        mSearchView.setOnCloseListener(() -> {
            tips.setVisibility(VISIBLE);

            // 关闭时清除焦点
            updateWindowFlags(mHistoryLayout, WINDOW_FLAGS_DEFAULT);

            return false;       /* 这里必须返回false，否则需要自行处理搜索框的折叠 */
        });
        mSearchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {// 当点击搜索按钮时触发该方法
                return false;
            }

            @Override
            public boolean onQueryTextChange(String newText) {// 当搜索内容改变时触发该方法
                if (TextUtils.isEmpty(newText)) {
                    showHistory(mAllRecord);
                } else {
                    List<Map<String, Object>> searchRet = new ArrayList<>();
                    for (int i = 0; i < mAllRecord.size(); i++) {
                        Map<String, Object> row = mAllRecord.get(i);
                        if (GoUtils.matchesHistoryQuery(row, newText,
                                HistoryActivity.KEY_LOCATION, HistoryActivity.KEY_TIME,
                                HistoryActivity.KEY_LNG_LAT_WGS, HistoryActivity.KEY_LNG_LAT_CUSTOM)) {
                            searchRet.add(row);
                        }
                    }

                    if (searchRet.size() > 0) {
                        showHistory(searchRet);
                    } else {
                        GoUtils.DisplayToast(mContext, getResources().getString(R.string.app_search_null));
                        showHistory(mAllRecord);
                    }
                }

                return false;
            }
        });

        noRecordText = mHistoryLayout.findViewById(R.id.joystick_his_record_no_textview);
        mRecordListView = mHistoryLayout.findViewById(R.id.joystick_his_record_list_view);
        mRecordListView.setOnItemClickListener((adapterView, view, i, l) -> {
            // 关闭时清除焦点
            updateWindowFlags(mHistoryLayout, WINDOW_FLAGS_DEFAULT);

            mSearchView.clearFocus();
            mSearchView.onActionViewCollapsed();
            tips.setVisibility(VISIBLE);

            String bdLatLng = String.valueOf(((TextView) view.findViewById(R.id.BDLatLngText)).getText());
            String[] bdParsed = GoUtils.parseLatLngText(bdLatLng);
            String wgsLatLng = String.valueOf(((TextView) view.findViewById(R.id.WGSLatLngText)).getText());
            String[] wgsParsed = GoUtils.parseLatLngText(wgsLatLng);

            if (bdParsed != null) {
                double bdLng = Double.parseDouble(bdParsed[0]);
                double bdLat = Double.parseDouble(bdParsed[1]);
                double[] wgs = MapUtils.bd2wgs(bdLng, bdLat);
                mListener.onPositionInfo(wgs[0], wgs[1], mAltitude);
                mCurMapLngLat = new LatLng(bdLat, bdLng);
            } else if (wgsParsed != null) {
                double wgsLng = Double.parseDouble(wgsParsed[0]);
                double wgsLat = Double.parseDouble(wgsParsed[1]);
                mListener.onPositionInfo(wgsLng, wgsLat, mAltitude);
                double[] bd = MapUtils.wgs2bd09(wgsLng, wgsLat);
                mCurMapLngLat = new LatLng(bd[1], bd[0]);
            }

            GoUtils.DisplayToast(mContext, getResources().getString(R.string.app_location_ok));
        });

        ImageButton btnClose = mHistoryLayout.findViewById(R.id.joystick_his_close);
        btnClose.setOnClickListener(v -> {
            // 关闭时清除焦点
            mWindowParamCurrent.flags = WINDOW_FLAGS_DEFAULT;

            mSearchView.clearFocus();
            mSearchView.onActionViewCollapsed();
            tips.setVisibility(VISIBLE);

            mCurWin = WINDOW_TYPE_JOYSTICK;
            show();
        });
    }

    private void fetchAllRecord() {
        mAllRecord.clear();
        DataBaseHistoryLocation helper = new DataBaseHistoryLocation(mContext.getApplicationContext());
        try (SQLiteDatabase db = helper.getWritableDatabase();
             Cursor cursor = db.query(DataBaseHistoryLocation.TABLE_NAME,
                     null, null, null, null, null, DataBaseHistoryLocation.DB_COLUMN_TIMESTAMP + " DESC, "
                             + DataBaseHistoryLocation.DB_COLUMN_ID + " DESC")) {

            while (cursor.moveToNext()) {
                Map<String, Object> item = new HashMap<>();
                int ID = cursor.getInt(0);
                String Location = cursor.getString(1);
                String Longitude = cursor.getString(2);
                String Latitude = cursor.getString(3);
                long TimeStamp = cursor.getLong(4);
                String BD09Longitude = cursor.getString(5);
                String BD09Latitude = cursor.getString(6);
                BigDecimal bigDecimalLongitude = BigDecimal.valueOf(Double.parseDouble(Longitude));
                BigDecimal bigDecimalLatitude = BigDecimal.valueOf(Double.parseDouble(Latitude));
                double doubleLongitude = bigDecimalLongitude.setScale(11, RoundingMode.HALF_UP).doubleValue();
                double doubleLatitude = bigDecimalLatitude.setScale(11, RoundingMode.HALF_UP).doubleValue();
                item.put(HistoryActivity.KEY_ID, Integer.toString(ID));
                item.put(HistoryActivity.KEY_LOCATION, Location);
                item.put(HistoryActivity.KEY_TIME, GoUtils.timeStamp2Date(Long.toString(TimeStamp)));
                item.put(HistoryActivity.KEY_LNG_LAT_WGS, String.format(java.util.Locale.US, "%.5f, %.5f", doubleLongitude, doubleLatitude));
                item.put(HistoryActivity.KEY_LNG_LAT_CUSTOM, BD09Longitude + "," + BD09Latitude);
                mAllRecord.add(item);
            }
        } catch (Exception e) {
            Log.e("JOYSTICK", "ERROR - fetchAllRecord");
        }
    }

    private void showHistory(List<Map<String, Object>> list) {
        if (list.size() == 0) {
            mRecordListView.setVisibility(View.GONE);
            noRecordText.setVisibility(View.VISIBLE);
        } else {
            noRecordText.setVisibility(View.GONE);
            mRecordListView.setVisibility(View.VISIBLE);

            try {
                SimpleAdapter simAdapt = new SimpleAdapter(
                        mContext,
                        list,
                        R.layout.history_item,
                        new String[]{HistoryActivity.KEY_ID, HistoryActivity.KEY_LOCATION, HistoryActivity.KEY_TIME, HistoryActivity.KEY_LNG_LAT_WGS, HistoryActivity.KEY_LNG_LAT_CUSTOM}, // 与下面数组元素要一一对应
                        new int[]{R.id.LocationID, R.id.LocationText, R.id.TimeText, R.id.WGSLatLngText, R.id.BDLatLngText});
                mRecordListView.setAdapter(simAdapt);
            } catch (Exception e) {
                Log.e("JOYSTICK", "ERROR - showHistory");
            }
        }
    }
}
