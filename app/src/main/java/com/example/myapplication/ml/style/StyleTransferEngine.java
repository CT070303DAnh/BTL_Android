package com.example.myapplication.ml.style;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import org.tensorflow.lite.Interpreter;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.HashMap;
import java.util.Map;

/**
 * Neural Style Transfer on-device bằng TensorFlow Lite (Magenta).
 */
public class StyleTransferEngine {

    private static final String TAG = "StyleTransferEngine";
    private static final String PREDICT_MODEL = "predict_int8.tflite";
    private static final String TRANSFER_MODEL = "transfer_int8.tflite";
    private static final int DETAIL_BLUR_RADIUS = 2;
    private static final float DETAIL_STRENGTH = 0.36f;

    private final Context context;
    private Interpreter predictInterpreter;
    private Interpreter transferInterpreter;
    private Bitmap styleImage;

    private int predictWidth;
    private int predictHeight;
    private int predictBottleneckSize;
    private int transformWidth;
    private int transformHeight;

    public StyleTransferEngine(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean initialize() {
        try {
            Interpreter.Options options = new Interpreter.Options();
            options.setNumThreads(2);
            predictInterpreter = new Interpreter(loadModelFile(PREDICT_MODEL), options);
            transferInterpreter = new Interpreter(loadModelFile(TRANSFER_MODEL), options);

            int[] predictInputShape = predictInterpreter.getInputTensor(0).shape();
            predictHeight = predictInputShape[1];
            predictWidth = predictInputShape[2];

            int[] predictOutputShape = predictInterpreter.getOutputTensor(0).shape();
            predictBottleneckSize = predictOutputShape[predictOutputShape.length - 1];

            int[] transformInputShape = transferInterpreter.getInputTensor(0).shape();
            transformHeight = transformInputShape[1];
            transformWidth = transformInputShape[2];
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Không tải được model TFLite", e);
            close();
            return false;
        }
    }

    private MappedByteBuffer loadModelFile(String assetName) throws IOException {
        android.content.res.AssetFileDescriptor fd = context.getAssets().openFd(assetName);
        FileInputStream inputStream = new FileInputStream(fd.getFileDescriptor());
        FileChannel fileChannel = inputStream.getChannel();
        MappedByteBuffer buffer = fileChannel.map(
                FileChannel.MapMode.READ_ONLY,
                fd.getStartOffset(),
                fd.getDeclaredLength()
        );
        inputStream.close();
        fd.close();
        return buffer;
    }

    public void setStyleImage(Bitmap bitmap) {
        this.styleImage = bitmap;
    }

    public Bitmap transfer(Bitmap contentImage) throws IllegalStateException {
        return transfer(contentImage, 1f);
    }

    public Bitmap transfer(Bitmap contentImage, float styleStrength) throws IllegalStateException {
        if (predictInterpreter == null || transferInterpreter == null) {
            throw new IllegalStateException("Model chưa được khởi tạo");
        }
        if (styleImage == null) {
            throw new IllegalStateException("Chưa chọn phong cách tranh");
        }

        Bitmap stylePrepared = prepareBitmap(styleImage, predictWidth, predictHeight);
        Bitmap contentPrepared = prepareBitmap(contentImage, transformWidth, transformHeight);
        Bitmap contentDetail = prepareContentDetail(contentImage);

        ByteBuffer styleInput = bitmapToFloatBuffer(stylePrepared, predictWidth, predictHeight);
        ByteBuffer styleBottleneck = ByteBuffer.allocateDirect(4 * predictBottleneckSize);
        styleBottleneck.order(ByteOrder.nativeOrder());
        predictInterpreter.run(styleInput, styleBottleneck);

        ByteBuffer contentInput = bitmapToFloatBuffer(contentPrepared, transformWidth, transformHeight);
        ByteBuffer outputBuffer = ByteBuffer.allocateDirect(4 * transformWidth * transformHeight * 3);
        outputBuffer.order(ByteOrder.nativeOrder());

        Object[] inputs = new Object[]{contentInput, styleBottleneck};
        Map<Integer, Object> outputs = new HashMap<>();
        outputs.put(0, outputBuffer);
        transferInterpreter.runForMultipleInputsOutputs(inputs, outputs);

        if (stylePrepared != styleImage) {
            stylePrepared.recycle();
        }
        Bitmap stylized = floatBufferToBitmap(outputBuffer, transformWidth, transformHeight);
        Bitmap stylizedLarge = Bitmap.createScaledBitmap(
                stylized,
                contentDetail.getWidth(),
                contentDetail.getHeight(),
                true
        );
        Bitmap blended = blendBitmaps(contentDetail, stylizedLarge, styleStrength);
        Bitmap result = preserveContentDetails(contentDetail, blended);

        if (contentPrepared != contentImage) {
            contentPrepared.recycle();
        }
        if (contentDetail != contentImage) {
            contentDetail.recycle();
        }
        stylized.recycle();
        if (stylizedLarge != stylized && stylizedLarge != blended) {
            stylizedLarge.recycle();
        }
        if (blended != result) {
            blended.recycle();
        }

        return result;
    }

    private Bitmap prepareContentDetail(Bitmap source) {
        if (source.getConfig() == Bitmap.Config.ARGB_8888 && !source.isMutable()) {
            return source;
        }
        return source.copy(Bitmap.Config.ARGB_8888, false);
    }

    private Bitmap prepareBitmap(Bitmap source, int targetWidth, int targetHeight) {
        int cropSize = Math.min(source.getWidth(), source.getHeight());
        Bitmap cropped = Bitmap.createBitmap(cropSize, cropSize, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(cropped);
        int left = (source.getWidth() - cropSize) / 2;
        int top = (source.getHeight() - cropSize) / 2;
        canvas.drawBitmap(source, -left, -top, null);
        Bitmap scaled = Bitmap.createScaledBitmap(cropped, targetWidth, targetHeight, true);
        cropped.recycle();
        return scaled;
    }

    private Bitmap blendBitmaps(Bitmap content, Bitmap stylized, float styleStrength) {
        float amount = Math.max(0f, Math.min(1f, styleStrength));
        if (amount >= 0.995f) {
            return stylized;
        }

        int width = stylized.getWidth();
        int height = stylized.getHeight();
        int[] contentPixels = new int[width * height];
        int[] stylePixels = new int[width * height];
        int[] outputPixels = new int[width * height];
        content.getPixels(contentPixels, 0, width, 0, 0, width, height);
        stylized.getPixels(stylePixels, 0, width, 0, 0, width, height);

        for (int i = 0; i < outputPixels.length; i++) {
            int contentPixel = contentPixels[i];
            int stylePixel = stylePixels[i];
            int r = blendChannel((contentPixel >> 16) & 0xFF, (stylePixel >> 16) & 0xFF, amount);
            int g = blendChannel((contentPixel >> 8) & 0xFF, (stylePixel >> 8) & 0xFF, amount);
            int b = blendChannel(contentPixel & 0xFF, stylePixel & 0xFF, amount);
            outputPixels[i] = (0xFF << 24) | (r << 16) | (g << 8) | b;
        }

        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        output.setPixels(outputPixels, 0, width, 0, 0, width, height);
        return output;
    }

    private int blendChannel(int content, int stylized, float amount) {
        return Math.round(content + (stylized - content) * amount);
    }

    private Bitmap preserveContentDetails(Bitmap content, Bitmap stylized) {
        int width = stylized.getWidth();
        int height = stylized.getHeight();
        int[] contentPixels = new int[width * height];
        int[] stylePixels = new int[width * height];
        int[] blurredPixels = new int[width * height];
        int[] outputPixels = new int[width * height];

        content.getPixels(contentPixels, 0, width, 0, 0, width, height);
        stylized.getPixels(stylePixels, 0, width, 0, 0, width, height);
        boxBlur(contentPixels, blurredPixels, width, height, DETAIL_BLUR_RADIUS);

        for (int i = 0; i < outputPixels.length; i++) {
            int original = contentPixels[i];
            int blurred = blurredPixels[i];
            int style = stylePixels[i];

            int r = addDetail(
                    (style >> 16) & 0xFF,
                    ((original >> 16) & 0xFF) - ((blurred >> 16) & 0xFF)
            );
            int g = addDetail(
                    (style >> 8) & 0xFF,
                    ((original >> 8) & 0xFF) - ((blurred >> 8) & 0xFF)
            );
            int b = addDetail(
                    style & 0xFF,
                    (original & 0xFF) - (blurred & 0xFF)
            );
            outputPixels[i] = (0xFF << 24) | (r << 16) | (g << 8) | b;
        }

        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        output.setPixels(outputPixels, 0, width, 0, 0, width, height);
        return output;
    }

    private void boxBlur(int[] input, int[] output, int width, int height, int radius) {
        for (int y = 0; y < height; y++) {
            int top = Math.max(0, y - radius);
            int bottom = Math.min(height - 1, y + radius);
            for (int x = 0; x < width; x++) {
                int left = Math.max(0, x - radius);
                int right = Math.min(width - 1, x + radius);
                int sumR = 0;
                int sumG = 0;
                int sumB = 0;
                int count = 0;

                for (int yy = top; yy <= bottom; yy++) {
                    int offset = yy * width;
                    for (int xx = left; xx <= right; xx++) {
                        int pixel = input[offset + xx];
                        sumR += (pixel >> 16) & 0xFF;
                        sumG += (pixel >> 8) & 0xFF;
                        sumB += pixel & 0xFF;
                        count++;
                    }
                }

                int r = sumR / count;
                int g = sumG / count;
                int b = sumB / count;
                output[y * width + x] = (0xFF << 24) | (r << 16) | (g << 8) | b;
            }
        }
    }

    private int addDetail(int base, int detail) {
        return clamp(Math.round(base + detail * DETAIL_STRENGTH));
    }

    private int clamp(int value) {
        return Math.min(255, Math.max(0, value));
    }

    private ByteBuffer bitmapToFloatBuffer(Bitmap bitmap, int width, int height) {
        ByteBuffer buffer = ByteBuffer.allocateDirect(4 * width * height * 3);
        buffer.order(ByteOrder.nativeOrder());
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        for (int pixel : pixels) {
            buffer.putFloat(((pixel >> 16) & 0xFF) / 255f);
            buffer.putFloat(((pixel >> 8) & 0xFF) / 255f);
            buffer.putFloat((pixel & 0xFF) / 255f);
        }
        buffer.rewind();
        return buffer;
    }

    private Bitmap floatBufferToBitmap(ByteBuffer buffer, int width, int height) {
        buffer.rewind();
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            int r = Math.min(255, Math.max(0, Math.round(buffer.getFloat() * 255f)));
            int g = Math.min(255, Math.max(0, Math.round(buffer.getFloat() * 255f)));
            int b = Math.min(255, Math.max(0, Math.round(buffer.getFloat() * 255f)));
            pixels[i] = (0xFF << 24) | (r << 16) | (g << 8) | b;
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    public void close() {
        if (predictInterpreter != null) {
            predictInterpreter.close();
            predictInterpreter = null;
        }
        if (transferInterpreter != null) {
            transferInterpreter.close();
            transferInterpreter = null;
        }
    }
}
