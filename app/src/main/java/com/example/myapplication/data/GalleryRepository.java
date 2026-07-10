package com.example.myapplication.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Bitmap;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class GalleryRepository extends SQLiteOpenHelper {

    private static final String DB_NAME = "art_style_gallery.db";
    private static final int DB_VERSION = 2;
    private final Context appContext;

    public GalleryRepository(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
        appContext = context.getApplicationContext();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE gallery (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "user_id INTEGER NOT NULL," +
                        "file_path TEXT NOT NULL," +
                        "style_name TEXT NOT NULL," +
                        "created_at INTEGER NOT NULL," +
                        "is_favorite INTEGER NOT NULL DEFAULT 0," +
                        "source_type TEXT NOT NULL DEFAULT 'Tao tranh'," +
                        "style_strength INTEGER NOT NULL DEFAULT 100," +
                        "brightness INTEGER NOT NULL DEFAULT 0," +
                        "contrast INTEGER NOT NULL DEFAULT 0," +
                        "saturation INTEGER NOT NULL DEFAULT 0," +
                        "sharpness INTEGER NOT NULL DEFAULT 0)"
        );
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            addColumnIfMissing(db, "gallery", "is_favorite", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(db, "gallery", "source_type", "TEXT NOT NULL DEFAULT 'Tao tranh'");
            addColumnIfMissing(db, "gallery", "style_strength", "INTEGER NOT NULL DEFAULT 100");
            addColumnIfMissing(db, "gallery", "brightness", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(db, "gallery", "contrast", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(db, "gallery", "saturation", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(db, "gallery", "sharpness", "INTEGER NOT NULL DEFAULT 0");
        }
    }

    public GalleryItem saveImage(long userId, Bitmap bitmap, String styleName) throws IOException {
        return saveImage(userId, bitmap, styleName, "Tao tranh", 100, 0, 0, 0, 0);
    }

    public GalleryItem saveImage(
            long userId,
            Bitmap bitmap,
            String styleName,
            String sourceType,
            int styleStrength,
            int brightness,
            int contrast,
            int saturation,
            int sharpness
    ) throws IOException {
        File dir = new File(appContext.getFilesDir(), "gallery/" + userId);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Khong tao duoc thu muc luu anh");
        }
        String fileName = "art_" + System.currentTimeMillis() + ".jpg";
        File file = new File(dir, fileName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
        }

        ContentValues values = new ContentValues();
        long createdAt = System.currentTimeMillis();
        values.put("user_id", userId);
        values.put("file_path", file.getAbsolutePath());
        values.put("style_name", styleName);
        values.put("created_at", createdAt);
        values.put("source_type", sourceType);
        values.put("style_strength", styleStrength);
        values.put("brightness", brightness);
        values.put("contrast", contrast);
        values.put("saturation", saturation);
        values.put("sharpness", sharpness);
        long id = getWritableDatabase().insert("gallery", null, values);

        return new GalleryItem(
                id,
                file.getAbsolutePath(),
                styleName,
                createdAt,
                false,
                sourceType,
                styleStrength,
                brightness,
                contrast,
                saturation,
                sharpness
        );
    }

    public List<GalleryItem> getItemsForUser(long userId) {
        return getItemsForUser(userId, false);
    }

    public List<GalleryItem> getItemsForUser(long userId, boolean favoritesOnly) {
        List<GalleryItem> items = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String selection = favoritesOnly ? "user_id = ? AND is_favorite = 1" : "user_id = ?";
        try (Cursor c = db.query(
                "gallery",
                new String[]{
                        "id",
                        "file_path",
                        "style_name",
                        "created_at",
                        "is_favorite",
                        "source_type",
                        "style_strength",
                        "brightness",
                        "contrast",
                        "saturation",
                        "sharpness"
                },
                selection,
                new String[]{String.valueOf(userId)},
                null, null,
                "created_at DESC"
        )) {
            while (c.moveToNext()) {
                items.add(new GalleryItem(
                        c.getLong(0),
                        c.getString(1),
                        c.getString(2),
                        c.getLong(3),
                        c.getInt(4) == 1,
                        c.getString(5),
                        c.getInt(6),
                        c.getInt(7),
                        c.getInt(8),
                        c.getInt(9),
                        c.getInt(10)
                ));
            }
        }
        return items;
    }

    public boolean updateImageEdits(
            long userId,
            long itemId,
            Bitmap bitmap,
            int brightness,
            int contrast,
            int saturation,
            int sharpness
    ) throws IOException {
        SQLiteDatabase db = getWritableDatabase();
        String filePath;
        try (Cursor c = db.query(
                "gallery",
                new String[]{"file_path"},
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(itemId), String.valueOf(userId)},
                null, null, null
        )) {
            if (!c.moveToFirst()) {
                return false;
            }
            filePath = c.getString(0);
        }

        try (FileOutputStream out = new FileOutputStream(new File(filePath))) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
        }

        ContentValues values = new ContentValues();
        values.put("brightness", brightness);
        values.put("contrast", contrast);
        values.put("saturation", saturation);
        values.put("sharpness", sharpness);
        return db.update(
                "gallery",
                values,
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(itemId), String.valueOf(userId)}
        ) > 0;
    }

    public boolean setFavorite(long userId, long itemId, boolean favorite) {
        ContentValues values = new ContentValues();
        values.put("is_favorite", favorite ? 1 : 0);
        return getWritableDatabase().update(
                "gallery",
                values,
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(itemId), String.valueOf(userId)}
        ) > 0;
    }

    public boolean deleteItem(long userId, long itemId) {
        SQLiteDatabase db = getWritableDatabase();
        try (Cursor c = db.query(
                "gallery",
                new String[]{"file_path"},
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(itemId), String.valueOf(userId)},
                null, null, null
        )) {
            if (!c.moveToFirst()) {
                return false;
            }
            String path = c.getString(0);
            File file = new File(path);
            if (file.exists()) {
                file.delete();
            }
        }
        return db.delete(
                "gallery",
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(itemId), String.valueOf(userId)}
        ) > 0;
    }

    public static String formatDate(long timestamp) {
        return android.text.format.DateFormat.format(
                "dd/MM/yyyy HH:mm",
                timestamp
        ).toString();
    }

    private void addColumnIfMissing(SQLiteDatabase db, String table, String column, String definition) {
        try (Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            while (c.moveToNext()) {
                if (column.equals(c.getString(c.getColumnIndexOrThrow("name")))) {
                    return;
                }
            }
        }
        db.execSQL("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }
}
