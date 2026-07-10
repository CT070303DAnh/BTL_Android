# ArtStyle AI Restore Server

Server nay dung cho phan phuc hoi anh qua FastAPI. Android gui multipart field `image` va `model`.

Model ho tro:

- `opencv`: pipeline OpenCV nhanh.
- `gfpgan`: pipeline OpenCV + GFPGAN.

Khuyen dung Python 3.10 hoac 3.11. GFPGAN va cac dependency AI thuong khong on dinh tren Python 3.13.

## Chay server

```powershell
cd D:\BTL_Android\server
.\start_restore_server.ps1
```

Endpoint:

```text
http://localhost:8000/restore
```

Android Emulator goi bang:

```text
http://10.0.2.2:8000/restore
```

Kiem tra server:

```text
http://localhost:8000/health
```

## Model GFPGAN

Dat weight vao:

```text
server/weights/GFPGANv1.4.pth
```

Hoac chi dinh bang bien moi truong:

```powershell
$env:GFPGAN_MODEL_PATH="D:\BTL_Android\server\weights\GFPGANv1.4.pth"
```

## Test API bang curl

```powershell
curl.exe -X POST "http://localhost:8000/restore" `
  -F "model=gfpgan" `
  -F "image=@D:\path\to\input.jpg" `
  --output restored.jpg
```
