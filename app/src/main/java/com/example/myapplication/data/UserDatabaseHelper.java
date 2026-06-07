package com.example.myapplication.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class UserDatabaseHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "art_style_users.db";
    private static final int DB_VERSION = 1;

    public UserDatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE users (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "email TEXT UNIQUE NOT NULL," +
                        "password_hash TEXT NOT NULL," +
                        "display_name TEXT NOT NULL," +
                        "created_at INTEGER NOT NULL)"
        );
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS users");
        onCreate(db);
    }

    public long register(String email, String password, String displayName) {
        if (findUserByEmail(email) != null) {
            return -1;
        }
        ContentValues values = new ContentValues();
        values.put("email", email.trim().toLowerCase());
        values.put("password_hash", hashPassword(password));
        values.put("display_name", displayName.trim());
        values.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insert("users", null, values);
    }

    public UserRecord login(String email, String password) {
        UserRecord user = findUserByEmail(email.trim().toLowerCase());
        if (user == null) {
            return null;
        }
        if (!user.passwordHash.equals(hashPassword(password))) {
            return null;
        }
        return user;
    }

    public UserRecord findUserByEmail(String email) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(
                "users",
                new String[]{"id", "email", "password_hash", "display_name"},
                "email = ?",
                new String[]{email},
                null, null, null
        )) {
            if (!c.moveToFirst()) {
                return null;
            }
            return new UserRecord(
                    c.getLong(0),
                    c.getString(1),
                    c.getString(2),
                    c.getString(3)
            );
        }
    }

    public static String hashPassword(String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(password.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static class UserRecord {
        public final long id;
        public final String email;
        public final String passwordHash;
        public final String displayName;

        public UserRecord(long id, String email, String passwordHash, String displayName) {
            this.id = id;
            this.email = email;
            this.passwordHash = passwordHash;
            this.displayName = displayName;
        }
    }
}
