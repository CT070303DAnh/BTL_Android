Optional scratch detection model:

Place a converted TFLite scratch mask model here:

  restore/scratch_mask.tflite

Expected behavior:
- Input: damaged old photo tensor, preferably grayscale or RGB float32.
- Output: scratch probability mask tensor.
- Mask pixels >= 0.4 are sent to LaMa-Dilated inpainting.

The app falls back to the built-in line/scratch detector when this file is absent.
