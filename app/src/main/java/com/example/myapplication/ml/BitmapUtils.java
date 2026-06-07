package com.example.myapplication.ml;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.annotation.DrawableRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

public final class BitmapUtils {

    private BitmapUtils() {
    }

    public static Bitmap drawableToBitmap(Context context, @DrawableRes int drawableId, int size) {
        Drawable drawable = AppCompatResources.getDrawable(context, drawableId);
        if (drawable == null) {
            throw new IllegalArgumentException("Drawable không tồn tại: " + drawableId);
        }
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, size, size);
        DrawableCompat.setTintList(drawable, null);
        drawable.draw(canvas);
        return bitmap;
    }

    public static Bitmap loadFromUri(Context context, Uri uri, int maxSize) throws IOException {
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) {
                throw new IOException("Không đọc được ảnh");
            }
            Bitmap decoded = android.graphics.BitmapFactory.decodeStream(input);
            if (decoded == null) {
                throw new IOException("Ảnh không hợp lệ");
            }
            return scaleDown(decoded, maxSize);
        }
    }

    public static Bitmap loadFromAsset(Context context, String assetPath, int maxSize) throws IOException {
        try (InputStream input = context.getAssets().open(assetPath)) {
            Bitmap decoded = android.graphics.BitmapFactory.decodeStream(input);
            if (decoded == null) {
                throw new IOException("Ảnh mẫu không hợp lệ");
            }
            return scaleDown(decoded, maxSize);
        }
    }

    public static Uri saveToDeviceGallery(Context context, Bitmap bitmap) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        String fileName = "art_style_" + System.currentTimeMillis() + ".jpg";
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/ArtStyle AI"
            );
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        } else {
            File directory = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "ArtStyle AI"
            );
            if (!directory.exists() && !directory.mkdirs()) {
                throw new IOException("Không tạo được thư mục Pictures/ArtStyle AI");
            }
            values.put(MediaStore.Images.Media.DATA, new File(directory, fileName).getAbsolutePath());
        }

        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IOException("Không tạo được tệp ảnh");
        }

        try {
            try (OutputStream output = resolver.openOutputStream(uri)) {
                if (output == null || !bitmap.compress(Bitmap.CompressFormat.JPEG, 95, output)) {
                    throw new IOException("Không ghi được dữ liệu ảnh");
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues completed = new ContentValues();
                completed.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(uri, completed, null, null);
            }
            return uri;
        } catch (Exception e) {
            resolver.delete(uri, null, null);
            if (e instanceof IOException) {
                throw (IOException) e;
            }
            throw new IOException(e.getMessage(), e);
        }
    }

    public static boolean isSupportedImageFile(String fileName) {
        String lower = fileName.toLowerCase(Locale.US);
        return lower.endsWith(".jpg")
                || lower.endsWith(".jpeg")
                || lower.endsWith(".png")
                || lower.endsWith(".webp");
    }

    public static Bitmap scaleDown(Bitmap source, int maxSize) {
        int width = source.getWidth();
        int height = source.getHeight();
        float scale = Math.min(1f, (float) maxSize / Math.max(width, height));
        if (scale >= 1f) {
            return source;
        }
        int newW = Math.round(width * scale);
        int newH = Math.round(height * scale);
        Bitmap scaled = Bitmap.createScaledBitmap(source, newW, newH, true);
        if (scaled != source) {
            source.recycle();
        }
        return scaled;
    }
}
