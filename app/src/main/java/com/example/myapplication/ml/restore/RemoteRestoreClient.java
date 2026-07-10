package com.example.myapplication.ml.restore;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.example.myapplication.R;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class RemoteRestoreClient {

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 120000;

    private final String endpoint;

    public RemoteRestoreClient(Context context) {
        endpoint = context.getString(R.string.restore_server_url);
    }

    public Bitmap restore(Bitmap source, RestoreModel model) throws IOException {
        String boundary = "ArtStyleBoundary" + System.currentTimeMillis();
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestMethod("POST");
        connection.setDoInput(true);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        connection.setRequestProperty("Accept", "image/jpeg,image/png");

        try (DataOutputStream output = new DataOutputStream(connection.getOutputStream())) {
            writeTextPart(output, boundary, "model", model.apiValue);
            writeImagePart(output, boundary, source);
            output.writeBytes("--" + boundary + "--\r\n");
            output.flush();
        }

        int responseCode = connection.getResponseCode();
        if (responseCode < 200 || responseCode >= 300) {
            String error = readError(connection);
            connection.disconnect();
            throw new IOException("Server phuc hoi anh loi " + responseCode + ": " + error);
        }

        try (InputStream input = connection.getInputStream()) {
            Bitmap bitmap = BitmapFactory.decodeStream(input);
            if (bitmap == null) {
                throw new IOException("Server khong tra ve anh hop le");
            }
            return bitmap;
        } finally {
            connection.disconnect();
        }
    }

    private void writeTextPart(
            DataOutputStream output,
            String boundary,
            String name,
            String value
    ) throws IOException {
        output.writeBytes("--" + boundary + "\r\n");
        output.writeBytes("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
        output.write(value.getBytes(StandardCharsets.UTF_8));
        output.writeBytes("\r\n");
    }

    private void writeImagePart(DataOutputStream output, String boundary, Bitmap source) throws IOException {
        ByteArrayOutputStream imageBytes = new ByteArrayOutputStream();
        if (!source.compress(Bitmap.CompressFormat.JPEG, 95, imageBytes)) {
            throw new IOException("Khong nen duoc anh gui len server");
        }

        output.writeBytes("--" + boundary + "\r\n");
        output.writeBytes("Content-Disposition: form-data; name=\"image\"; filename=\"photo.jpg\"\r\n");
        output.writeBytes("Content-Type: image/jpeg\r\n\r\n");
        output.write(imageBytes.toByteArray());
        output.writeBytes("\r\n");
    }

    private String readError(HttpURLConnection connection) {
        InputStream input = connection.getErrorStream();
        if (input == null) {
            return "khong co noi dung loi";
        }

        try (InputStream error = input; ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] bytes = new byte[1024];
            int read;
            while ((read = error.read(bytes)) != -1) {
                buffer.write(bytes, 0, read);
            }
            return buffer.toString(StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            return e.getMessage();
        }
    }
}
