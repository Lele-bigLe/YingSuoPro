package com.github.yingsuopro.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.elvishew.xlog.XLog;
import com.github.yingsuopro.utils.MapUtils;

public class DataBaseHistoryLocation extends SQLiteOpenHelper {
    public static final String TABLE_NAME = "HistoryLocation";
    public static final String FAVORITES = "FavoriteLocation";
    public static final String DB_COLUMN_ID = "DB_COLUMN_ID";
    public static final String DB_COLUMN_LOCATION = "DB_COLUMN_LOCATION";
    public static final String DB_COLUMN_LONGITUDE_WGS84 = "DB_COLUMN_LONGITUDE_WGS84";
    public static final String DB_COLUMN_LATITUDE_WGS84 = "DB_COLUMN_LATITUDE_WGS84";
    public static final String DB_COLUMN_TIMESTAMP = "DB_COLUMN_TIMESTAMP";
    public static final String DB_COLUMN_LONGITUDE_CUSTOM = "DB_COLUMN_LONGITUDE_CUSTOM";
    public static final String DB_COLUMN_LATITUDE_CUSTOM = "DB_COLUMN_LATITUDE_CUSTOM";

    private static final int DB_VERSION = 2;
    private static final String DB_NAME = "HistoryLocation.db";
    private static final String COLUMNS =
            "DB_COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT, DB_COLUMN_LOCATION TEXT, " +
            "DB_COLUMN_LONGITUDE_WGS84 TEXT NOT NULL, DB_COLUMN_LATITUDE_WGS84 TEXT NOT NULL, " +
            "DB_COLUMN_TIMESTAMP BIGINT NOT NULL, DB_COLUMN_LONGITUDE_CUSTOM TEXT NOT NULL, DB_COLUMN_LATITUDE_CUSTOM TEXT NOT NULL";
    private static final String CREATE_FAVORITES = "CREATE TABLE " + FAVORITES + " (" + COLUMNS +
            ", UNIQUE(DB_COLUMN_LONGITUDE_CUSTOM, DB_COLUMN_LATITUDE_CUSTOM))";
            
    public DataBaseHistoryLocation(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }
    
    @Override
    public void onCreate(SQLiteDatabase sqLiteDatabase) {
        sqLiteDatabase.execSQL("CREATE TABLE " + TABLE_NAME + " (" + COLUMNS + ")");
        sqLiteDatabase.execSQL(CREATE_FAVORITES);
    }
    
    @Override
    public void onUpgrade(SQLiteDatabase sqLiteDatabase, int oldVersion, int newVersion) {
        // 旧记录没有区分手动保存和自动记录，全部保留在历史中。
        if (oldVersion < 2) {
            sqLiteDatabase.execSQL(CREATE_FAVORITES);
        }
    }

    @Override
    public void onOpen(SQLiteDatabase sqLiteDatabase) {
        super.onOpen(sqLiteDatabase);

        /* 旧版本曾把百度逆地理编码的失败提示当成位置名保存，清掉这些无效记录 */
        try {
            sqLiteDatabase.delete(TABLE_NAME,
                    DB_COLUMN_LOCATION + " LIKE ? OR " + DB_COLUMN_LOCATION + " LIKE ?",
                    new String[]{"%被用户自己禁用%", "%控制台解禁%"});
        } catch (Exception e) {
            XLog.e("DATABASE: cleanup error");
        }
    }

    public static ContentValues locationValues(String name, double bdLng, double bdLat) {
        double[] wgs = MapUtils.bd2wgs(bdLng, bdLat);
        ContentValues values = new ContentValues();
        values.put(DB_COLUMN_LOCATION, name);
        values.put(DB_COLUMN_LONGITUDE_WGS84, Double.toString(wgs[0]));
        values.put(DB_COLUMN_LATITUDE_WGS84, Double.toString(wgs[1]));
        values.put(DB_COLUMN_TIMESTAMP, System.currentTimeMillis() / 1000);
        values.put(DB_COLUMN_LONGITUDE_CUSTOM, Double.toString(bdLng));
        values.put(DB_COLUMN_LATITUDE_CUSTOM, Double.toString(bdLat));
        return values;
    }

    // 保存模拟历史
    public static void saveHistoryLocation(SQLiteDatabase sqLiteDatabase, ContentValues contentValues) {
        try {
            // 先删除原来的记录，再插入新记录
            String longitudeWgs84 = contentValues.getAsString(DB_COLUMN_LONGITUDE_WGS84);
            String latitudeWgs84 = contentValues.getAsString(DB_COLUMN_LATITUDE_WGS84);
            sqLiteDatabase.delete(TABLE_NAME,
                            DB_COLUMN_LONGITUDE_WGS84 + " = ? AND " +
                            DB_COLUMN_LATITUDE_WGS84 + " = ?",
                    new String[] {longitudeWgs84, latitudeWgs84});
            sqLiteDatabase.insert(TABLE_NAME, null, contentValues);
        } catch (Exception e) {
            XLog.e("DATABASE: insert error");
        }
    }

}
