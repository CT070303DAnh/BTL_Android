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
        if (predictInterpreter == null || transferInterpreter == null) {
            throw new IllegalStateException("Model chưa được khởi tạo");
        }
        if (styleImage == null) {
            throw new IllegalStateException("Chưa chọn phong cách tranh");
        }

        Bitmap stylePrepared = prepareBitmap(styleImage, predictWidth, predictHeight);
        Bitmap contentPrepared = prepareBitmap(contentImage, transformWidth, transformHeight);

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
        if (contentPrepared != contentImage) {
            contentPrepared.recycle();
        }

        return floatBufferToBitmap(outputBuffer, transformWidth, transformHeight);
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
