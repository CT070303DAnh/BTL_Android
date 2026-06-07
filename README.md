# ArtStyle AI – Biến ảnh thành tranh nghệ thuật

Ứng dụng Android dùng **Neural Style Transfer** (TensorFlow Lite – mô hình Magenta) để biến ảnh người dùng thành tranh theo phong cách nghệ thuật.

## Tính năng

- **Đăng ký / Đăng nhập** (SQLite, mật khẩu băm SHA-256)
- **Chọn ảnh** từ thư viện
- **Chọn phong cách** (5 style mẫu)
- **Tạo tranh** bằng AI on-device (không cần server)
- **Kho ảnh** – lưu và xem các tranh đã tạo, xóa bằng long-press

## Chạy trên Android Studio

1. Mở thư mục `BTL_Android` bằng Android Studio.
2. **Sync Project with Gradle Files** – Gradle sẽ tự tải 2 file model `.tflite` vào `app/src/main/assets/`.
3. Chạy trên **thiết bị thật** (khuyến nghị) hoặc emulator có RAM đủ (≥ 4 GB).

### Emulator Android 17 (API 37) – lỗi 16 KB page size

Nếu Android Studio báo *"APK is not compatible with 16 KB devices"* với `lib/x86_64/libtensorflowlite_jni.so`:

1. Tạo/sửa AVD: chọn **System Image arm64-v8a** (ví dụ *Small Phone* bản ARM), **không** chọn x86_64.
2. App chỉ đóng gói `arm64-v8a` (đúng chuẩn Play 2025 + LiteRT 16 KB).
3. Sync Gradle sau khi đổi dependency → **Build → Rebuild Project**.
4. Lần đầu: **Đăng ký** tài khoản → **Đăng nhập** → tab **Tạo tranh**.

## Model AI

Khi build, script `app/download_model.gradle` tải:

- `predict_int8.tflite` – trích đặc trưng style
- `transfer_int8.tflite` – áp style lên ảnh nội dung

Nguồn: [TensorFlow Lite Style Transfer](https://www.tensorflow.org/lite/examples/style_transfer/overview)

Runtime AI: **LiteRT** `1.4.1` (thay `tensorflow-lite`, hỗ trợ bộ nhớ trang 16 KB trên ARM64).

Nếu sync báo thiếu model, chạy trong terminal:

```bash
./gradlew :app:preBuild
```

## Cấu trúc mã

| Thư mục | Mô tả |
|---------|--------|
| `auth/` | LoginActivity, RegisterActivity |
| `data/` | SQLite users + gallery, SessionManager |
| `ml/` | StyleTransferEngine, ArtStyle |
| `ui/` | Create, Gallery, Profile fragments |

## Ghi chú đồ án

- Style preview hiện dùng **gradient mẫu** trong `res/drawable/`. Để kết quả đẹp hơn, thay bằng ảnh tranh thật (JPG) trong `assets/styles/` và load bằng `AssetManager`.
- Xử lý AI chạy trên **background thread**; lần đầu load model có thể mất vài giây.

## Yêu cầu

- minSdk 24
- Android Studio mới (AGP 9.x)
- JDK 11+
