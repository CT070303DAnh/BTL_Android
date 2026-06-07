package com.example.myapplication.ml.restore;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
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

public class PhotoRestoreEngine {

    private static final String TAG = "PhotoRestoreEngine";
    private static final String SUPER_RES_MODEL = "restore.tflite";
    private static final String SUPER_RES_NESTED_MODEL = "restore/restore.tflite";
    private static final String INPAINT_MODEL = "restore/inpaint.tflite";
    private static final String COLORIZE_MODEL = "restore/colorize.tflite";

    private static final int INPAINT_SIZE = 512;
    private static final int COLORIZE_SIZE = 256;

    private final Context context;
    private final ScratchMaskDetector scratchMaskDetector;
    private boolean ready;

    public PhotoRestoreEngine(Context context) {
        this.context = context.getApplicationContext();
        scratchMaskDetector = new ScratchMaskDetector(context);
    }

    public boolean initialize() {
        try {
            closeAsset(loadSuperResModelDescriptor());
            closeAsset(context.getAssets().openFd(INPAINT_MODEL));
            closeAsset(context.getAssets().openFd(COLORIZE_MODEL));
            scratchMaskDetector.initialize();
            ready = true;
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Khong tai duoc day du model phuc hoi anh", e);
            ready = false;
            return false;
        }
    }

    public Bitmap restore(Bitmap source) {
        if (!ready) {
            throw new IllegalStateException("Model phuc hoi anh chua duoc khoi tao");
        }

        Bitmap sharp = runSuperResolution(source);
        Bitmap inpainted = runInpaintIfNeeded(sharp);
        Bitmap colorized = runColorize(inpainted);

        if (sharp != source && sharp != inpainted) {
            sharp.recycle();
        }
        if (inpainted != sharp && inpainted != colorized) {
            inpainted.recycle();
        }
        return colorized;
    }

    private Bitmap runSuperResolution(Bitmap source) {
        Interpreter interpreter = null;
        try {
            Interpreter.Options options = new Interpreter.Options();
            options.setNumThreads(2);
            interpreter = new Interpreter(loadSuperResModel(), options);

            int[] inputShape = interpreter.getInputTensor(0).shape();
            int inputHeight = inputShape[1];
            int inputWidth = inputShape[2];
            int[] outputShape = interpreter.getOutputTensor(0).shape();
            int outputHeight = outputShape[1];
            int outputWidth = outputShape[2];

            Bitmap prepared = Bitmap.createScaledBitmap(source, inputWidth, inputHeight, true);
            ByteBuffer inputBuffer = bitmapToFloatBuffer(prepared, inputWidth, inputHeight);
            ByteBuffer outputBuffer = allocateFloatBuffer(outputWidth * outputHeight * 3);

            interpreter.run(inputBuffer, outputBuffer);
            if (prepared != source) {
                prepared.recycle();
            }
            return floatBufferToBitmap(outputBuffer, outputWidth, outputHeight);
        } catch (IOException e) {
            throw new IllegalStateException("Khong doc duoc model lam net anh", e);
        } finally {
            if (interpreter != null) {
                interpreter.close();
            }
        }
    }

    private Bitmap runInpaintIfNeeded(Bitmap source) {
        ByteBuffer maskBuffer = scratchMaskDetector.detectMaskBuffer(
                source,
                INPAINT_SIZE,
                INPAINT_SIZE
        );
        if (maskBuffer == null) {
            return source;
        }

        Interpreter interpreter = null;
        try {
            Interpreter.Options options = new Interpreter.Options();
            options.setNumThreads(2);
            interpreter = new Interpreter(loadModelFile(INPAINT_MODEL), options);

            Bitmap prepared = Bitmap.createScaledBitmap(source, INPAINT_SIZE, INPAINT_SIZE, true);
            ByteBuffer inputBuffer = bitmapToFloatBuffer(prepared, INPAINT_SIZE, INPAINT_SIZE);
            ByteBuffer outputBuffer = allocateFloatBuffer(INPAINT_SIZE * INPAINT_SIZE * 3);

            Object[] inputs = new Object[]{inputBuffer, maskBuffer};
            Map<Integer, Object> outputs = new HashMap<>();
            outputs.put(0, outputBuffer);
            interpreter.runForMultipleInputsOutputs(inputs, outputs);

            if (prepared != source) {
                prepared.recycle();
            }
            return floatBufferToBitmap(outputBuffer, INPAINT_SIZE, INPAINT_SIZE);
        } catch (IOException e) {
            throw new IllegalStateException("Khong doc duoc model xu ly tray xuoc", e);
        } finally {
            if (interpreter != null) {
                interpreter.close();
            }
        }
    }

    private Bitmap runColorize(Bitmap source) {
        Interpreter interpreter = null;
        try {
            Interpreter.Options options = new Interpreter.Options();
            options.setNumThreads(2);
            interpreter = new Interpreter(loadModelFile(COLORIZE_MODEL), options);

            Bitmap prepared = Bitmap.createScaledBitmap(source, COLORIZE_SIZE, COLORIZE_SIZE, true);
            ByteBuffer inputBuffer = grayscaleRgbLabInput(prepared, COLORIZE_SIZE, COLORIZE_SIZE);
            ByteBuffer outputBuffer = allocateFloatBuffer(2 * COLORIZE_SIZE * COLORIZE_SIZE);

            interpreter.run(inputBuffer, outputBuffer);
            if (prepared != source) {
                prepared.recycle();
            }
            return ddColorOutputToBitmap(source, outputBuffer);
        } catch (IOException e) {
            throw new IllegalStateException("Khong doc duoc model to mau anh", e);
        } finally {
            if (interpreter != null) {
                interpreter.close();
            }
        }
    }

    private ByteBuffer grayscaleRgbLabInput(Bitmap bitmap, int width, int height) {
        ByteBuffer buffer = allocateFloatBuffer(width * height * 3);
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        for (int pixel : pixels) {
            float[] lab = rgbToLab(pixel);
            float[] rgb = labToRgb(lab[0], 0f, 0f);
            buffer.putFloat(rgb[0]);
            buffer.putFloat(rgb[1]);
            buffer.putFloat(rgb[2]);
        }
        buffer.rewind();
        return buffer;
    }

    private Bitmap ddColorOutputToBitmap(Bitmap source, ByteBuffer outputBuffer) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] sourcePixels = new int[width * height];
        int[] outputPixels = new int[width * height];
        source.getPixels(sourcePixels, 0, width, 0, 0, width, height);

        float[] ab = new float[2 * COLORIZE_SIZE * COLORIZE_SIZE];
        outputBuffer.rewind();
        for (int i = 0; i < ab.length; i++) {
            ab[i] = outputBuffer.getFloat();
        }

        for (int y = 0; y < height; y++) {
            float srcY = height == 1 ? 0f : (float) y * (COLORIZE_SIZE - 1) / (height - 1);
            for (int x = 0; x < width; x++) {
                float srcX = width == 1 ? 0f : (float) x * (COLORIZE_SIZE - 1) / (width - 1);
                float a = sampleChannel(ab, 0, srcX, srcY);
                float b = sampleChannel(ab, 1, srcX, srcY);
                float l = rgbToLab(sourcePixels[y * width + x])[0];
                float[] rgb = labToRgb(l, a, b);
                int r = Math.round(rgb[0] * 255f);
                int g = Math.round(rgb[1] * 255f);
                int blue = Math.round(rgb[2] * 255f);
                outputPixels[y * width + x] = (0xFF << 24)
                        | (clamp255(r) << 16)
                        | (clamp255(g) << 8)
                        | clamp255(blue);
            }
        }

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(outputPixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    private float sampleChannel(float[] channels, int channel, float x, float y) {
        int x0 = Math.max(0, Math.min(COLORIZE_SIZE - 1, (int) Math.floor(x)));
        int y0 = Math.max(0, Math.min(COLORIZE_SIZE - 1, (int) Math.floor(y)));
        int x1 = Math.min(COLORIZE_SIZE - 1, x0 + 1);
        int y1 = Math.min(COLORIZE_SIZE - 1, y0 + 1);
        float dx = x - x0;
        float dy = y - y0;
        int base = channel * COLORIZE_SIZE * COLORIZE_SIZE;
        float v00 = channels[base + y0 * COLORIZE_SIZE + x0];
        float v10 = channels[base + y0 * COLORIZE_SIZE + x1];
        float v01 = channels[base + y1 * COLORIZE_SIZE + x0];
        float v11 = channels[base + y1 * COLORIZE_SIZE + x1];
        float top = v00 + (v10 - v00) * dx;
        float bottom = v01 + (v11 - v01) * dx;
        return top + (bottom - top) * dy;
    }

    private float[] rgbToLab(int pixel) {
        float r = srgbToLinear(((pixel >> 16) & 0xFF) / 255f);
        float g = srgbToLinear(((pixel >> 8) & 0xFF) / 255f);
        float b = srgbToLinear((pixel & 0xFF) / 255f);

        float x = (0.4124564f * r + 0.3575761f * g + 0.1804375f * b) / 0.95047f;
        float y = 0.2126729f * r + 0.7151522f * g + 0.0721750f * b;
        float z = (0.0193339f * r + 0.1191920f * g + 0.9503041f * b) / 1.08883f;

        float fx = labPivot(x);
        float fy = labPivot(y);
        float fz = labPivot(z);
        return new float[]{116f * fy - 16f, 500f * (fx - fy), 200f * (fy - fz)};
    }

    private float[] labToRgb(float l, float a, float b) {
        float fy = (l + 16f) / 116f;
        float fx = fy + a / 500f;
        float fz = fy - b / 200f;

        float x = 0.95047f * inverseLabPivot(fx);
        float y = inverseLabPivot(fy);
        float z = 1.08883f * inverseLabPivot(fz);

        float r = 3.2404542f * x - 1.5371385f * y - 0.4985314f * z;
        float g = -0.9692660f * x + 1.8760108f * y + 0.0415560f * z;
        float blue = 0.0556434f * x - 0.2040259f * y + 1.0572252f * z;
        return new float[]{
                clamp01(linearToSrgb(r)),
                clamp01(linearToSrgb(g)),
                clamp01(linearToSrgb(blue))
        };
    }

    private float labPivot(float value) {
        return value > 0.008856f
                ? (float) Math.cbrt(value)
                : 7.787f * value + 16f / 28f;
    }

    private float inverseLabPivot(float value) {
        float cubed = value * value * value;
        return cubed > 0.008856f ? cubed : (value - 16f / 28f) / 7.787f;
    }

    private float srgbToLinear(float value) {
        return value <= 0.04045f
                ? value / 12.92f
                : (float) Math.pow((value + 0.055f) / 1.055f, 2.4f);
    }

    private float linearToSrgb(float value) {
        return value <= 0.0031308f
                ? 12.92f * value
                : 1.055f * (float) Math.pow(Math.max(value, 0f), 1f / 2.4f) - 0.055f;
    }

    private ByteBuffer bitmapToFloatBuffer(Bitmap bitmap, int width, int height) {
        ByteBuffer buffer = allocateFloatBuffer(width * height * 3);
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

    private ByteBuffer allocateFloatBuffer(int floatCount) {
        ByteBuffer buffer = ByteBuffer.allocateDirect(4 * floatCount);
        buffer.order(ByteOrder.nativeOrder());
        return buffer;
    }

    private MappedByteBuffer loadSuperResModel() throws IOException {
        try {
            return loadModelFile(SUPER_RES_MODEL);
        } catch (IOException ignored) {
            return loadModelFile(SUPER_RES_NESTED_MODEL);
        }
    }

    private AssetFileDescriptor loadSuperResModelDescriptor() throws IOException {
        try {
            return context.getAssets().openFd(SUPER_RES_MODEL);
        } catch (IOException ignored) {
            return context.getAssets().openFd(SUPER_RES_NESTED_MODEL);
        }
    }

    private MappedByteBuffer loadModelFile(String assetName) throws IOException {
        AssetFileDescriptor fd = context.getAssets().openFd(assetName);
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

    private void closeAsset(AssetFileDescriptor fd) throws IOException {
        fd.close();
    }

    private float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private int clamp255(int value) {
        return Math.max(0, Math.min(255, value));
    }

    public void close() {
        ready = false;
    }
}
