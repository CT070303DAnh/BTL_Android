import imghdr
from pathlib import Path
from typing import Iterable

import cv2
import numpy as np


ALLOWED_IMAGE_TYPES = {"jpeg", "png", "webp", "bmp", "tiff"}


def is_supported_content_type(content_type: str | None) -> bool:
    if not content_type:
        return False
    return content_type.startswith("image/") or content_type == "application/octet-stream"


def validate_image_bytes(data: bytes, allowed_types: Iterable[str] = ALLOWED_IMAGE_TYPES) -> str:
    # Kiem tra nhanh file rong va dinh dang anh truoc khi dua vao OpenCV.
    if not data:
        raise ValueError("File anh rong")

    image_type = imghdr.what(None, h=data)
    if image_type == "jpg":
        image_type = "jpeg"

    if image_type not in set(allowed_types):
        raise ValueError("File khong dung dinh dang anh ho tro")

    return image_type


def decode_image_bytes(data: bytes) -> np.ndarray:
    validate_image_bytes(data)

    buffer = np.frombuffer(data, dtype=np.uint8)
    image = cv2.imdecode(buffer, cv2.IMREAD_COLOR)
    if image is None:
        raise ValueError("OpenCV khong doc duoc noi dung anh")
    if image.size == 0 or image.shape[0] <= 0 or image.shape[1] <= 0:
        raise ValueError("Anh doc duoc bi rong")

    return image


def encode_jpeg(image: np.ndarray, quality: int = 95) -> bytes:
    if image is None or image.size == 0:
        raise ValueError("Khong the luu anh rong")

    quality = int(np.clip(quality, 1, 100))
    ok, buffer = cv2.imencode(".jpg", image, [int(cv2.IMWRITE_JPEG_QUALITY), quality])
    if not ok:
        raise ValueError("Khong ma hoa duoc anh ket qua")

    return buffer.tobytes()


def save_image(image: np.ndarray, output_path: str | Path, quality: int = 95) -> Path:
    output_path = Path(output_path)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_bytes(encode_jpeg(image, quality=quality))
    return output_path
