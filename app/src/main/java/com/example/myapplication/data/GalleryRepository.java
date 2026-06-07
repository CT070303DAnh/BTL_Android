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
import java.util.Locale;

public class GalleryRepository extends SQLiteOpenHelper {

    private static final String DB_NAME = "art_style_gallery.db";
    private static final int DB_VERSION = 1;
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
                        "created_at INTEGER NOT NULL)"
        );
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS gallery");
        onCreate(db);
    }

    public GalleryItem saveImage(long userId, Bitmap bitmap, String styleName) throws IOException {
        File dir = new File(appContext.getFilesDir(), "gallery/" + userId);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Không tạo được thư mục lưu ảnh");
        }
        String fileName = "art_" + System.currentTimeMillis() + ".jpg";
        File file = new File(dir, fileName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
        }
        ContentValues values = new ContentValues();
        values.put("user_id", userId);
        values.put("file_path", file.getAbsolutePath());
        values.put("style_name", styleName);
        values.put("created_at", System.currentTimeMillis());
        long id = getWritableDatabase().insert("gallery", null, values);
        return new GalleryItem(id, file.getAbsolutePath(), styleName, values.getAsLong("created_at"));
    }

    public List<GalleryItem> getItemsForUser(long userId) {
        List<GalleryItem> items = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(
                "gallery",
                new String[]{"id", "file_path", "style_name", "created_at"},
                "user_id = ?",
                new String[]{String.valueOf(userId)},
                null, null,
                "created_at DESC"
        )) {
            while (c.moveToNext()) {
                items.add(new GalleryItem(
                        c.getLong(0),
                        c.getString(1),
                        c.getString(2),
                        c.getLong(3)
                ));
            }
        }
        return items;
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
}
