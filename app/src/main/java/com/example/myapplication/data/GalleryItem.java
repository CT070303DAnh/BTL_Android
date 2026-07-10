package com.example.myapplication.data;

public class GalleryItem {
    public final long id;
    public final String filePath;
    public final String styleName;
    public final long createdAt;
    public final boolean favorite;
    public final String sourceType;
    public final int styleStrength;
    public final int brightness;
    public final int contrast;
    public final int saturation;
    public final int sharpness;

    public GalleryItem(long id, String filePath, String styleName, long createdAt) {
        this(id, filePath, styleName, createdAt, false, "Tao tranh", 100, 0, 0, 0, 0);
    }

    public GalleryItem(
            long id,
            String filePath,
            String styleName,
            long createdAt,
            boolean favorite,
            String sourceType,
            int styleStrength,
            int brightness,
            int contrast,
            int saturation,
            int sharpness
    ) {
        this.id = id;
        this.filePath = filePath;
        this.styleName = styleName;
        this.createdAt = createdAt;
        this.favorite = favorite;
        this.sourceType = sourceType;
        this.styleStrength = styleStrength;
        this.brightness = brightness;
        this.contrast = contrast;
        this.saturation = saturation;
        this.sharpness = sharpness;
    }
}
