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

public class ScratchMaskDetector {

    private static final String TAG = "ScratchMaskDetector";
    private static final String MODEL_ASSET = "restore/scratch_mask.tflite";
    private static final float MODEL_THRESHOLD = 0.4f;

    private final Context context;
    private boolean modelAvailable;

    public ScratchMaskDetector(Context context) {
        this.context = context.getApplicationContext();
    }

    public void initialize() {
        try {
            AssetFileDescriptor fd = context.getAssets().openFd(MODEL_ASSET);
            fd.close();
            modelAvailable = true;
        } catch (IOException e) {
            modelAvailable = false;
            Log.i(TAG, "Khong tim thay scratch_mask.tflite, dung detector fallback");
        }
    }

    public ByteBuffer detectMaskBuffer(Bitmap source, int targetWidth, int targetHeight) {
        if (modelAvailable) {
            try {
                ByteBuffer modelMask = runModel(source, targetWidth, targetHeight);
                if (modelMask != null) {
                    return modelMask;
                }
            } catch (RuntimeException | IOException e) {
                Log.w(TAG, "Scratch mask model loi, dung detector fallback", e);
            }
        }
        return fallbackMaskToFloatBuffer(source, targetWidth, targetHeight);
    }

    private ByteBuffer runModel(Bitmap source, int targetWidth, int targetHeight) throws IOException {
        Interpreter interpreter = null;
        try {
            Interpreter.Options options = new Interpreter.Options();
            options.setNumThreads(2);
            interpreter = new Interpreter(loadModelFile(MODEL_ASSET), options);

            int[] inputShape = interpreter.getInputTensor(0).shape();
            TensorLayout inputLayout = TensorLayout.from(inputShape);
            int inputHeight = inputLayout.height(inputShape);
            int inputWidth = inputLayout.width(inputShape);
            int inputChannels = inputLayout.channels(inputShape);

            Bitmap prepared = Bitmap.createScaledBitmap(source, inputWidth, inputHeight, true);
            ByteBuffer inputBuffer = modelInputBuffer(prepared, inputWidth, inputHeight, inputChannels, inputLayout);
            if (prepared != source) {
                prepared.recycle();
            }

            int[] outputShape = interpreter.getOutputTensor(0).shape();
            TensorLayout outputLayout = TensorLayout.from(outputShape);
            int outputHeight = outputLayout.height(outputShape);
            int outputWidth = outputLayout.width(outputShape);
            int outputChannels = outputLayout.channels(outputShape);
            ByteBuffer outputBuffer = allocateFloatBuffer(outputWidth * outputHeight * outputChannels);

            interpreter.run(inputBuffer, outputBuffer);
            return modelOutputToLamaMask(outputBuffer, outputShape, outputLayout, targetWidth, targetHeight);
        } finally {
            if (interpreter != null) {
                interpreter.close();
            }
        }
    }

    private ByteBuffer modelInputBuffer(
            Bitmap bitmap,
            int width,
            int height,
            int channels,
            TensorLayout layout
    ) {
        float[] values = new float[width * height * channels];
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = pixels[y * width + x];
                float r = ((pixel >> 16) & 0xFF) / 255f;
                float g = ((pixel >> 8) & 0xFF) / 255f;
                float b = (pixel & 0xFF) / 255f;
                float gray = (0.299f * r + 0.587f * g + 0.114f * b - 0.5f) / 0.5f;
                if (channels == 1) {
                    putTensorValue(values, width, height, channels, layout, x, y, 0, gray);
                } else {
                    putTensorValue(values, width, height, channels, layout, x, y, 0, gray);
                    putTensorValue(values, width, height, channels, layout, x, y, 1, gray);
                    putTensorValue(values, width, height, channels, layout, x, y, 2, gray);
                }
            }
        }

        ByteBuffer buffer = allocateFloatBuffer(values.length);
        for (float value : values) {
            buffer.putFloat(value);
        }
        buffer.rewind();
        return buffer;
    }

    private ByteBuffer modelOutputToLamaMask(
            ByteBuffer outputBuffer,
            int[] outputShape,
            TensorLayout layout,
            int targetWidth,
            int targetHeight
    ) {
        int outputHeight = layout.height(outputShape);
        int outputWidth = layout.width(outputShape);
        int outputChannels = layout.channels(outputShape);
        float[] values = new float[outputWidth * outputHeight * outputChannels];
        outputBuffer.rewind();
        for (int i = 0; i < values.length; i++) {
            values[i] = outputBuffer.getFloat();
        }

        ByteBuffer maskBuffer = allocateFloatBuffer(targetWidth * targetHeight);
        int maskCount = 0;
        for (int y = 0; y < targetHeight; y++) {
            float srcY = targetHeight == 1 ? 0f : (float) y * (outputHeight - 1) / (targetHeight - 1);
            for (int x = 0; x < targetWidth; x++) {
                float srcX = targetWidth == 1 ? 0f : (float) x * (outputWidth - 1) / (targetWidth - 1);
                float probability = sampleTensor(values, outputWidth, outputHeight, outputChannels, layout, srcX, srcY);
                probability = probability < 0f || probability > 1f
                        ? (float) (1f / (1f + Math.exp(-probability)))
                        : probability;
                boolean masked = probability >= MODEL_THRESHOLD;
                if (masked) {
                    maskCount++;
                }
                maskBuffer.putFloat(masked ? 1f : 0f);
            }
        }
        maskBuffer.rewind();
        return maskCount < targetWidth * targetHeight * 0.0001f ? null : maskBuffer;
    }

    private float sampleTensor(
            float[] values,
            int width,
            int height,
            int channels,
            TensorLayout layout,
            float x,
            float y
    ) {
        int x0 = Math.max(0, Math.min(width - 1, (int) Math.floor(x)));
        int y0 = Math.max(0, Math.min(height - 1, (int) Math.floor(y)));
        int x1 = Math.min(width - 1, x0 + 1);
        int y1 = Math.min(height - 1, y0 + 1);
        float dx = x - x0;
        float dy = y - y0;
        float v00 = tensorValue(values, width, height, channels, layout, x0, y0, 0);
        float v10 = tensorValue(values, width, height, channels, layout, x1, y0, 0);
        float v01 = tensorValue(values, width, height, channels, layout, x0, y1, 0);
        float v11 = tensorValue(values, width, height, channels, layout, x1, y1, 0);
        float top = v00 + (v10 - v00) * dx;
        float bottom = v01 + (v11 - v01) * dx;
        return top + (bottom - top) * dy;
    }

    private void putTensorValue(
            float[] values,
            int width,
            int height,
            int channels,
            TensorLayout layout,
            int x,
            int y,
            int channel,
            float value
    ) {
        values[tensorIndex(width, height, channels, layout, x, y, channel)] = value;
    }

    private float tensorValue(
            float[] values,
            int width,
            int height,
            int channels,
            TensorLayout layout,
            int x,
            int y,
            int channel
    ) {
        return values[tensorIndex(width, height, channels, layout, x, y, channel)];
    }

    private int tensorIndex(
            int width,
            int height,
            int channels,
            TensorLayout layout,
            int x,
            int y,
            int channel
    ) {
        if (layout == TensorLayout.NCHW) {
            return channel * width * height + y * width + x;
        }
        return (y * width + x) * channels + channel;
    }

    private ByteBuffer fallbackMaskToFloatBuffer(Bitmap source, int targetWidth, int targetHeight) {
        Bitmap prepared = Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true);
        int[] pixels = new int[targetWidth * targetHeight];
        prepared.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight);
        if (prepared != source) {
            prepared.recycle();
        }

        float[] luminance = new float[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            float r = ((pixel >> 16) & 0xFF) / 255f;
            float g = ((pixel >> 8) & 0xFF) / 255f;
            float b = (pixel & 0xFF) / 255f;
            luminance[i] = 0.299f * r + 0.587f * g + 0.114f * b;
        }

        boolean[] candidateMask = new boolean[pixels.length];
        int rawCount = 0;
        for (int y = 0; y < targetHeight; y++) {
            for (int x = 0; x < targetWidth; x++) {
                int index = y * targetWidth + x;
                float local = localMean(luminance, targetWidth, targetHeight, x, y, 5);
                float lum = luminance[index];
                int pixel = pixels[index];
                float saturation = saturation(pixel);
                boolean brightScratch = lum > 0.58f && lum - local > 0.13f && saturation < 0.38f;
                boolean darkScratch = lum < 0.35f && local - lum > 0.13f && saturation < 0.42f;
                boolean thinScratch = saturation < 0.55f
                        && detectThinScratch(luminance, targetWidth, targetHeight, x, y);
                if (brightScratch || darkScratch || thinScratch) {
                    candidateMask[index] = true;
                    rawCount++;
                }
            }
        }

        if (rawCount < pixels.length * 0.0001f) {
            return null;
        }

        boolean[] cleaned = removeIsolatedMaskPixels(candidateMask, targetWidth, targetHeight);
        boolean[] dilated = dilate(cleaned, targetWidth, targetHeight, 3);
        ByteBuffer buffer = allocateFloatBuffer(targetWidth * targetHeight);
        for (boolean masked : dilated) {
            buffer.putFloat(masked ? 1f : 0f);
        }
        buffer.rewind();
        return buffer;
    }

    private boolean detectThinScratch(float[] luminance, int width, int height, int x, int y) {
        if (x < 3 || y < 3 || x >= width - 3 || y >= height - 3) {
            return false;
        }

        return isScratchLine(luminance, width, x, y, 0, 1, 1, 0)
                || isScratchLine(luminance, width, x, y, 1, 0, 0, 1)
                || isScratchLine(luminance, width, x, y, 1, 1, 1, -1)
                || isScratchLine(luminance, width, x, y, 1, -1, 1, 1);
    }

    private boolean isScratchLine(
            float[] luminance,
            int width,
            int x,
            int y,
            int tangentX,
            int tangentY,
            int normalX,
            int normalY
    ) {
        float center = luminance[y * width + x];
        float along = (
                luminance[(y + tangentY) * width + x + tangentX]
                        + luminance[(y - tangentY) * width + x - tangentX]
                        + luminance[(y + 2 * tangentY) * width + x + 2 * tangentX]
                        + luminance[(y - 2 * tangentY) * width + x - 2 * tangentX]
        ) / 4f;
        float sides = (
                luminance[(y + 2 * normalY) * width + x + 2 * normalX]
                        + luminance[(y - 2 * normalY) * width + x - 2 * normalX]
                        + luminance[(y + 3 * normalY) * width + x + 3 * normalX]
                        + luminance[(y - 3 * normalY) * width + x - 3 * normalX]
        ) / 4f;

        float brightScore = Math.min(center - sides, along - sides);
        float darkScore = Math.min(sides - center, sides - along);
        return brightScore > 0.10f || darkScore > 0.10f;
    }

    private boolean[] removeIsolatedMaskPixels(boolean[] mask, int width, int height) {
        boolean[] result = new boolean[mask.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if (!mask[index]) {
                    continue;
                }
                int closeNeighbors = countMaskNeighbors(mask, width, height, x, y, 1);
                int widerNeighbors = countMaskNeighbors(mask, width, height, x, y, 3);
                result[index] = closeNeighbors >= 2 || widerNeighbors >= 5;
            }
        }
        return result;
    }

    private int countMaskNeighbors(boolean[] mask, int width, int height, int cx, int cy, int radius) {
        int count = 0;
        for (int y = Math.max(0, cy - radius); y <= Math.min(height - 1, cy + radius); y++) {
            for (int x = Math.max(0, cx - radius); x <= Math.min(width - 1, cx + radius); x++) {
                if ((x != cx || y != cy) && mask[y * width + x]) {
                    count++;
                }
            }
        }
        return count;
    }

    private float localMean(float[] values, int width, int height, int cx, int cy, int radius) {
        float sum = 0f;
        int count = 0;
        for (int y = Math.max(0, cy - radius); y <= Math.min(height - 1, cy + radius); y++) {
            for (int x = Math.max(0, cx - radius); x <= Math.min(width - 1, cx + radius); x++) {
                sum += values[y * width + x];
                count++;
            }
        }
        return sum / count;
    }

    private boolean[] dilate(boolean[] mask, int width, int height, int radius) {
        boolean[] result = new boolean[mask.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean found = false;
                for (int dy = -radius; dy <= radius && !found; dy++) {
                    for (int dx = -radius; dx <= radius; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if (nx >= 0 && nx < width && ny >= 0 && ny < height
                                && mask[ny * width + nx]) {
                            found = true;
                            break;
                        }
                    }
                }
                result[y * width + x] = found;
            }
        }
        return result;
    }

    private float saturation(int pixel) {
        float r = ((pixel >> 16) & 0xFF) / 255f;
        float g = ((pixel >> 8) & 0xFF) / 255f;
        float b = (pixel & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        return max == 0f ? 0f : (max - min) / max;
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

    private ByteBuffer allocateFloatBuffer(int floatCount) {
        ByteBuffer buffer = ByteBuffer.allocateDirect(4 * floatCount);
        buffer.order(ByteOrder.nativeOrder());
        return buffer;
    }

    private enum TensorLayout {
        NHWC,
        NCHW;

        static TensorLayout from(int[] shape) {
            return shape.length == 4 && shape[1] <= 4 && shape[3] > 4 ? NCHW : NHWC;
        }

        int height(int[] shape) {
            return this == NCHW ? shape[2] : shape[1];
        }

        int width(int[] shape) {
            return this == NCHW ? shape[3] : shape[2];
        }

        int channels(int[] shape) {
            return this == NCHW ? shape[1] : shape[3];
        }
    }
}
