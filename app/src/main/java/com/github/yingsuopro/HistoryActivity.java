package com.github.yingsuopro;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;

import androidx.preference.PreferenceManager;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.tabs.TabLayout;

import android.text.InputType;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SearchView;
import android.widget.SimpleAdapter;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.view.Gravity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;

import com.github.yingsuopro.database.DataBaseHistoryLocation;
import com.github.yingsuopro.utils.GoUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class HistoryActivity extends BaseActivity {
    public static final String KEY_ID = "KEY_ID";
    public static final String KEY_LOCATION = "KEY_LOCATION";
    public static final String KEY_TIME = "KEY_TIME";
    public static final String KEY_LNG_LAT_WGS = "KEY_LNG_LAT_WGS";
    public static final String KEY_LNG_LAT_CUSTOM = "KEY_LNG_LAT_CUSTOM";

    private ListView mRecordListView;
    private View noRecordText;
    private LinearLayout mSearchLayout;
    private SQLiteDatabase mHistoryLocationDB;
    private List<Map<String, Object>> mAllRecord;
    private SharedPreferences sharedPreferences;
    private boolean showingFavorites = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        /* 为了启动欢迎页全屏，状态栏被设置了透明，但是会导致其他页面状态栏空白
         * 这里设计如下：
         * 1. 除了 WelcomeActivity 之外的所有 Activity 均继承 BaseActivity
         * 2. WelcomeActivity 单独处理，其他 Activity 手动填充 StatusBar
         * */
        setContentView(R.layout.activity_history);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);

        initLocationDataBase();

        initRecordListView();
        initSearchView();

        TabLayout tabs = findViewById(R.id.location_tabs);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                showingFavorites = tab.getPosition() == 0;
                SearchView search = findViewById(R.id.searchView);
                search.setQuery("", false);
                search.clearFocus();
                invalidateOptionsMenu();
                updateRecordList();
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
        if (savedInstanceState != null && !savedInstanceState.getBoolean("showingFavorites", true)) {
            tabs.selectTab(tabs.getTabAt(1));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean("showingFavorites", showingFavorites);
        super.onSaveInstanceState(outState);
    }

    private String currentTable() {
        return showingFavorites ? DataBaseHistoryLocation.FAVORITES : DataBaseHistoryLocation.TABLE_NAME;
    }

    static long saveFavorite(Context context, SQLiteDatabase db, String name, double lng, double lat) {
        if (db == null || !db.isOpen()) {
            GoUtils.DisplayToast(context, "收藏失败，无法打开位置数据库");
            return -1;
        }
        ContentValues values = DataBaseHistoryLocation.locationValues(name, lng, lat);
        try {
            long id = db.insertOrThrow(DataBaseHistoryLocation.FAVORITES, null, values);
            GoUtils.DisplayToast(context, context.getString(R.string.app_location_save));
            return id;
        } catch (SQLiteConstraintException duplicate) {
            GoUtils.DisplayToast(context, "该位置已收藏");
        } catch (SQLiteException e) {
            GoUtils.DisplayToast(context, "收藏失败，请重试");
        }
        return -1;
    }

    @Override
    protected void onDestroy() {
        if (mHistoryLocationDB != null) {
            mHistoryLocationDB.close();
        }
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this add items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.menu_history, menu);
        menu.findItem(R.id.action_delete).setVisible(!showingFavorites);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();

        if (id == android.R.id.home) {
            this.finish(); // back button
            return true;
        } else if (id == R.id.action_delete && !showingFavorites) {
            new MaterialAlertDialogBuilder(HistoryActivity.this)
                    .setTitle("删除全部历史记录")//这里是表头的内容
                    .setMessage("确定要删除全部历史记录吗？")//这里是中间显示的具体信息
                    .setPositiveButton("确定",
                            (dialog, which) -> {
                                if (deleteRecord(-1)) {
                                    GoUtils.DisplayToast(this, getResources().getString(R.string.history_delete_ok));
                                    updateRecordList();
                                }
                            })
                    .setNegativeButton("取消",
                            (dialog, which) -> {
                            })
                    .show();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void initLocationDataBase() {
        try {
            DataBaseHistoryLocation hisLocDBHelper = new DataBaseHistoryLocation(getApplicationContext());
            mHistoryLocationDB = hisLocDBHelper.getWritableDatabase();
        } catch (Exception e) {
            Log.e("HistoryActivity", "ERROR - initLocationDataBase");
        }

        recordArchive();
    }

    //sqlite 操作 查询所有记录
    private List<Map<String, Object>> fetchAllRecord() {
        List<Map<String, Object>> data = new ArrayList<>();

        try (Cursor cursor = mHistoryLocationDB.query(currentTable(), null, null, null,
                null, null, DataBaseHistoryLocation.DB_COLUMN_TIMESTAMP + " DESC, "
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
                item.put(KEY_ID, Integer.toString(ID));
                item.put(KEY_LOCATION, Location);
                item.put(KEY_TIME, GoUtils.timeStamp2Date(Long.toString(TimeStamp)));
                item.put(KEY_LNG_LAT_WGS, String.format(Locale.US, "%.5f, %.5f", doubleLongitude, doubleLatitude));
                item.put(KEY_LNG_LAT_CUSTOM, BD09Longitude + "," + BD09Latitude);
                data.add(item);
            }
        } catch (Exception e) {
            data.clear();
            Log.e("HistoryActivity", "ERROR - fetchAllRecord");
        }

        return data;
    }

    private void recordArchive() {
        double limits;
        try {
            limits = Double.parseDouble(sharedPreferences.getString("setting_history_expiration", getResources().getString(R.string.history_expiration)));
        } catch (NumberFormatException e) {  // GOOD: The exception is caught.
            limits = 7;
        }
        final long weekSecond = (long) (limits * 24 * 60 * 60);

        try {
            mHistoryLocationDB.delete(DataBaseHistoryLocation.TABLE_NAME,
                    DataBaseHistoryLocation.DB_COLUMN_TIMESTAMP + " < ?", new String[] {Long.toString(System.currentTimeMillis() / 1000 - weekSecond)});
        } catch (Exception e) {
            Log.e("HistoryActivity", "ERROR - recordArchive");
        }
    }

    private boolean deleteRecord(int ID) {
        boolean deleteRet = true;

        try {
            if (ID <= -1) {
                mHistoryLocationDB.delete(DataBaseHistoryLocation.TABLE_NAME,null, null);
            } else {
                mHistoryLocationDB.delete(currentTable(),
                        DataBaseHistoryLocation.DB_COLUMN_ID + " = ?", new String[] {Integer.toString(ID)});
            }
        } catch (Exception e) {
            deleteRet = false;
            Log.e("HistoryActivity", "ERROR - deleteRecord");
            GoUtils.DisplayToast(this, getString(R.string.history_delete_error));
        }

        return deleteRet;
    }

    private void initSearchView() {
        SearchView mSearchView = findViewById(R.id.searchView);
        mSearchView.onActionViewExpanded();// 当展开无输入内容的时候，没有关闭的图标
        mSearchView.setSubmitButtonEnabled(false);//显示提交按钮
        mSearchView.setFocusable(false);
        mSearchView.clearFocus();
        mSearchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {// 当点击搜索按钮时触发该方法
                return false;
            }

            @Override
            public boolean onQueryTextChange(String newText) {// 当搜索内容改变时触发该方法
                showMatchingRecords(newText);

                return false;
            }
        });
    }

    private void showDeleteDialog(String locID) {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this);
        builder.setTitle(showingFavorites ? "取消收藏" : "删除该记录");
        builder.setMessage(showingFavorites ? "确定要取消收藏该位置吗？" : "确定要删除该项历史记录吗？");
        builder.setPositiveButton("确定", (dialog, whichButton) -> {
            boolean deleteRet = deleteRecord(Integer.parseInt(locID));
            if (deleteRet) {
                GoUtils.DisplayToast(this, showingFavorites ? "已取消收藏" : getString(R.string.history_delete_ok));
                updateRecordList();
            }
        });
        builder.setNegativeButton("取消", null);

        builder.show();
    }

    private void showInputDialog(String locID, String name) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(name);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this);
        builder.setTitle("重命名位置");
        builder.setView(input);
        builder.setPositiveButton("确认", (dialog, whichButton) -> {
            ContentValues values = new ContentValues();
            values.put(DataBaseHistoryLocation.DB_COLUMN_LOCATION, input.getText().toString());
            try {
                mHistoryLocationDB.update(currentTable(), values,
                        DataBaseHistoryLocation.DB_COLUMN_ID + " = ?", new String[]{locID});
                updateRecordList();
            } catch (SQLiteException e) {
                GoUtils.DisplayToast(this, "重命名失败，请重试");
            }
        });
        builder.setNegativeButton("取消", null);

        builder.show();
    }

    private String[] randomOffset(String longitude, String latitude) {
        String max_offset_default = getResources().getString(R.string.setting_random_offset_default);
        double lon_max_offset = GoUtils.parseDoubleSafe(sharedPreferences.getString("setting_lon_max_offset", max_offset_default), 1.0);
        double lat_max_offset = GoUtils.parseDoubleSafe(sharedPreferences.getString("setting_lat_max_offset", max_offset_default), 1.0);
        double lon = Double.parseDouble(longitude);
        double lat = Double.parseDouble(latitude);

        double randomLonOffset = (Math.random() * 2 - 1) * lon_max_offset;  // Longitude offset (meters)
        double randomLatOffset = (Math.random() * 2 - 1) * lat_max_offset;  // Latitude offset (meters)

        lon += randomLonOffset / 111320;    // (meters -> longitude)
        lat += randomLatOffset / 110574;    // (meters -> latitude)

        String offsetMessage = String.format(Locale.US, "经度偏移: %.2f米\n纬度偏移: %.2f米", randomLonOffset, randomLatOffset);
        GoUtils.DisplayToast(this, offsetMessage);

        return new String[]{String.valueOf(lon), String.valueOf(lat)};
    }

    private void initRecordListView() {
        noRecordText = findViewById(R.id.record_no_textview);
        mSearchLayout = findViewById(R.id.search_linear);
        mRecordListView = findViewById(R.id.record_list_view);
        mRecordListView.setOnItemClickListener((adapterView, view, i, l) -> {
            String name = String.valueOf(((TextView) view.findViewById(R.id.LocationText)).getText());
            String bd09LatLng = String.valueOf(((TextView) view.findViewById(R.id.BDLatLngText)).getText());
            String[] parsed = GoUtils.parseLatLngText(bd09LatLng);
            if (parsed == null) {
                GoUtils.DisplayToast(this, getResources().getString(R.string.history_error_location));
                return;
            }
            String bd09Longitude = parsed[0];
            String bd09Latitude = parsed[1];

            // Random offset
            if (sharedPreferences.getBoolean("setting_random_offset", true)) {
                try {
                    String[] offsetResult = randomOffset(bd09Longitude, bd09Latitude);
                    bd09Longitude = offsetResult[0];
                    bd09Latitude = offsetResult[1];
                } catch (NumberFormatException e) {
                    GoUtils.DisplayToast(this, getResources().getString(R.string.history_error_location));
                    return;
                }
            }

            if (!MainActivity.showLocation(name, bd09Longitude, bd09Latitude)) {
                GoUtils.DisplayToast(this, getResources().getString(R.string.history_error_location));
            }
            this.finish();
        });

        mRecordListView.setOnItemLongClickListener((parent, view, position, id) -> {
            PopupMenu popupMenu = new PopupMenu(HistoryActivity.this, view);
            popupMenu.setGravity(Gravity.END | Gravity.BOTTOM);
            if (!showingFavorites) {
                popupMenu.getMenu().add("加入收藏");
            }
            popupMenu.getMenu().add("编辑");
            popupMenu.getMenu().add(showingFavorites ? "取消收藏" : "删除");

            popupMenu.setOnMenuItemClickListener(item -> {
                String locID = ((TextView) view.findViewById(R.id.LocationID)).getText().toString();
                String name = ((TextView) view.findViewById(R.id.LocationText)).getText().toString();
                switch (item.getTitle().toString()) {
                    case "加入收藏":
                        String coords = ((TextView) view.findViewById(R.id.BDLatLngText)).getText().toString();
                        String[] point = GoUtils.parseLatLngText(coords);
                        if (point == null) {
                            GoUtils.DisplayToast(this, getString(R.string.history_error_location));
                            return true;
                        }
                        try {
                            saveFavorite(this, mHistoryLocationDB, name,
                                    Double.parseDouble(point[0]), Double.parseDouble(point[1]));
                        } catch (NumberFormatException e) {
                            GoUtils.DisplayToast(this, getString(R.string.history_error_location));
                        }
                        return true;
                    case "编辑":
                        showInputDialog(locID, name);
                        return true;
                    case "取消收藏":
                    case "删除":
                        showDeleteDialog(locID);
                        return true;
                    default:
                        return false;
                }
            });

            popupMenu.show();
            return true;
        });

        updateRecordList();
    }

    private void updateRecordList() {
        mAllRecord = fetchAllRecord();
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(showingFavorites ? R.string.app_history : R.string.joystick_history);
        toolbar.setSubtitle(showingFavorites ? R.string.pages_history_subtitle : R.string.pages_history_records_subtitle);

        mSearchLayout.setVisibility(mAllRecord.isEmpty() ? View.GONE : View.VISIBLE);
        SearchView search = findViewById(R.id.searchView);
        showMatchingRecords(search.getQuery().toString());
    }

    private void showMatchingRecords(String query) {
        List<Map<String, Object>> matches = new ArrayList<>();
        for (Map<String, Object> record : mAllRecord) {
            if (GoUtils.matchesHistoryQuery(record, query, KEY_LOCATION, KEY_TIME, KEY_LNG_LAT_WGS, KEY_LNG_LAT_CUSTOM)) {
                matches.add(record);
            }
        }
        mRecordListView.setVisibility(matches.isEmpty() ? View.GONE : View.VISIBLE);
        noRecordText.setVisibility(matches.isEmpty() ? View.VISIBLE : View.GONE);
        if (matches.isEmpty()) {
            TextView title = findViewById(R.id.empty_title);
            TextView description = findViewById(R.id.empty_description);
            if (!mAllRecord.isEmpty()) {
                title.setText(R.string.history_error_search);
                description.setText("试试其他名称或坐标");
            } else {
                title.setText(showingFavorites ? R.string.pages_history_empty_title : R.string.history_idle);
                description.setText(showingFavorites ? R.string.pages_history_empty_body : R.string.pages_history_records_empty);
            }
            return;
        }
        mRecordListView.setAdapter(new SimpleAdapter(this, matches, R.layout.history_item,
                new String[]{KEY_ID, KEY_LOCATION, KEY_TIME, KEY_LNG_LAT_WGS, KEY_LNG_LAT_CUSTOM},
                new int[]{R.id.LocationID, R.id.LocationText, R.id.TimeText, R.id.WGSLatLngText, R.id.BDLatLngText}));
    }
}
