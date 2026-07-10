package com.example.myapplication.ml;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.annotation.DrawableRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.FileProvider;
import androidx.core.graphics.drawable.DrawableCompat;

import java.io.File;
import java.io.FileOutputStream;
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

    public static Bitmap applyAdjustments(
            Bitmap source,
            int brightness,
            int contrast,
            int saturation,
            int sharpness
    ) {
        float contrastValue = 1f + contrast / 100f;
        float brightnessValue = brightness * 2.55f;
        float saturationValue = 1f + saturation / 100f;

        ColorMatrix contrastMatrix = new ColorMatrix(new float[]{
                contrastValue, 0, 0, 0, brightnessValue,
                0, contrastValue, 0, 0, brightnessValue,
                0, 0, contrastValue, 0, brightnessValue,
                0, 0, 0, 1, 0
        });
        ColorMatrix saturationMatrix = new ColorMatrix();
        saturationMatrix.setSaturation(saturationValue);
        contrastMatrix.postConcat(saturationMatrix);

        Bitmap adjusted = Bitmap.createBitmap(
                source.getWidth(),
                source.getHeight(),
                Bitmap.Config.ARGB_8888
        );
        Canvas canvas = new Canvas(adjusted);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new ColorMatrixColorFilter(contrastMatrix));
        canvas.drawBitmap(source, 0, 0, paint);

        if (sharpness <= 0) {
            return adjusted;
        }
        Bitmap sharpened = sharpen(adjusted, sharpness / 100f);
        adjusted.recycle();
        return sharpened;
    }

    public static Intent createShareIntent(Context context, Bitmap bitmap) throws IOException {
        File cacheDir = new File(context.getCacheDir(), "shared");
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            throw new IOException("Khong tao duoc thu muc chia se");
        }
        File file = new File(cacheDir, "artstyle_share_" + System.currentTimeMillis() + ".jpg");
        try (FileOutputStream out = new FileOutputStream(file)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                throw new IOException("Khong ghi duoc anh chia se");
            }
        }

        Uri uri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                file
        );
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("image/jpeg");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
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

    private static Bitmap sharpen(Bitmap source, float amount) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] input = new int[width * height];
        int[] output = new int[width * height];
        source.getPixels(input, 0, width, 0, 0, width, height);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if (x == 0 || y == 0 || x == width - 1 || y == height - 1) {
                    output[index] = input[index];
                    continue;
                }

                int center = input[index];
                int left = input[index - 1];
                int right = input[index + 1];
                int top = input[index - width];
                int bottom = input[index + width];
                int r = sharpenChannel(center, left, right, top, bottom, 16, amount);
                int g = sharpenChannel(center, left, right, top, bottom, 8, amount);
                int b = sharpenChannel(center, left, right, top, bottom, 0, amount);
                output[index] = (0xFF << 24) | (r << 16) | (g << 8) | b;
            }
        }

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(output, 0, width, 0, 0, width, height);
        return bitmap;
    }

    private static int sharpenChannel(
            int center,
            int left,
            int right,
            int top,
            int bottom,
            int shift,
            float amount
    ) {
        int c = (center >> shift) & 0xFF;
        int blur = (((left >> shift) & 0xFF)
                + ((right >> shift) & 0xFF)
                + ((top >> shift) & 0xFF)
                + ((bottom >> shift) & 0xFF)) / 4;
        return Math.min(255, Math.max(0, Math.round(c + (c - blur) * amount)));
    }
}
