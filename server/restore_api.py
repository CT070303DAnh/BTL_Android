from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import Response

from image_utils import decode_image_bytes, encode_jpeg, is_supported_content_type
from restoration_service import RestoreConfig, get_restore_status, restore_image

app = FastAPI(title="ArtStyle AI Restore Server")


@app.get("/health")
def health():
    status = get_restore_status()
    response = {
        "ok": True,
    }
    response.update(status)
    return response


@app.post("/restore")
async def restore(
    image: UploadFile = File(...),
    model: str = Form("gfpgan"),
):
    # Client gui multipart field "image" va "model" voi gia tri opencv/gfpgan.
    if not is_supported_content_type(image.content_type):
        raise HTTPException(status_code=400, detail="File gui len khong phai anh")

    data = await image.read()
    try:
        source = decode_image_bytes(data)
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"Khong doc duoc anh: {exc}")

    try:
        config = RestoreConfig()
        result = restore_image(source, config, model=model)
        output = encode_jpeg(result, quality=config.jpeg_quality)
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"Xu ly phuc hoi anh loi: {exc}")

    return Response(content=output, media_type="image/jpeg")


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="0.0.0.0", port=8000)
