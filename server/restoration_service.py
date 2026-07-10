from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import cv2
import numpy as np


def _env_float(name: str, default: float) -> float:
    try:
        return float(os.getenv(name, str(default)))
    except ValueError:
        return default


def _env_int(name: str, default: int) -> int:
    try:
        return int(os.getenv(name, str(default)))
    except ValueError:
        return default


@dataclass(frozen=True)
class RestoreConfig:
    max_input_side: int = _env_int("RESTORE_MAX_INPUT_SIDE", 1800)
    max_output_side: int = _env_int("RESTORE_MAX_OUTPUT_SIDE", 2600)
    min_upscale_side: int = _env_int("RESTORE_MIN_UPSCALE_SIDE", 1200)
    jpeg_quality: int = _env_int("RESTORE_JPEG_QUALITY", 95)

    denoise_strength: float = _env_float("RESTORE_DENOISE_STRENGTH", 5.0)
    clahe_clip_limit: float = _env_float("RESTORE_CLAHE_CLIP_LIMIT", 1.7)
    contrast_alpha: float = _env_float("RESTORE_CONTRAST_ALPHA", 0.82)
    sharpen_amount: float = _env_float("RESTORE_SHARPEN_AMOUNT", 0.55)


_gfpganer = None
_gfpgan_error = None


def get_restore_status() -> dict[str, Any]:
    model_path = Path(os.getenv("GFPGAN_MODEL_PATH", "weights/GFPGANv1.4.pth"))
    gfpgan_error = None
    try:
        __import__("gfpgan")
    except Exception as exc:
        gfpgan_error = str(exc)

    return {
        "backend": "opencv_gfpgan",
        "models": {
            "opencv": {"ready": True, "error": None},
            "gfpgan": {
                "ready": gfpgan_error is None and model_path.exists(),
                "weight": str(model_path),
                "error": _status_error(gfpgan_error, model_path),
            },
        },
    }


def restore_image(
    image: np.ndarray,
    config: RestoreConfig | None = None,
    model: str = "gfpgan",
) -> np.ndarray:
    config = config or RestoreConfig()
    _validate_cv_image(image)
    model = _normalize_model_name(model)

    result = resize_if_too_large(image.copy(), config.max_input_side)
    result = denoise_light(result, config.denoise_strength)
    result = balance_light_and_contrast(
        result,
        clip_limit=config.clahe_clip_limit,
        blend_alpha=config.contrast_alpha,
    )

    if model == "gfpgan":
        result = restore_face_with_gfpgan(result)

    result = upscale_if_needed(result, config.min_upscale_side, config.max_output_side)
    result = sharpen_natural(result, config.sharpen_amount)
    return _safe_uint8(result)


def resize_if_too_large(image: np.ndarray, max_side: int) -> np.ndarray:
    height, width = image.shape[:2]
    current_max = max(height, width)
    if current_max <= max_side:
        return image

    scale = max_side / float(current_max)
    new_size = (max(1, round(width * scale)), max(1, round(height * scale)))
    return cv2.resize(image, new_size, interpolation=cv2.INTER_AREA)


def denoise_light(image: np.ndarray, strength: float = 5.0) -> np.ndarray:
    h = float(np.clip(strength, 1.0, 10.0))
    return cv2.fastNlMeansDenoisingColored(image, None, h, h, 7, 21)


def balance_light_and_contrast(
    image: np.ndarray,
    clip_limit: float = 1.7,
    blend_alpha: float = 0.82,
) -> np.ndarray:
    lab = cv2.cvtColor(image, cv2.COLOR_BGR2LAB)
    l_channel, a_channel, b_channel = cv2.split(lab)

    clahe = cv2.createCLAHE(
        clipLimit=max(1.0, float(clip_limit)),
        tileGridSize=(8, 8),
    )
    enhanced_l = clahe.apply(l_channel)
    enhanced = cv2.merge((enhanced_l, a_channel, b_channel))
    enhanced_bgr = cv2.cvtColor(enhanced, cv2.COLOR_LAB2BGR)

    alpha = float(np.clip(blend_alpha, 0.0, 1.0))
    blended = cv2.addWeighted(enhanced_bgr, alpha, image, 1.0 - alpha, 0)
    return _protect_highlights(blended, image)


def restore_face_with_gfpgan(image: np.ndarray) -> np.ndarray:
    global _gfpgan_error
    gfpganer = _get_gfpganer()
    if gfpganer is None:
        raise RuntimeError(_gfpgan_error or "GFPGAN chua san sang")

    try:
        _, _, restored = gfpganer.enhance(
            image,
            has_aligned=False,
            only_center_face=False,
            paste_back=True,
        )
        return restored if restored is not None else image
    except Exception as exc:
        _gfpgan_error = f"GFPGAN xu ly loi: {exc}"
        raise RuntimeError(_gfpgan_error) from exc


def upscale_if_needed(image: np.ndarray, min_side: int, max_output_side: int) -> np.ndarray:
    height, width = image.shape[:2]
    current_max = max(height, width)
    if current_max >= min_side:
        return image

    scale = 2.0 if current_max < 700 else 1.35
    target_max = min(round(current_max * scale), max_output_side)
    scale = target_max / float(current_max)
    new_size = (max(1, round(width * scale)), max(1, round(height * scale)))
    return cv2.resize(image, new_size, interpolation=cv2.INTER_CUBIC)


def sharpen_natural(image: np.ndarray, amount: float = 0.55) -> np.ndarray:
    amount = float(np.clip(amount, 0.0, 1.2))
    blurred = cv2.GaussianBlur(image, (0, 0), sigmaX=1.15, sigmaY=1.15)
    sharpened = cv2.addWeighted(image, 1.0 + amount, blurred, -amount, 0)
    return _protect_highlights(sharpened, image)


def _get_gfpganer():
    global _gfpganer, _gfpgan_error
    if _gfpganer is not None or _gfpgan_error is not None:
        return _gfpganer

    try:
        from gfpgan import GFPGANer
    except Exception as exc:
        _gfpgan_error = f"GFPGAN chua duoc cai: {exc}"
        return None

    model_path = Path(os.getenv("GFPGAN_MODEL_PATH", "weights/GFPGANv1.4.pth"))
    if not model_path.exists():
        _gfpgan_error = (
            "Khong tim thay model GFPGAN. Dat file GFPGANv1.4.pth vao server/weights "
            "hoac set GFPGAN_MODEL_PATH."
        )
        return None

    try:
        _gfpganer = GFPGANer(
            model_path=str(model_path),
            upscale=int(os.getenv("GFPGAN_UPSCALE", "2")),
            arch="clean",
            channel_multiplier=2,
            bg_upsampler=None,
        )
    except Exception as exc:
        _gfpgan_error = f"Khong khoi tao duoc GFPGAN: {exc}"
        return None

    return _gfpganer


def _normalize_model_name(model: str | None) -> str:
    value = (model or "gfpgan").strip().lower().replace("-", "").replace(" ", "_")
    if value in {"opencv", "gfpgan"}:
        return value
    raise ValueError("Model khong ho tro. Chi ho tro opencv hoac gfpgan")


def _status_error(gfpgan_error: str | None, model_path: Path) -> str | None:
    errors = []
    if gfpgan_error:
        errors.append(f"Thieu dependency gfpgan: {gfpgan_error}")
    if not model_path.exists():
        errors.append(f"Thieu weight GFPGAN: {model_path}")
    return " | ".join(errors) if errors else None


def _protect_highlights(image: np.ndarray, original: np.ndarray) -> np.ndarray:
    image = _safe_uint8(image)
    gray_original = cv2.cvtColor(original, cv2.COLOR_BGR2GRAY)
    mask = gray_original > 238
    if not np.any(mask):
        return image

    protected = image.copy()
    protected[mask] = cv2.addWeighted(image[mask], 0.45, original[mask], 0.55, 0)
    return protected


def _safe_uint8(image: np.ndarray) -> np.ndarray:
    return np.clip(image, 0, 255).astype(np.uint8)


def _validate_cv_image(image: np.ndarray) -> None:
    if image is None:
        raise ValueError("Anh dau vao khong ton tai")
    if image.size == 0:
        raise ValueError("Anh dau vao bi rong")
    if len(image.shape) != 3 or image.shape[2] != 3:
        raise ValueError("Anh dau vao phai la anh mau 3 kenh")
